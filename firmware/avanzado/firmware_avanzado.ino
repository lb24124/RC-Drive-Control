/*
  RC DRIVE CONTROL - FIRMWARE AVANZADO
  Version 2.0.0 - Placa de referencia: Arduino Uno / Nano (ATmega328P, 16 MHz)

  Basado en firmware_original.ino (se conserva sin cambios en firmware/original/).
  Mismas conexiones fisicas que el original. NO requiere recablear nada.

  CONEXIONES (identicas al original):
    L298N #2 (lado DERECHO):   Motor A -> IN1 = A0, IN2 = A1
                               Motor B -> IN3 = 6,  IN4 = 9
    L298N #1 (lado IZQUIERDO): Motor C -> IN1 = 8,  IN2 = 12
                               Motor D -> IN3 = 2,  IN4 = 4
    Puentes ENA y ENB colocados en ambos L298N.
    Sensor delantero: TRIG -> 3  | ECHO -> 5
    Sensor trasero:   TRIG -> A2 | ECHO -> A3   (el texto original decia 10/11:
                      VERIFICAR el cableado fisico, ver docs/conexiones.md)
    HC-05: TXD -> pin 7.  OPCIONAL (telemetria): pin 13 -> divisor 1k/2k -> RXD HC-05.

  COMPATIBILIDAD: acepta los mismos comandos de una letra que el original
  (F B L R S X D 1..8) para seguir usando Serial Bluetooth Terminal.

  PROTOCOLO AVANZADO (tramas con checksum, ver docs/protocolo.md):
    <M,acel,dir,flags,seq*CS>   acel/dir -100..100, flags bit0 = freno
    <T,motor,sentido,pot*CS>    prueba individual (motor 0..3 = A..D)
    <E*CS>  parada de emergencia (enclavada)   <A*CS>  rearmar
    <H*CS>  heartbeat    <Q*CS>  identificacion    <P,clave,valor*CS> parametro
  Respuestas (solo si el TX del Arduino esta cableado al RXD del HC-05):
    $T,...  telemetria   $V,...  eventos   $C,...  confirmacion   $F,... firmware

  SEGURIDAD (se ejecuta en el Arduino, no depende del celular):
    - Motores detenidos al arrancar.
    - Bloqueo de avance/retroceso por obstaculo (tambien en curvas).
    - Frenado activo al aparecer un obstaculo durante la marcha.
    - Sin reanudacion automatica: hay que soltar el control y volver a ordenar.
    - Watchdog: si el celular (protocolo avanzado) deja de enviar, se frena.
    - Parada de emergencia enclavada: solo se libera con <A>.
    - Las ordenes de parada (S, X, <E>) se procesan siempre, incluso
      con tramas danadas.
*/

#include <SoftwareSerial.h>

#define FW_NOMBRE  "RCDC-AV"
#define FW_VERSION "2.0.0"

// =====================================================================
//  PINES (sin cambios respecto al original)
// =====================================================================
const uint8_t TRIG_DEL = 3,  ECHO_DEL = 5;
const uint8_t TRIG_TRAS = A2, ECHO_TRAS = A3;

// Motores en orden: 0 = A, 1 = B, 2 = C, 3 = D
const uint8_t MOT_P1[4] = {A0, 6, 8, 2};
const uint8_t MOT_P2[4] = {A1, 9, 12, 4};
const char NOMBRE[4] = {'A', 'B', 'C', 'D'};

// Bluetooth: RX = 7 (TXD del HC-05). TX = 13 (solo util si se cablea al RXD
// del HC-05 con divisor de tension; ver docs/conexiones.md).
SoftwareSerial bt(7, 13);

// =====================================================================
//  CONFIGURACION DE REFERENCIA (valores del firmware original)
// =====================================================================
const int VEL_MAX_ORIGINAL    = 255;
const int VEL_PRUEBA_ORIGINAL = 255;
const int DUTY_ARRANQUE_ORIG  = 255;
const int PASO_RAMPA_ORIGINAL = 255;
const int DISTANCIA_MIN_ORIG  = 5;     // cm (revisar con pruebas reales)
const bool KICK_ORIGINAL      = true;
const unsigned long KICK_MS_ORIGINAL = 80;

// PRIMERAS PRUEBAS FISICAS: potencia reducida y sacudida desactivada.
// Cuando el vehiculo este verificado, poner en false para arrancar con los
// valores originales (255 y sacudida activa). La app tambien puede cambiarlos.
const bool PRIMERAS_PRUEBAS = true;
const int  VEL_PRIMERAS_PRUEBAS = 150;  // ~59 %

const bool USAR_SENSORES_INICIAL = true;
const uint8_t CONFIRMACIONES = 2;     // lecturas seguidas "cerca" para bloquear
const uint8_t HISTERESIS_CM  = 2;     // para liberar: distancia >= min + histeresis
const uint8_t SIN_ECO_LIBERA = 8;     // lecturas seguidas sin eco que liberan un bloqueo
const uint8_t SIN_ECO_AVISO  = 33;    // ~2 s sin eco: aviso "sin eco persistente"

