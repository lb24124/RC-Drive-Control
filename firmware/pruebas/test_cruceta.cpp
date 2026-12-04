// Pruebas automaticas de la logica de firmware_cruceta.ino en PC (g++).
// Ejecutar: ./ejecutar_pruebas.sh
#include "arduino_stub.h"

unsigned long g_us = 0;
uint8_t g_port[24];
int g_pinLevel[24];
int g_distDel = -1, g_distTras = -1;
FakeSerial Serial;
inline unsigned long pulseIn(uint8_t pin, uint8_t v, unsigned long t) { return pulseInLong(pin, v, t); }

#include "../cruceta/firmware_cruceta.ino"

static int fallos = 0, pruebas = 0;
#define CHECK(c, msg) do { pruebas++; if (!(c)) { fallos++; printf("  FALLA: %s (linea %d)\n", msg, __LINE__); } } while (0)

void correr(unsigned long ms) {
  unsigned long fin = g_us + ms * 1000UL;
  while (g_us < fin) { loop(); g_us += 50; }
}
void enviar(const char *s) { bt.feed(s); }
// Nivel de los pines del motor i: +1 = P1 alto (sentido +), -1 = P2 alto, 0 = ambos bajos, 2 = ambos altos
int pines(int i) {
  int a = g_pinLevel[MOT_P1[i]], b = g_pinLevel[MOT_P2[i]];
  if (a && b) return 2; if (a) return 1; if (b) return -1; return 0;
}
// Sentido fisico del motor (vehiculo): pines * SENTIDO
int fisico(int i) { int p = pines(i); return (p == 2 || p == 0) ? p : p * SENTIDO[i]; }
bool frenadoTodos() { for (int i = 0; i < 4; i++) if (pines(i) != 2) return false; return true; }
bool paradoTodos() { for (int i = 0; i < 4; i++) { int p = pines(i); if (p == 1 || p == -1) return false; } return true; }

void reiniciar() {
  memset(g_port, 0, sizeof g_port); memset(g_pinLevel, 0, sizeof g_pinLevel);
  g_distDel = g_distTras = -1;
  estado = 'S'; frenado = false; bloqueoDelantero = bloqueoTrasero = false; cuentaDel = cuentaTras = 0;
  for (int i = 0; i < 4; i++) { dirObj[i] = dirAct[i] = duty[i] = 0; kickHasta[i] = 0; }
  bt.in.clear(); Serial.out.clear();
  g_us = 1000000; ultimaRampa = ultimaMedida = 0;
  setup();
}
// izq = sentido de C y D, der = sentido de A y B
bool lados(int izq, int der) {
  return fisico(0) == der && fisico(1) == der && fisico(2) == izq && fisico(3) == izq;
}

