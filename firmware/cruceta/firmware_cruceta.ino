/*
  Auto con 4 motores DC (2 drivers L298N), Bluetooth HC-05 y 2 sensores ultrasonido
  VERSION: potencia maxima + arranque escalonado + sacudida en D + sensores activos
  VERSION CRUCETA (basada en firmware_original.ino, mismo cableado):
    - Sensor delantero a 15 cm (constante propia). Trasero sin cambios (5 cm).
    - Obstaculo delantero: FRENADO ACTIVO; bloquea F; B, L, R siguen permitidos.
      Al despejarse no reanuda: hace falta una nueva orden F.
    - Una orden identica repetida (F, B, L, R) se ignora: no reinicia el
      arranque escalonado ni la sacudida del motor D.

  CONEXIONES:
    L298N #2 (lado DERECHO): Motor A -> IN1 = A0, IN2 = A1
                             Motor B -> IN3 = 6,  IN4 = 9
    L298N #1 (lado IZQUIERDO): Motor C -> IN1 = 8, IN2 = 12
                               Motor D -> IN3 = 2, IN4 = 4
    Puentes ENA y ENB puestos en los dos L298N.
    Sensor delantero: TRIG -> 3  | ECHO -> 5
    Sensor trasero:   TRIG -> 10 | ECHO -> 11
    Sensores: VCC a 5V del Arduino y GND comun.
    HC-05: TXD -> pin 7 (solo este cable de datos; RXD no se usa)
    GND de bateria, drivers, Arduino, HC-05 y sensores unidos.

  COMANDOS (Bluetooth o Monitor Serie, 9600 baudios):
    F = adelante | B = atras | L = izquierda | R = derecha
    S = parar (libre) | X = FRENAR (frenado activo)
    D = mostrar/ocultar las distancias de los sensores (para probar)

  PRUEBA DE MOTORES (mueve UN solo motor):
    1 = motor A adelante   5 = motor A atras
    2 = motor B adelante   6 = motor B atras
    3 = motor C adelante   7 = motor C atras
    4 = motor D adelante   8 = motor D atras
    Para cortar: S (parar) o X (frenar)

  BLOQUEO DIRECCIONAL: obstaculo <= DISTANCIA_MIN_DEL (15 cm) adelante bloquea F,
  obstaculo < DISTANCIA_MIN_TRAS (5 cm) atras bloquea B. L, R, S y X siguen funcionando. Si el obstaculo aparece
  con el auto en marcha, frena. Al despejarse NO reanuda solo.
*/

#include <SoftwareSerial.h>

// ---------- Pines ----------
const int TRIG_DEL = 3,  ECHO_DEL = 5;
const int TRIG_TRAS = A2, ECHO_TRAS = A3;

// Motores en orden: 0 = A, 1 = B, 2 = C, 3 = D
const int MOT_P1[4] = {A0, 6, 8, 2};
const int MOT_P2[4] = {A1, 9, 12, 4};
const char NOMBRE[4] = {'A', 'B', 'C', 'D'};

// Bluetooth: RX = 7 (recibe del TXD del HC-05). TX = 13 queda sin conectar.
SoftwareSerial bt(7, 13);

// ---------- Ajustes ----------
const bool USAR_SENSORES = true;
const int  DISTANCIA_MIN_DEL  = 15;  // cm, sensor delantero (bloquea a 15 cm o menos)
const int  DISTANCIA_MIN_TRAS = 5;   // cm, sensor trasero (valor original, sin cambios)
const int  CONFIRMACIONES = 2;  // lecturas seguidas "cerca" para bloquear (filtra ruido)

// Si un motor gira al reves, cambia su valor a -1
const int SENTIDO_A =  1;   // Derecha
const int SENTIDO_B =  1;   // Derecha
const int SENTIDO_C = -1;   // Izquierda
const int SENTIDO_D =  1;   // Izquierda
const int SENTIDO[4] = {SENTIDO_A, SENTIDO_B, SENTIDO_C, SENTIDO_D};

// Porcentaje de potencia por motor (A, B, C, D)
const int FACTOR[4] = {100, 100, 100, 100};

const int VEL_MAX       = 255;  // potencia maxima de marcha (0-255)
const int VEL_PRUEBA    = 255;  // prueba individual a toda potencia
const int DUTY_ARRANQUE = 255;  // arranca directo al 100 %
const int PASO_RAMPA    = 255;  // sin rampa: salta al maximo de una
const unsigned long INTERVALO_RAMPA = 10;  // ms entre pasos de la rampa

// Retardo de arranque por motor (ms): A, B, C, D
const unsigned long RETARDO[4] = {20, 30, 10, 0};

// Sacudida de arranque: el motor gira un instante al reves antes de arrancar
// (pon todos en false si no la quieres)
const unsigned long KICK_MS = 80;
const bool KICK[4] = {false, false, false, true};   // A, B, C, D
unsigned long kickHasta[4] = {0, 0, 0, 0};

const unsigned long PERIODO_PWM = 10000;   // us (100 Hz)