// Si un motor gira al reves, cambiar su valor a -1 (igual que el original)
const int8_t SENTIDO[4] = {1, 1, -1, 1};      // A, B, C, D
// Porcentaje de potencia por motor (A, B, C, D)
const uint8_t FACTOR[4] = {100, 100, 100, 100};
// Retardo de arranque escalonado por motor (ms): A, B, C, D
const unsigned long RETARDO[4] = {20, 30, 10, 0};
// Sacudida de arranque: solo motor D
const bool KICK_MOTOR[4] = {false, false, false, true};
const unsigned long KICK_REARME_MS = 1000;   // no repetir la sacudida antes de 1 s

const unsigned long INTERVALO_RAMPA  = 10;   // ms
const unsigned long PAUSA_INVERSION  = 100;  // ms detenido antes de invertir sentido
const unsigned long INTERVALO_MEDIDA = 30;   // ms entre lecturas (alternadas)
const unsigned long TIMEOUT_ECO      = 4000; // us (~68 cm maximo)
const unsigned long TIMEOUT_TRAMA    = 150;  // ms para completar una trama <...>
const unsigned long WATCHDOG_LEGACY_MS = 0;  // 0 = sin watchdog para comandos de
                                             // una letra (compatibilidad terminal)
const bool LEGACY_REQUIERE_S_TRAS_BLOQUEO = true; // tras un bloqueo, F/B repetida
                                                  // no reanuda: enviar S antes.

// PWM por software: 100 Hz (igual que el original), 100 pasos de 100 us,
// generado por interrupcion del Timer2 para que las lecturas ultrasonicas
// (pulseInLong) no deformen el ciclo de trabajo.
const uint8_t PWM_PASOS = 100;

// =====================================================================
//  PARAMETROS MODIFICABLES EN TIEMPO DE EJECUCION (<P,clave,valor>)
//  No se guardan en EEPROM: al reiniciar vuelven a los valores iniciales.
// =====================================================================
int      pVelMax     = PRIMERAS_PRUEBAS ? VEL_PRIMERAS_PRUEBAS : VEL_MAX_ORIGINAL; // VM 0-255
int      pVelPrueba  = PRIMERAS_PRUEBAS ? VEL_PRIMERAS_PRUEBAS : VEL_PRUEBA_ORIGINAL; // VP
int      pDutyArr    = DUTY_ARRANQUE_ORIG;  // DA 0-255
int      pPasoRampa  = PASO_RAMPA_ORIGINAL; // RA 1-255 (255 = sin rampa)
int      pDistMin    = DISTANCIA_MIN_ORIG;  // DS 2-60 cm
bool     pEscalonado = true;                // ES 0/1
bool     pKick       = PRIMERAS_PRUEBAS ? false : KICK_ORIGINAL; // KI 0/1
int      pKickMs     = KICK_MS_ORIGINAL;    // KM 0-300
int      pGiro       = 100;                 // GI 0-200 (% reduccion rueda interior)
int      pWatchdog   = 500;                 // WD 200-3000 ms
int      pTelem      = 0;                   // TL 0=off, n = cada n tramas
bool     pSensores   = USAR_SENSORES_INICIAL; // SE 0/1
int      pDutyMin    = 0;                   // DM 0-255

// =====================================================================
//  ESTADO
// =====================================================================
// Origen de la orden actual
enum Origen : uint8_t { ORG_NINGUNO, ORG_LEGACY, ORG_AVANZADO, ORG_PRUEBA };
Origen origen = ORG_NINGUNO;
char   estadoLegacy = 'S';     // ultima orden de una letra
int8_t sentidoMarcha = 0;      // +1 avance, -1 retroceso, 0 sin traslacion (giro en eje)
bool   frenado = false;        // frenado activo (IN1 = IN2 = HIGH)

int    objetivo[4] = {0, 0, 0, 0};   // potencia firmada pedida por motor (-255..255, logica motor)
int8_t dirObjPrev[4] = {0, 0, 0, 0};
int8_t dirAct[4] = {0, 0, 0, 0};     // sentido aplicado
int8_t dirPrevia[4] = {0, 0, 0, 0};  // ultimo sentido no nulo aplicado
int    duty[4] = {0, 0, 0, 0};       // 0..255
unsigned long tCambio[4] = {0, 0, 0, 0};
unsigned long tUltActivo[4] = {0, 0, 0, 0};
unsigned long kickHasta[4] = {0, 0, 0, 0};
unsigned long ultimoKick[4] = {0, 0, 0, 0};
bool kickActivo[4] = {false, false, false, false};

// Seguridad
bool estop = false;            // parada de emergencia enclavada (<E>), se libera con <A>
bool requiereNeutro = true;    // tramas M/T bloqueadas hasta recibir neutro
bool latchAdel = false;        // avance bloqueado hasta soltar el control
bool latchTras = false;        // retroceso bloqueado hasta soltar el control
bool sesionApp = false;        // se recibio alguna trama valida (watchdog activo)
unsigned long ultimaOrden = 0; // ultima trama/comando valido (watchdog)

