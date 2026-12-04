// Pruebas automaticas de la logica de firmware_avanzado.ino en PC.
// Compilar y ejecutar:  ./ejecutar_pruebas.sh
#include "arduino_stub.h"

unsigned long g_us = 0;
uint8_t g_port[24];
int g_pinLevel[24];
int g_distDel = -1, g_distTras = -1;
FakeSerial Serial;

#include "../avanzado/firmware_avanzado.ino"

static int fallos = 0, pruebas = 0;
#define CHECK(c, msg) do { pruebas++; if (!(c)) { fallos++; printf("  FALLA: %s (linea %d)\n", msg, __LINE__); } } while (0)

// Ejecuta el loop durante 'ms' milisegundos de tiempo simulado
void correr(unsigned long ms) {
  unsigned long fin = g_us + ms * 1000UL;
  while (g_us < fin) { loop(); g_us += 50; }
}
std::string trama(const std::string &cuerpo) {
  uint8_t cs = 0; for (char c : cuerpo) cs ^= (uint8_t)c;
  char b[8]; snprintf(b, sizeof(b), "*%02X>", cs);
  return "<" + cuerpo + b;
}
void enviar(const std::string &s) { bt.feed(s); }
// sentido aplicado por motor en logica de vehiculo (+1 adelante)
int sentidoVeh(int i) { return dirAct[i] * SENTIDO[i]; }
bool todosDetenidos() { for (int i = 0; i < 4; i++) if (duty[i] != 0) return false; return true; }
bool pinesMotorEnBajo() { for (int i = 0; i < 4; i++) if (g_port[MOT_P1[i]] || g_port[MOT_P2[i]]) return false; return true; }

void reiniciar() {
  g_us = 0; memset(g_port, 0, sizeof g_port); g_distDel = g_distTras = -1;
  // Reestablecer el estado global como en un reinicio real
  for (int i = 0; i < 4; i++) { objetivo[i] = 0; dirObjPrev[i] = 0; dirAct[i] = 0; dirPrevia[i] = 0; duty[i] = 0;
    tCambio[i] = tUltActivo[i] = kickHasta[i] = ultimoKick[i] = 0; kickActivo[i] = false; }
  estop = false; latchAdel = latchTras = false; sesionApp = false; origen = ORG_NINGUNO; frenado = false;
  sDel = {TRIG_DEL, ECHO_DEL, -1, 0, 0, 0, false, 0}; sTras = {TRIG_TRAS, ECHO_TRAS, -1, 0, 0, 0, false, 0};
  rxBt = {RX_LIBRE, {0}, 0, 0}; rxUsb = {RX_LIBRE, {0}, 0, 0};
  pVelMax = 150; pKick = false; pTelem = 0; btTx = false; nEventos = 0; pDistMin = 5; pPasoRampa = 255; pEscalonado = true;
  ultimaRampa = ultimaMedida = 0; ultimaOrden = 0;
  bt.in.clear(); bt.out.clear(); Serial.out.clear();
  g_us = 1000000; // 1 s
  setup();
}