const unsigned long INTERVALO_MEDIDA = 30; // ms entre lecturas (se alternan los sensores)
const unsigned long TIMEOUT_ECO = 4000;    // us (~65 cm maximo)

// ---------- Estado ----------
char estado = 'S';
bool frenado = false;           // true = frenado activo (ambos pines en HIGH)
int  velObjetivo = VEL_MAX;     // potencia base que se alcanza
unsigned long tOrden = 0;       // momento en que se dio la orden de mover

int dirObj[4] = {0, 0, 0, 0};   // sentido pedido: 1, -1 o 0
int dirAct[4] = {0, 0, 0, 0};   // sentido que realmente se esta aplicando
int duty[4]   = {0, 0, 0, 0};   // potencia actual (0-255)

bool bloqueoDelantero = false;
bool bloqueoTrasero   = false;
bool medirDelantero   = true;
int  cuentaDel  = 0;            // lecturas seguidas "cerca" del sensor delantero
int  cuentaTras = 0;            // lo mismo para el trasero
bool debugDist  = false;        // true = imprime distancias (comando D)
unsigned long ultimoPrintDel  = 0;
unsigned long ultimoPrintTras = 0;
unsigned long ultimaMedida = 0;
unsigned long ultimaRampa  = 0;

// ---------- Motores ----------

// Parada inmediata y libre (sin rampa)
void pararTodo() {
  for (int i = 0; i < 4; i++) {
    dirObj[i] = 0;
    dirAct[i] = 0;
    duty[i] = 0;
    kickHasta[i] = 0;
  }
  frenado = false;
}

// Frenado activo inmediato
void frenarTodo() {
  pararTodo();
  frenado = true;
}

// izq y der: 1 adelante, -1 atras, 0 parar
void mover(int izq, int der) {
  frenado = false;
  velObjetivo = VEL_MAX;
  tOrden = millis();
  dirObj[0] = der * SENTIDO_A;   // A y B = lado derecho
  dirObj[1] = der * SENTIDO_B;
  dirObj[2] = izq * SENTIDO_C;   // C y D = lado izquierdo
  dirObj[3] = izq * SENTIDO_D;
}

// Prueba: mueve solo el motor i (0-3) en el sentido dir
void probarMotor(int i, int dir) {
  pararTodo();
  velObjetivo = VEL_PRUEBA;
  tOrden = millis() - 1000;   // sin retardo en la prueba
  dirObj[i] = dir * SENTIDO[i];
  Serial.print("Prueba motor ");
  Serial.print(NOMBRE[i]);
  Serial.println(dir > 0 ? " adelante" : " atras");
}

// Ajusta la potencia hacia el objetivo. Si hay que invertir el sentido,
// primero baja a 0 y recien despues cambia. Cada motor espera su turno al arrancar.
void actualizarRampa() {
  for (int i = 0; i < 4; i++) {
    int objetivo = (long)velObjetivo * FACTOR[i] / 100;
    if (objetivo > 255) objetivo = 255;

    if (dirAct[i] != dirObj[i]) {
      if (duty[i] > 0) {
        duty[i] -= 2 * PASO_RAMPA;
        if (duty[i] < 0) duty[i] = 0;
      } else if (dirObj[i] == 0 || millis() - tOrden >= RETARDO[i]) {
        dirAct[i] = dirObj[i];
        if (KICK[i] && dirObj[i] != 0) kickHasta[i] = millis() + KICK_MS;
      }
    } else if (dirAct[i] != 0) {
      if (duty[i] < objetivo) {
        if (duty[i] < DUTY_ARRANQUE) duty[i] = DUTY_ARRANQUE;
        else duty[i] += PASO_RAMPA;
        if (duty[i] > objetivo) duty[i] = objetivo;
      } else if (duty[i] > objetivo) {
        duty[i] = objetivo;
      }
    } else {
      duty[i] = 0;
    }
  }
}

// PWM por software: se llama en cada vuelta del loop
void actualizarSalidas() {
  unsigned long ahora = millis();
  unsigned long fase = micros() % PERIODO_PWM;
  for (int i = 0; i < 4; i++) {
    if (frenado) {
      digitalWrite(MOT_P1[i], HIGH);
      digitalWrite(MOT_P2[i], HIGH);
    } else if (dirAct[i] == 0 || duty[i] == 0) {
      digitalWrite(MOT_P1[i], LOW);
      digitalWrite(MOT_P2[i], LOW);
    } else {
      int d = dirAct[i];
      if (ahora < kickHasta[i]) d = -d;   // sacudida: sentido contrario un instante
      bool encendido = fase < ((unsigned long)duty[i] * PERIODO_PWM / 255);
      int pinActivo = (d > 0) ? MOT_P1[i] : MOT_P2[i];
      int pinOtro   = (d > 0) ? MOT_P2[i] : MOT_P1[i];
      digitalWrite(pinOtro, LOW);
      digitalWrite(pinActivo, encendido ? HIGH : LOW);
    }
  }
}