// Sensores
struct Sensor {
  uint8_t trig, echo;
  int dist;              // cm, -1 = sin eco
  uint8_t cuentaCerca;
  uint8_t cuentaLejos;
  uint8_t cuentaSinEco;
  bool bloqueo;
  unsigned long ultimoPrint;
};
Sensor sDel  = {TRIG_DEL, ECHO_DEL, -1, 0, 0, 0, false, 0};
Sensor sTras = {TRIG_TRAS, ECHO_TRAS, -1, 0, 0, 0, false, 0};
// Receptores de comandos (Bluetooth y USB). Se declaran aqui, antes de
// cualquier funcion, por los prototipos automaticos del IDE de Arduino.
enum EstadoRx : uint8_t { RX_LIBRE, RX_TRAMA, RX_RESYNC };

struct Receptor {
  EstadoRx estado;
  char buf[40];
  uint8_t n;
  unsigned long tInicio;
};
Receptor rxBt = {RX_LIBRE, {0}, 0, 0};
Receptor rxUsb = {RX_LIBRE, {0}, 0, 0};
bool medirDelantero = true;
bool debugDist = false;
unsigned long ultimaMedida = 0;
unsigned long ultimaRampa = 0;

// Telemetria / eventos
bool btTx = false;               // true cuando la app habilita telemetria
uint8_t contTramas = 0;
uint8_t ultimoSeq = 0;
char eventos[4][14];
uint8_t nEventos = 0;

// =====================================================================
//  SALIDAS: PWM POR INTERRUPCION (Timer2) CON ACCESO DIRECTO A PUERTOS
// =====================================================================
volatile uint8_t *p1Reg[4], *p2Reg[4];
uint8_t p1Mask[4], p2Mask[4];
volatile int8_t  outDir[4]   = {0, 0, 0, 0};
volatile uint8_t outTicks[4] = {0, 0, 0, 0};
volatile bool    outFreno    = false;

inline void escribirMotor(uint8_t i, bool a, bool b) {
  if (a) *p1Reg[i] |= p1Mask[i]; else *p1Reg[i] &= ~p1Mask[i];
  if (b) *p2Reg[i] |= p2Mask[i]; else *p2Reg[i] &= ~p2Mask[i];
}

void aplicarPwm(uint8_t tick) {
  for (uint8_t i = 0; i < 4; i++) {
    if (outFreno) {
      escribirMotor(i, true, true);           // frenado activo
    } else if (outDir[i] == 0 || tick >= outTicks[i]) {
      escribirMotor(i, false, false);         // fase apagada (con ENA/ENB puestos = freno por masa)
    } else if (outDir[i] > 0) {
      escribirMotor(i, true, false);
    } else {
      escribirMotor(i, false, true);
    }
  }
}

#if defined(TCCR2A) && defined(OCR2A) && defined(TIMSK2)
  #define PWM_POR_TIMER2 1
  volatile uint8_t tickPwm = 0;
  ISR(TIMER2_COMPA_vect) {
    if (++tickPwm >= PWM_PASOS) tickPwm = 0;
    aplicarPwm(tickPwm);
  }
  void iniciarPwm() {
    noInterrupts();
    TCCR2A = (1 << WGM21);                 // CTC
    TCCR2B = (1 << CS21) | (1 << CS20);    // prescaler 32
    OCR2A  = (uint8_t)(F_CPU / 32UL / 10000UL - 1); // 100 us
    TCNT2  = 0;
    TIMSK2 = (1 << OCIE2A);
    interrupts();
  }
#else
  // Placas sin Timer2 (p. ej. Leonardo): PWM en el loop como el original.
  #define PWM_POR_TIMER2 0
  void iniciarPwm() {}
#endif

void pwmEnLoop() {
#if !PWM_POR_TIMER2
  uint8_t tick = (micros() % 10000UL) / 100UL;
  noInterrupts();
  aplicarPwm(tick);
  interrupts();
#endif
}

// =====================================================================
//  COMUNICACION SALIENTE
// =====================================================================
uint8_t xorCadena(const char *s) {
  uint8_t cs = 0;
  while (*s) cs ^= (uint8_t)*s++;
  return cs;
}

// Envia "$<cuerpo>*CS\n" por USB siempre y por Bluetooth si btTx.
void enviarTrama(const char *cuerpo) {
  char linea[56];
  uint8_t cs = xorCadena(cuerpo);
  snprintf(linea, sizeof(linea), "$%s*%02X", cuerpo, cs);
  Serial.println(linea);
  if (btTx) {
    bt.print(linea);
    bt.print('\n');
  }
}

void encolarEvento(const char *ev) {
  Serial.print(F("EVENTO: "));
  Serial.println(ev);
  if (nEventos < 4) {
    strncpy(eventos[nEventos], ev, sizeof(eventos[0]) - 1);
    eventos[nEventos][sizeof(eventos[0]) - 1] = 0;
    nEventos++;
  }
}

// Texto legible (Monitor Serie y, si esta cableado, Serial Bluetooth Terminal)
void texto(const __FlashStringHelper *t) {
  Serial.println(t);
  if (btTx) { bt.print(t); bt.print('\n'); }
}