int main() {
  printf("Pruebas del firmware avanzado\n");

  printf("[1] Arranque: motores detenidos\n");
  reiniciar(); correr(100);
  CHECK(todosDetenidos(), "motores detenidos tras setup");
  CHECK(pinesMotorEnBajo(), "pines de motor en LOW tras setup");
  CHECK(requiereNeutro, "requiere neutro tras reinicio");

  printf("[2] Comando original F / S\n");
  reiniciar(); enviar("F"); correr(100);
  for (int i = 0; i < 4; i++) CHECK(sentidoVeh(i) == 1 && duty[i] == 150, "F: los 4 motores adelante a VM");
  enviar("S"); correr(20);
  CHECK(todosDetenidos(), "S detiene");

  printf("[3] Arranque escalonado: retardos A=20 B=30 C=10 D=0 ms\n");
  reiniciar(); enviar("F"); correr(1);
  CHECK(dirAct[3] != 0, "D arranca primero");
  correr(13); CHECK(dirAct[2] != 0 && dirAct[0] == 0, "C a los ~10 ms, A todavia no");
  correr(25); CHECK(dirAct[0] != 0 && dirAct[1] != 0, "A y B arrancados");

  printf("[4] Orden repetida no reinicia el retardo escalonado\n");
  reiniciar(); enviar("F"); correr(15);
  for (int k = 0; k < 5; k++) { enviar("F"); correr(5); }
  CHECK(dirAct[1] != 0, "B arranco aunque F se repita cada 5 ms");

  printf("[5] Sacudida motor D: una sola vez por orden\n");
  reiniciar(); pKick = true; pKickMs = 80; enviar("F"); correr(30);
  CHECK(kickActivo[3], "sacudida activa en D al arrancar");
  correr(100); CHECK(!kickActivo[3], "sacudida termina tras 80 ms");
  enviar("F"); correr(30); CHECK(!kickActivo[3], "F repetida no repite la sacudida");

  printf("[6] Obstaculo delantero bloquea F y frena en marcha\n");
  reiniciar(); enviar("F"); correr(100);
  g_distDel = 3; correr(200);
  CHECK(frenado && todosDetenidos(), "frenado activo al aparecer obstaculo");
  CHECK(latchAdel, "enclavamiento de avance");
  g_distDel = 50; correr(300);
  CHECK(!sDel.bloqueo, "bloqueo liberado al despejarse");
  CHECK(todosDetenidos(), "no reanuda solo al despejarse");
  enviar("F"); correr(100);
  CHECK(todosDetenidos(), "F repetida tras bloqueo no reanuda (requiere S)");
  enviar("S"); enviar("F"); correr(100);
  CHECK(duty[3] > 0, "S y luego F: vuelve a avanzar");

  printf("[7] Obstaculo delantero no bloquea retroceso ni giro en eje\n");
  reiniciar(); g_distDel = 3; correr(200);
  enviar("F"); correr(50); CHECK(todosDetenidos(), "F bloqueado");
  enviar("B"); correr(100); CHECK(sentidoVeh(0) == -1 && duty[0] > 0, "B permitido");
  enviar("L"); correr(300); CHECK(duty[0] > 0 && duty[3] > 0, "L permitido");

  printf("[8] Trama avanzada: curva y bloqueo en curva\n");
  reiniciar(); enviar(trama("M,0,0,0,1")); correr(20);
  CHECK(!requiereNeutro, "neutro libera el arranque");
  enviar(trama("M,100,50,0,2")); correr(100);
  CHECK(sentidoVeh(2) == 1 && sentidoVeh(0) == 1, "curva derecha: ambos lados adelante");
  CHECK(duty[2] > duty[0], "lado izquierdo (exterior) con mas potencia");
  g_distDel = 3;
  for (int k = 0; k < 6; k++) { enviar(trama("M,100,50,0,3")); correr(50); }
  CHECK(todosDetenidos(), "curva con avance bloqueada por obstaculo");

  printf("[9] Giro sobre el eje con acel = 0\n");
  reiniciar(); enviar(trama("M,0,0,0,1")); correr(10); enviar(trama("M,0,100,0,2")); correr(100);
  CHECK(sentidoVeh(2) == 1 && sentidoVeh(0) == -1, "giro derecha en eje: izq adelante, der atras");

  printf("[10] Watchdog: sin tramas -> frena\n");
  reiniciar(); enviar(trama("M,0,0,0,1")); correr(10);
  for (int k = 0; k < 5; k++) { enviar(trama("M,80,0,0,1")); correr(100); }
  CHECK(duty[0] > 0, "en marcha con tramas cada 100 ms");
  correr(700);
  CHECK(todosDetenidos() && frenado, "watchdog detuvo el vehiculo");
  enviar(trama("M,80,0,0,2")); correr(100);
  CHECK(todosDetenidos(), "tras watchdog, una orden de marcha no reanuda sin neutro");
  enviar(trama("M,0,0,0,3")); enviar(trama("M,80,0,0,4")); correr(100);
  CHECK(duty[0] > 0, "neutro + nueva orden: reanuda");

  printf("[11] Watchdog tambien en prueba de motores\n");
  reiniciar(); enviar(trama("M,0,0,0,1")); correr(10); enviar(trama("T,1,1,100")); correr(100);
  CHECK(duty[1] > 0 && duty[0] == 0, "prueba motor B");
  correr(700); CHECK(todosDetenidos(), "watchdog corta la prueba");

  printf("[12] Parada de emergencia enclavada\n");
  reiniciar(); enviar(trama("M,0,0,0,1")); enviar(trama("M,80,0,0,2")); correr(100);
  enviar(trama("E")); correr(10);
  CHECK(estop && frenado && todosDetenidos(), "emergencia frena");
  enviar(trama("M,80,0,0,3")); correr(100); CHECK(todosDetenidos(), "M ignorado en emergencia");
  enviar("F"); correr(100); CHECK(todosDetenidos(), "F ignorado en emergencia");
  enviar(trama("A")); enviar(trama("M,80,0,0,4")); correr(100);
  CHECK(todosDetenidos(), "tras rearmar, una pulsacion anterior activa no reanuda");
  enviar(trama("M,0,0,0,5")); enviar(trama("M,80,0,0,6")); correr(100);
  CHECK(duty[0] > 0, "soltar y volver a ordenar: marcha");

  printf("[13] Trama danada y '<' perdido no producen movimiento\n");
  reiniciar(); enviar(trama("M,0,0,0,1")); correr(10);
  enviar("<M,90,0,0,1*00>"); correr(100); CHECK(todosDetenidos(), "checksum incorrecto descartado");
  std::string t = trama("T,1,1,50"); enviar(t.substr(1)); correr(100);
  CHECK(todosDetenidos(), "sin '<' los digitos no activan pruebas de motor");
  std::string m = trama("M,60,0,0,2"); enviar(m.substr(1)); correr(100);
  CHECK(todosDetenidos(), "sin '<' la trama M no mueve");
  enviar(trama("M,60,0,0,3")); correr(100); CHECK(duty[0] > 0, "la siguiente trama valida funciona");

  printf("[14] S y X tienen prioridad incluso en resincronizacion\n");
  reiniciar(); enviar("F"); correr(100); enviar("#X"); correr(5);
  CHECK(frenado && todosDetenidos(), "X procesado tras byte basura");

  printf("[15] Inversion de sentido con pausa\n");
  reiniciar(); enviar(trama("M,0,0,0,1")); enviar(trama("M,80,0,0,2")); correr(100);
  enviar(trama("M,-80,0,0,3")); correr(50);
  CHECK(dirAct[3] == 0 || sentidoVeh(3) == 1 || duty[3] == 0, "no invierte de inmediato");
  CHECK(duty[3] == 0, "pasa por potencia 0");
  for (int k = 0; k < 3; k++) { enviar(trama("M,-80,0,0,4")); correr(60); }
  CHECK(sentidoVeh(3) == -1 && duty[3] > 0, "invierte tras la pausa");

  printf("[16] Parametros y confirmacion\n");
  reiniciar(); enviar(trama("P,TL,1")); correr(10);
  CHECK(btTx && pTelem == 1, "telemetria habilitada");
  enviar(trama("P,VM,120")); correr(10);
  CHECK(pVelMax == 120 && bt.out.find("$C,VM,120*") != std::string::npos, "VM confirmado por $C");
  enviar(trama("P,DS,999")); correr(10);
  CHECK(pDistMin == 60 && bt.out.find("$C,DS,60*") != std::string::npos, "DS limitado a 60 y confirmado");
  bt.out.clear(); enviar(trama("H")); correr(10);
  CHECK(bt.out.find("$T,") != std::string::npos, "telemetria tras heartbeat");

  printf("[17] Sin eco no libera inmediatamente un bloqueo\n");
  reiniciar(); g_distDel = 3; correr(200); CHECK(sDel.bloqueo, "bloqueo activo");
  g_distDel = -1; correr(120); CHECK(sDel.bloqueo, "1-2 lecturas sin eco no liberan");
  correr(600); CHECK(!sDel.bloqueo, "muchas lecturas sin eco liberan (fuera de rango)");

  printf("\nResultado: %d pruebas, %d fallas\n", pruebas, fallos);
  return fallos ? 1 : 0;
}