int main() {
  printf("Pruebas del firmware cruceta\n");
  reiniciar();
  CHECK(paradoTodos(), "arranque detenido");

  printf("[1] Comandos F B L R (tabla del usuario)\n");
  enviar("F"); correr(300); CHECK(lados(1, 1), "F: C,D adelante / A,B adelante");
  enviar("S"); correr(100); CHECK(paradoTodos(), "S detiene");
  enviar("B"); correr(300); CHECK(lados(-1, -1), "B: todos atras");
  enviar("S"); correr(100);
  enviar("L"); correr(300); CHECK(lados(-1, 1), "L: C,D atras / A,B adelante (giro sobre el eje)");
  enviar("S"); correr(100);
  enviar("R"); correr(300); CHECK(lados(1, -1), "R: C,D adelante / A,B atras (giro sobre el eje)");
  enviar("X"); correr(50); CHECK(frenadoTodos(), "X: frenado activo (HIGH/HIGH)");
  enviar("L"); correr(300); CHECK(lados(-1, 1), "tras X, L vuelve a girar");
  enviar("R"); correr(300); CHECK(lados(1, -1), "L -> R directo");
  enviar("S"); correr(100);
  // Pines concretos de L (con SENTIDO_C = -1): C usa IN2 (pin 12) al ir atras... verificacion explicita
  enviar("L"); correr(300);
  CHECK(g_pinLevel[A0] == 1 && g_pinLevel[A1] == 0, "L: motor A pin A0 alto");
  CHECK(g_pinLevel[6] == 1 && g_pinLevel[9] == 0, "L: motor B pin 6 alto");
  CHECK(g_pinLevel[8] == 1 && g_pinLevel[12] == 0, "L: motor C pin 8 alto (SENTIDO_C=-1)");
  CHECK(g_pinLevel[2] == 0 && g_pinLevel[4] == 1, "L: motor D pin 4 alto");
  enviar("S"); correr(100);

  printf("[2] Orden repetida no reinicia escalonado ni sacudida\n");
  reiniciar();
  enviar("F"); correr(5);
  // B (retardo 30 ms) debe arrancar aunque llegue F repetida cada 10 ms
  for (int k = 0; k < 6; k++) { enviar("F"); correr(10); }
  CHECK(dirAct[1] != 0, "motor B arranco pese a F repetida");
  correr(200);
  unsigned long kick = kickHasta[3];
  enviar("F"); correr(50); enviar("F"); correr(50);
  CHECK(kickHasta[3] == kick, "sacudida de D no se repite con F repetida");
  enviar("S"); correr(100);

  printf("[3] Sensor delantero a 15 cm\n");
  reiniciar();
  g_distDel = 16; correr(300); CHECK(!bloqueoDelantero, "16 cm: no bloquea");
  g_distDel = 15; correr(300); CHECK(bloqueoDelantero, "15 cm: bloquea");
  enviar("F"); correr(200); CHECK(estado == 'X' && frenadoTodos(), "F rechazada con obstaculo -> frenado");
  enviar("B"); correr(300); CHECK(lados(-1, -1), "B permitido con obstaculo delantero");
  enviar("L"); correr(300); CHECK(lados(-1, 1), "L permitido con obstaculo delantero");
  enviar("R"); correr(300); CHECK(lados(1, -1), "R permitido con obstaculo delantero");
  enviar("S"); correr(100);

  printf("[4] Frenado en marcha y sin reanudacion\n");
  reiniciar();
  enviar("F"); correr(300); CHECK(lados(1, 1), "avanzando");
  g_distDel = 12; correr(300); CHECK(frenadoTodos() && estado == 'X', "obstaculo en marcha -> frenado activo");
  g_distDel = -1; correr(500); CHECK(!bloqueoDelantero && frenadoTodos(), "despejado: sigue frenado (no reanuda)");
  g_distDel = 40; correr(500); CHECK(frenadoTodos(), "obstaculo lejos: sigue frenado");
  enviar("F"); correr(300); CHECK(lados(1, 1), "nueva orden F: avanza");
  enviar("S"); correr(100);

  printf("[5] Sensor trasero sin cambios (5 cm, criterio <)\n");
  reiniciar();
  g_distTras = 5; correr(300); CHECK(!bloqueoTrasero, "trasero 5 cm: no bloquea (igual que el original)");
  g_distTras = 4; correr(300); CHECK(bloqueoTrasero, "trasero 4 cm: bloquea");
  enviar("B"); correr(200); CHECK(estado == 'S' && paradoTodos(), "B bloqueada -> S como el original");
  enviar("F"); correr(300); CHECK(lados(1, 1), "F permitido con obstaculo trasero");
  enviar("S"); correr(100);

  printf("[6] Prueba de motores y comandos en minuscula\n");
  reiniciar();
  enviar("3"); correr(100); CHECK(fisico(2) == 1 && pines(0) == 0 && pines(1) == 0 && pines(3) == 0, "3: solo motor C adelante");
  enviar("S"); correr(50); CHECK(paradoTodos(), "S corta la prueba");
  enviar("l"); correr(300); CHECK(lados(-1, 1), "l minuscula = L");
  enviar("x"); correr(50); CHECK(frenadoTodos(), "x minuscula = X");

  printf("\nResultado: %d/%d correctas\n", pruebas - fallos, pruebas);
  return fallos ? 1 : 0;
}