uint16_t banderas() {
  uint16_t f = 0;
  if (sDel.bloqueo)  f |= 1 << 0;
  if (sTras.bloqueo) f |= 1 << 1;
  if (latchAdel)     f |= 1 << 2;
  if (latchTras)     f |= 1 << 3;
  if (estop)         f |= 1 << 4;
  if (requiereNeutro) f |= 1 << 5;
  if (origen == ORG_PRUEBA) f |= 1 << 6;
  if (frenado)       f |= 1 << 7;
  if (sDel.cuentaSinEco >= SIN_ECO_AVISO)  f |= 1 << 8;
  if (sTras.cuentaSinEco >= SIN_ECO_AVISO) f |= 1 << 9;
  if (!pSensores)    f |= 1 << 10;
  if (sesionApp)     f |= 1 << 11;
  return f;
}

// Potencia aplicada por motor, en % y con signo respecto del VEHICULO
// (+ = empuja hacia adelante), ya corregido por SENTIDO.
int motorPct(uint8_t i) {
  int p = (int)((long)duty[i] * 100 / 255);
  return p * dirAct[i] * SENTIDO[i];
}

void enviarTelemetria() {
  // Primero un evento pendiente (si hay), luego el estado.
  if (nEventos > 0) {
    char cuerpo[20];
    snprintf(cuerpo, sizeof(cuerpo), "V,%s", eventos[0]);
    enviarTrama(cuerpo);
    for (uint8_t k = 1; k < nEventos; k++) strcpy(eventos[k - 1], eventos[k]);
    nEventos--;
  }
  char cuerpo[48];
  snprintf(cuerpo, sizeof(cuerpo), "T,%d,%d,%X,%d,%d,%d,%d,%u",
           pSensores ? sDel.dist : -2, pSensores ? sTras.dist : -2, banderas(),
           motorPct(0), motorPct(1), motorPct(2), motorPct(3), ultimoSeq);
  enviarTrama(cuerpo);
}

// =====================================================================
//  MOTORES
// =====================================================================
void fijarObjetivos(int izq, int der) {   // potencia firmada por lado (-255..255)
  objetivo[0] = der * SENTIDO[0];         // A y B = lado derecho
  objetivo[1] = der * SENTIDO[1];
  objetivo[2] = izq * SENTIDO[2];         // C y D = lado izquierdo
  objetivo[3] = izq * SENTIDO[3];
}

// Parada inmediata (IN1 = IN2 = LOW). Con ENA/ENB puestos el L298N
// cortocircuita el motor a masa: NO es una parada libre real.
void pararTodo() {
  for (uint8_t i = 0; i < 4; i++) {
    objetivo[i] = 0;
    dirAct[i] = 0;
    duty[i] = 0;
    kickActivo[i] = false;
  }
  frenado = false;
  sentidoMarcha = 0;
}

// Frenado activo inmediato (IN1 = IN2 = HIGH)
void frenarTodo() {
  pararTodo();
  frenado = true;
}

void detenerPorSeguridad(const char *ev) {
  frenarTodo();
  origen = ORG_NINGUNO;
  estadoLegacy = 'X';
  encolarEvento(ev);
}

void actualizarRampa() {
  unsigned long ahora = millis();
  for (uint8_t i = 0; i < 4; i++) {
    int8_t dObj = (objetivo[i] > 0) ? 1 : (objetivo[i] < 0 ? -1 : 0);
    int mag = abs(objetivo[i]);
    mag = (int)((long)mag * FACTOR[i] / 100);
    if (mag > 255) mag = 255;
    if (dObj != 0 && mag < pDutyMin) mag = pDutyMin;

    // El retardo escalonado se mide desde que CAMBIA el sentido pedido,
    // no desde cada orden repetida (correccion respecto del original).
    if (dObj != dirObjPrev[i]) { dirObjPrev[i] = dObj; tCambio[i] = ahora; }

    if (duty[i] > 0) tUltActivo[i] = ahora;

    if (dirAct[i] != dObj) {
      if (duty[i] > 0) {
        duty[i] -= 2 * pPasoRampa;
        if (duty[i] < 0) duty[i] = 0;
      } else if (dObj == 0) {
        dirAct[i] = 0;
        kickActivo[i] = false;
      } else {
        bool inversion = (dirPrevia[i] == -dObj);
        bool pausaOk = !inversion || (ahora - tUltActivo[i] >= PAUSA_INVERSION);
        bool retardoOk = !pEscalonado || (ahora - tCambio[i] >= RETARDO[i]);
        if (pausaOk && retardoOk) {
          dirAct[i] = dObj;
          dirPrevia[i] = dObj;
          if (pKick && KICK_MOTOR[i] && pKickMs > 0 &&
              (ultimoKick[i] == 0 || ahora - ultimoKick[i] >= KICK_REARME_MS)) {
            kickHasta[i] = ahora + pKickMs;
            ultimoKick[i] = ahora;
            kickActivo[i] = true;
          }
        }
      }
    } else if (dirAct[i] != 0) {
      if (duty[i] < mag) {
        if (duty[i] < pDutyArr) duty[i] = pDutyArr;
        else duty[i] += pPasoRampa;
        if (duty[i] > mag) duty[i] = mag;
      } else if (duty[i] > mag) {
        duty[i] = mag;
      }
    } else {
      duty[i] = 0;
    }
    if (kickActivo[i] && (long)(ahora - kickHasta[i]) >= 0) kickActivo[i] = false;
  }
}