// Aplica el estado actual respetando los bloqueos por sentido
void aplicarEstado() {
  if (estado == 'F' && bloqueoDelantero) {
    estado = 'X';                    // frenado activo; exige una nueva orden F
    Serial.println("Bloqueado adelante");
  } else if (estado == 'B' && bloqueoTrasero) {
    estado = 'S';
    Serial.println("Bloqueado atras");
  }

  switch (estado) {
    case 'F': mover( 1,  1); break;
    case 'B': mover(-1, -1); break;
    case 'L': mover(-1,  1); break;
    case 'R': mover( 1, -1); break;
    case 'X': frenarTodo();  break;
    case 'T': break;                 // modo prueba: ya configurado
    default:  pararTodo();   break;  // 'S'
  }
}

// ---------- Sensores ----------

// Distancia en cm (-1 si no hay eco)
int medirDistancia(int trig, int echo) {
  digitalWrite(trig, LOW);
  delayMicroseconds(2);
  digitalWrite(trig, HIGH);
  delayMicroseconds(10);
  digitalWrite(trig, LOW);
  long duracion = pulseIn(echo, HIGH, TIMEOUT_ECO);
  if (duracion == 0) return -1;
  return duracion / 58;
}

// Lee un sensor, filtra el ruido y actualiza su bloqueo
void actualizarSensor(bool delantero) {
  int d;
  if (delantero) d = medirDistancia(TRIG_DEL, ECHO_DEL);
  else           d = medirDistancia(TRIG_TRAS, ECHO_TRAS);

  bool cerca;
  if (delantero) cerca = (d >= 0 && d <= DISTANCIA_MIN_DEL);
  else           cerca = (d >= 0 && d <  DISTANCIA_MIN_TRAS);   // criterio original

  if (delantero) {
    if (cerca) { if (cuentaDel < CONFIRMACIONES) cuentaDel++; } else cuentaDel = 0;
    bloqueoDelantero = (cuentaDel >= CONFIRMACIONES);
  } else {
    if (cerca) { if (cuentaTras < CONFIRMACIONES) cuentaTras++; } else cuentaTras = 0;
    bloqueoTrasero = (cuentaTras >= CONFIRMACIONES);
  }

  if (debugDist) {
    unsigned long ahora = millis();
    unsigned long &ultimo = delantero ? ultimoPrintDel : ultimoPrintTras;
    if (ahora - ultimo >= 250) {
      ultimo = ahora;
      Serial.print(delantero ? "Delantero: " : "Trasero: ");
      if (d < 0) Serial.println("sin eco");
      else { Serial.print(d); Serial.println(" cm"); }
    }
  }
}

// ---------- Comandos ----------

// Procesa un comando (viene del Bluetooth o del Monitor Serie)
void procesarComando(char c) {
  if (c >= 'a' && c <= 'z') c = c - 32;  // minuscula -> mayuscula

  if (c == 'F' || c == 'B' || c == 'L' || c == 'R' || c == 'S' || c == 'X') {
    // Orden de marcha identica a la actual: se ignora (no reinicia el
    // arranque escalonado ni la sacudida). S y X siempre se aplican.
    if (c == estado && c != 'S' && c != 'X') return;
    estado = c;
    aplicarEstado();       // F bloqueada -> 'X' (frena); B bloqueada -> 'S'
    Serial.println(c);
  } else if (c >= '1' && c <= '4') {
    estado = 'T';
    probarMotor(c - '1', 1);
  } else if (c >= '5' && c <= '8') {
    estado = 'T';
    probarMotor(c - '5', -1);
  } else if (c == 'D') {
    debugDist = !debugDist;
    Serial.println(debugDist ? "Distancias: ON" : "Distancias: OFF");
  }
}

// ---------- Programa principal ----------
void setup() {
  for (int i = 0; i < 4; i++) {
    pinMode(MOT_P1[i], OUTPUT);
    pinMode(MOT_P2[i], OUTPUT);
  }
  pinMode(TRIG_DEL, OUTPUT);
  pinMode(TRIG_TRAS, OUTPUT);
  pinMode(ECHO_DEL, INPUT);
  pinMode(ECHO_TRAS, INPUT);

  Serial.begin(9600);
  bt.begin(9600);
  pararTodo();
  Serial.println("Listo - cruceta");
}

void loop() {
  // 1) Comandos del celular (Bluetooth) y del Monitor Serie (USB)
  while (bt.available())     procesarComando(bt.read());
  while (Serial.available()) procesarComando(Serial.read());

  // 2) Ajuste de potencia y arranque escalonado
  if (millis() - ultimaRampa >= INTERVALO_RAMPA) {
    ultimaRampa = millis();
    actualizarRampa();
  }

  // 3) Sensores: un sensor por vez, alternando
  if (USAR_SENSORES && millis() - ultimaMedida >= INTERVALO_MEDIDA) {
    ultimaMedida = millis();
    actualizarSensor(medirDelantero);
    medirDelantero = !medirDelantero;

    // Obstaculo con el auto ya en movimiento: frenar
    if ((estado == 'F' && bloqueoDelantero) || (estado == 'B' && bloqueoTrasero)) {
      aplicarEstado();
    }
  }

  // 4) Salidas a los drivers (PWM por software)
  actualizarSalidas();
}