// Traslada el estado logico a las variables que lee la interrupcion
void publicarSalidas() {
  int8_t d[4];
  uint8_t t[4];
  for (uint8_t i = 0; i < 4; i++) {
    d[i] = dirAct[i];
    if (kickActivo[i]) d[i] = -d[i];   // sacudida: sentido contrario un instante
    t[i] = (uint8_t)(((unsigned int)duty[i] * PWM_PASOS + 127) / 255);
    if (duty[i] == 0) d[i] = 0;
  }
  noInterrupts();
  for (uint8_t i = 0; i < 4; i++) { outDir[i] = d[i]; outTicks[i] = t[i]; }
  outFreno = frenado;
  interrupts();
}

// =====================================================================
//  ORDENES DE MOVIMIENTO
// =====================================================================
// Mezcla diferencial: acel y dir en -100..100 -> potencia por lado.
// dir > 0 = derecha. acel = 0 -> giro sobre el eje.
void mezclar(int acel, int dir, int &izq, int &der) {
  acel = constrain(acel, -100, 100);
  dir  = constrain(dir, -100, 100);
  long l, r;
  if (acel == 0) {
    l = dir;  r = -dir;
  } else {
    long ext = abs(acel);
    long inter = ext * (100L - (long)abs(dir) * pGiro / 100L) / 100L;  // -ext..ext
    if (dir >= 0) { l = ext; r = inter; } else { l = inter; r = ext; }
    if (acel < 0) { l = -l; r = -r; }
  }
  izq = (int)(l * pVelMax / 100L);
  der = (int)(r * pVelMax / 100L);
}

// Devuelve true si se acepta la traslacion en el sentido pedido
bool traslacionPermitida(int8_t sentido, bool esLegacy) {
  if (sentido > 0) {
    if (sDel.bloqueo) {
      latchAdel = true;
      encolarEvento("BLD");
      texto(F("Bloqueado adelante"));
      return false;
    }
    if (latchAdel && (!esLegacy || LEGACY_REQUIERE_S_TRAS_BLOQUEO)) {
      encolarEvento("SOL");
      texto(F("Suelte el control antes de volver a avanzar"));
      return false;
    }
  } else if (sentido < 0) {
    if (sTras.bloqueo) {
      latchTras = true;
      encolarEvento("BLT");
      texto(F("Bloqueado atras"));
      return false;
    }
    if (latchTras && (!esLegacy || LEGACY_REQUIERE_S_TRAS_BLOQUEO)) {
      encolarEvento("SOL");
      texto(F("Suelte el control antes de volver a retroceder"));
      return false;
    }
  }
  return true;
}

void ordenLegacy(char c) {
  // Paradas: prioridad absoluta, siempre aceptadas
  if (c == 'S' || c == 'X') {
    if (c == 'S') pararTodo(); else frenarTodo();
    estadoLegacy = c;
    origen = ORG_NINGUNO;
    latchAdel = latchTras = false;   // el usuario "solto" el control
    requiereNeutro = false;
    return;
  }
  if (estop) { texto(F("Emergencia activa: enviar <A> para rearmar")); return; }

  // Cualquier orden distinta de F libera el enclavamiento de avance, etc.
  if (c != 'F') latchAdel = false;
  if (c != 'B') latchTras = false;

  int8_t sentido = (c == 'F') ? 1 : (c == 'B' ? -1 : 0);
  if (!traslacionPermitida(sentido, true)) {
    pararTodo();
    estadoLegacy = 'S';
    origen = ORG_NINGUNO;
    return;
  }
  // Una orden repetida identica no reinicia nada (no reinicia retardos ni sacudida).
  if (origen == ORG_LEGACY && estadoLegacy == c) return;

  frenado = false;
  estadoLegacy = c;
  origen = ORG_LEGACY;
  sentidoMarcha = sentido;
  int v = pVelMax;
  switch (c) {
    case 'F': fijarObjetivos( v,  v); break;
    case 'B': fijarObjetivos(-v, -v); break;
    case 'L': fijarObjetivos(-v,  v); break;
    case 'R': fijarObjetivos( v, -v); break;
  }
}

void ordenPrueba(int motor, int sentido, int potPct) {
  if (motor < 0 || motor > 3) return;
  if (estop) return;
  if (sentido == 0 || potPct <= 0) {
    if (origen == ORG_PRUEBA) { pararTodo(); origen = ORG_NINGUNO; }
    return;
  }
  sentido = sentido > 0 ? 1 : -1;
  int v = (int)((long)constrain(potPct, 0, 100) * pVelPrueba / 100);
  // Si cambia de motor, se detienen los demas
  for (uint8_t i = 0; i < 4; i++) if (i != motor) objetivo[i] = 0;
  objetivo[motor] = sentido * SENTIDO[motor] * v;
  frenado = false;
  sentidoMarcha = 0;          // la prueba se hace con las ruedas levantadas
  origen = ORG_PRUEBA;
  tCambio[motor] = millis() - 1000;   // sin retardo en la prueba (como el original)
}

void ordenAvanzada(int acel, int dir, int flags) {
  if (estop) { pararTodo(); frenado = true; return; }
  bool neutro = (acel == 0 && dir == 0 && !(flags & 1));
  if (acel <= 0) latchAdel = false;      // el usuario solto el acelerador
  if (acel >= 0) latchTras = false;
  if (neutro) {
    requiereNeutro = false;
    if (origen == ORG_AVANZADO || origen == ORG_PRUEBA) { pararTodo(); origen = ORG_NINGUNO; }
    return;
  }
  if (flags & 1) {                       // pedal de freno
    if (!frenado) { frenarTodo(); }
    origen = ORG_AVANZADO;
    return;
  }
  if (requiereNeutro) {
    if (origen != ORG_NINGUNO) pararTodo();
    origen = ORG_NINGUNO;
    return;
  }
  int8_t sentido = acel > 0 ? 1 : (acel < 0 ? -1 : 0);
  if (!traslacionPermitida(sentido, false)) {
    pararTodo();
    origen = ORG_NINGUNO;
    return;
  }
  int izq, der;
  mezclar(acel, dir, izq, der);
  frenado = false;
  sentidoMarcha = sentido;
  origen = ORG_AVANZADO;
  fijarObjetivos(izq, der);
}

// =====================================================================
//  SENSORES
// =====================================================================
int medirDistancia(uint8_t trig, uint8_t echo) {
  digitalWrite(trig, LOW);
  delayMicroseconds(2);
  digitalWrite(trig, HIGH);
  delayMicroseconds(10);
  digitalWrite(trig, LOW);
  // pulseInLong usa micros(): es exacto aunque la interrupcion del PWM este activa
  unsigned long dur = pulseInLong(echo, HIGH, TIMEOUT_ECO);
  if (dur == 0) return -1;
  int d = (int)(dur / 58);
  if (d <= 0 || d > 400) return -1;   // lectura invalida
  return d;
}

void actualizarSensor(Sensor &s, bool delantero) {
  int d = medirDistancia(s.trig, s.echo);
  s.dist = d;
  if (d < 0) {
    // Sin eco: fuera de rango (> ~68 cm), superficie que no refleja,
    // objeto demasiado cerca o sensor desconectado. NO garantiza via libre:
    // no confirma ni libera de inmediato el bloqueo.
    if (s.cuentaSinEco < 255) s.cuentaSinEco++;
    s.cuentaCerca = 0;
    if (s.bloqueo && s.cuentaSinEco >= SIN_ECO_LIBERA) { s.bloqueo = false; s.cuentaLejos = 0; }
  } else {
    s.cuentaSinEco = 0;
    if (d < pDistMin) {
      s.cuentaLejos = 0;
      if (s.cuentaCerca < CONFIRMACIONES) s.cuentaCerca++;
      if (s.cuentaCerca >= CONFIRMACIONES) s.bloqueo = true;
    } else {
      s.cuentaCerca = 0;
      if (d >= pDistMin + HISTERESIS_CM) {
        if (s.cuentaLejos < CONFIRMACIONES) s.cuentaLejos++;
        if (s.cuentaLejos >= CONFIRMACIONES) s.bloqueo = false;
      }
    }
  }

  if (debugDist) {
    unsigned long ahora = millis();
    if (ahora - s.ultimoPrint >= 250) {
      s.ultimoPrint = ahora;
      char t[28];
      if (d < 0) snprintf(t, sizeof(t), "%s: sin eco", delantero ? "Delantero" : "Trasero");
      else       snprintf(t, sizeof(t), "%s: %d cm", delantero ? "Delantero" : "Trasero", d);
      Serial.println(t);
      if (btTx) { bt.print(t); bt.print('\n'); }
    }
  }
}

void revisarObstaculos() {
  // Frenado automatico si aparece un obstaculo en el sentido de marcha
  // (incluye curvas con avance o retroceso). Los giros sobre el eje no se
  // bloquean: los sensores no ven obstaculos laterales.
  if (origen == ORG_LEGACY || origen == ORG_AVANZADO) {
    if (sentidoMarcha > 0 && sDel.bloqueo) {
      latchAdel = true;
      detenerPorSeguridad("OBD");
      texto(F("Obstaculo adelante: frenado"));
    } else if (sentidoMarcha < 0 && sTras.bloqueo) {
      latchTras = true;
      detenerPorSeguridad("OBT");
      texto(F("Obstaculo atras: frenado"));
    }
  }
}

// =====================================================================
//  RECEPCION: comandos de una letra + tramas <...*CS>
// =====================================================================

uint8_t hexVal(char c) {
  if (c >= '0' && c <= '9') return c - '0';
  if (c >= 'A' && c <= 'F') return c - 'A' + 10;
  if (c >= 'a' && c <= 'f') return c - 'a' + 10;
  return 255;
}

void responderTelemetria() {
  if (pTelem > 0) {
    if (++contTramas >= pTelem) { contTramas = 0; enviarTelemetria(); }
  }
}

void confirmarParametro(const char *clave, int valor) {
  char c[20];
  snprintf(c, sizeof(c), "C,%s,%d", clave, valor);
  enviarTrama(c);
}

void fijarParametro(const char *clave, long v) {
  bool ok = true;
  if      (!strcmp(clave, "VM")) pVelMax = constrain(v, 0, 255);
  else if (!strcmp(clave, "VP")) pVelPrueba = constrain(v, 0, 255);
  else if (!strcmp(clave, "DA")) pDutyArr = constrain(v, 0, 255);
  else if (!strcmp(clave, "RA")) pPasoRampa = constrain(v, 1, 255);
  else if (!strcmp(clave, "DS")) pDistMin = constrain(v, 2, 60);
  else if (!strcmp(clave, "ES")) pEscalonado = v != 0;
  else if (!strcmp(clave, "KI")) pKick = v != 0;
  else if (!strcmp(clave, "KM")) pKickMs = constrain(v, 0, 300);
  else if (!strcmp(clave, "GI")) pGiro = constrain(v, 0, 200);
  else if (!strcmp(clave, "WD")) pWatchdog = constrain(v, 200, 3000);
  else if (!strcmp(clave, "TL")) { pTelem = constrain(v, 0, 20); btTx = pTelem > 0; contTramas = 0; }
  else if (!strcmp(clave, "SE")) {
    pSensores = v != 0;
    if (!pSensores) { sDel.bloqueo = sTras.bloqueo = false; sDel.dist = sTras.dist = -1; }
  }
  else if (!strcmp(clave, "DM")) pDutyMin = constrain(v, 0, 255);
  else ok = false;

  if (!ok) { confirmarParametro("ERR", 0); return; }
  int real = 0;
  if      (!strcmp(clave, "VM")) real = pVelMax;
  else if (!strcmp(clave, "VP")) real = pVelPrueba;
  else if (!strcmp(clave, "DA")) real = pDutyArr;
  else if (!strcmp(clave, "RA")) real = pPasoRampa;
  else if (!strcmp(clave, "DS")) real = pDistMin;
  else if (!strcmp(clave, "ES")) real = pEscalonado;
  else if (!strcmp(clave, "KI")) real = pKick;
  else if (!strcmp(clave, "KM")) real = pKickMs;
  else if (!strcmp(clave, "GI")) real = pGiro;
  else if (!strcmp(clave, "WD")) real = pWatchdog;
  else if (!strcmp(clave, "TL")) real = pTelem;
  else if (!strcmp(clave, "SE")) real = pSensores;
  else if (!strcmp(clave, "DM")) real = pDutyMin;
  confirmarParametro(clave, real);
}

// Procesa el contenido validado de una trama (sin '<', '*CS', '>')
void procesarTrama(char *p) {
  char *campo[6];
  uint8_t n = 0;
  campo[n++] = p;
  while (*p && n < 6) {
    if (*p == ',') { *p = 0; campo[n++] = p + 1; }
    p++;
  }
  char tipo = campo[0][0];
  if (campo[0][1] != 0) return;   // el tipo es una sola letra

  ultimaOrden = millis();
  sesionApp = true;

  switch (tipo) {
    case 'M':
      if (n >= 3) {
        int flags = n >= 4 ? atoi(campo[3]) : 0;
        if (n >= 5) ultimoSeq = (uint8_t)atoi(campo[4]);
        ordenAvanzada(atoi(campo[1]), atoi(campo[2]), flags);
      }
      responderTelemetria();
      break;
    case 'T':
      if (n >= 4) {
        if (requiereNeutro || estop) ordenPrueba(atoi(campo[1]), 0, 0);
        else ordenPrueba(atoi(campo[1]), atoi(campo[2]), atoi(campo[3]));
      }
      responderTelemetria();
      break;
    case 'E':
      estop = true;
      detenerPorSeguridad("EST");
      requiereNeutro = true;
      responderTelemetria();
      break;
    case 'A':
      if (estop) { estop = false; encolarEvento("ARM"); }
      pararTodo();
      origen = ORG_NINGUNO;
      requiereNeutro = true;      // ademas hay que soltar los controles
      responderTelemetria();
      break;
    case 'H':
      responderTelemetria();
      break;
    case 'Q': {
      char c[32];
      snprintf(c, sizeof(c), "F,%s,%s,%d", FW_NOMBRE, FW_VERSION, PWM_POR_TIMER2);
      enviarTrama(c);
      break;
    }
    case 'P':
      if (n >= 3 && strlen(campo[1]) == 2) fijarParametro(campo[1], atol(campo[2]));
      break;
  }
}

void procesarByte(Receptor &rx, char c) {
  unsigned long ahora = millis();

  if (rx.estado == RX_TRAMA && ahora - rx.tInicio > TIMEOUT_TRAMA) rx.estado = RX_LIBRE;

  if (c == '<') {                      // inicio de trama (reinicia cualquier estado)
    rx.estado = RX_TRAMA;
    rx.n = 0;
    rx.tInicio = ahora;
    return;
  }

  if (rx.estado == RX_TRAMA) {
    if (c == '>') {
      rx.buf[rx.n] = 0;
      rx.estado = RX_LIBRE;
      // Formato: contenido*HH
      if (rx.n < 4 || rx.buf[rx.n - 3] != '*') return;
      uint8_t h = hexVal(rx.buf[rx.n - 2]), l = hexVal(rx.buf[rx.n - 1]);
      if (h > 15 || l > 15) return;
      rx.buf[rx.n - 3] = 0;
      if (xorCadena(rx.buf) != (uint8_t)((h << 4) | l)) return;  // trama danada: se descarta
      procesarTrama(rx.buf);
      return;
    }
    if (rx.n >= sizeof(rx.buf) - 1) { rx.estado = RX_RESYNC; return; }
    rx.buf[rx.n++] = c;
    return;
  }

  if (c >= 'a' && c <= 'z') c = c - 32;

  // Las paradas se aceptan SIEMPRE (tambien durante la resincronizacion)
  if (c == 'S' || c == 'X') {
    ultimaOrden = ahora;
    ordenLegacy(c);
    Serial.println(c);
    return;
  }

  if (rx.estado == RX_RESYNC) {
    if (c == '>' || c == '\n') rx.estado = RX_LIBRE;
    return;
  }

  // RX_LIBRE: comandos de una letra del firmware original
  if (c == '\r' || c == '\n' || c == ' ') return;
  if (c == 'F' || c == 'B' || c == 'L' || c == 'R') {
    ultimaOrden = ahora;
    ordenLegacy(c);
    Serial.println(c);
  } else if (c >= '1' && c <= '8') {
    ultimaOrden = ahora;
    int m = (c <= '4') ? c - '1' : c - '5';
    int s = (c <= '4') ? 1 : -1;
    if (!estop) {
      ordenPrueba(m, s, 100);
      Serial.print(F("Prueba motor "));
      Serial.print(NOMBRE[m]);
      Serial.println(s > 0 ? F(" adelante") : F(" atras"));
    }
  } else if (c == 'D') {
    debugDist = !debugDist;
    texto(debugDist ? F("Distancias: ON") : F("Distancias: OFF"));
  } else {
    // Byte inesperado (p. ej. trama con '<' perdido): ignorar hasta '>' o fin de linea
    rx.estado = RX_RESYNC;
  }
}

// =====================================================================
//  WATCHDOG DE COMUNICACION
// =====================================================================
void revisarWatchdog() {
  unsigned long ahora = millis();
  bool moviendo = (origen != ORG_NINGUNO) && !frenado;
  if (sesionApp && ahora - ultimaOrden > (unsigned long)pWatchdog) {
    sesionApp = false;
    requiereNeutro = true;
    if (moviendo) detenerPorSeguridad("WDG");
    else encolarEvento("WDG");
    texto(F("Watchdog: sin comunicacion, vehiculo detenido"));
  } else if (!sesionApp && WATCHDOG_LEGACY_MS > 0 && moviendo &&
             ahora - ultimaOrden > WATCHDOG_LEGACY_MS) {
    detenerPorSeguridad("WDG");
  }
}

// =====================================================================
//  PROGRAMA PRINCIPAL
// =====================================================================
void setup() {
  // 1) Lo primero: motores en LOW (detenidos)
  for (uint8_t i = 0; i < 4; i++) {
    digitalWrite(MOT_P1[i], LOW);
    digitalWrite(MOT_P2[i], LOW);
    pinMode(MOT_P1[i], OUTPUT);
    pinMode(MOT_P2[i], OUTPUT);
    p1Reg[i] = portOutputRegister(digitalPinToPort(MOT_P1[i]));
    p2Reg[i] = portOutputRegister(digitalPinToPort(MOT_P2[i]));
    p1Mask[i] = digitalPinToBitMask(MOT_P1[i]);
    p2Mask[i] = digitalPinToBitMask(MOT_P2[i]);
  }
  pararTodo();
  publicarSalidas();

  pinMode(TRIG_DEL, OUTPUT);
  pinMode(TRIG_TRAS, OUTPUT);
  digitalWrite(TRIG_DEL, LOW);
  digitalWrite(TRIG_TRAS, LOW);
  pinMode(ECHO_DEL, INPUT);
  pinMode(ECHO_TRAS, INPUT);

  Serial.begin(9600);
  bt.begin(9600);
  iniciarPwm();

  requiereNeutro = true;   // un reinicio (p. ej. caida de bateria) nunca reanuda la marcha
  encolarEvento("BOOT");
  Serial.print(F("Listo - " FW_NOMBRE " " FW_VERSION));
  Serial.println(PRIMERAS_PRUEBAS ? F(" (PRIMERAS PRUEBAS: potencia reducida, sin sacudida)") : F(""));
}

void loop() {
  // 1) Comandos (Bluetooth y Monitor Serie)
  while (bt.available())     procesarByte(rxBt, (char)bt.read());
  while (Serial.available()) procesarByte(rxUsb, (char)Serial.read());

  // 2) Watchdog de comunicacion
  revisarWatchdog();

  // 3) Rampa, arranque escalonado y sacudida
  if (millis() - ultimaRampa >= INTERVALO_RAMPA) {
    ultimaRampa = millis();
    actualizarRampa();
  }

  // 4) Sensores alternados
  if (pSensores && millis() - ultimaMedida >= INTERVALO_MEDIDA) {
    ultimaMedida = millis();
    if (medirDelantero) actualizarSensor(sDel, true);
    else                actualizarSensor(sTras, false);
    medirDelantero = !medirDelantero;
    revisarObstaculos();
  }

  // 5) Salidas
  publicarSalidas();
  pwmEnLoop();
}
