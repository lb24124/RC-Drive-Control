# Conexiones y diagrama

Placa de referencia: **Arduino Uno / Nano (ATmega328P, 5 V, 16 MHz)**. El modelo exacto no fue informado; ver [Compatibilidad de placas](#compatibilidad-de-placas).

> El firmware avanzado usa **exactamente el mismo cableado** que el original. La única conexión nueva es **opcional** (telemetría, sección 4).

## 1. Diagrama general

```
                         BATERÍA (+) ───────────────┬──────────────────────┐
                                                    │                      │
                                              +12V/VS (L298N #1)     +12V/VS (L298N #2)
                                                    │                      │
  ┌──────────── L298N #1 (IZQUIERDO) ───────────┐   │   ┌──── L298N #2 (DERECHO) ─────┐
  │ ENA [puente]  ENB [puente]                  │   │   │ ENA [puente]  ENB [puente]  │
  │ IN1 ◄── D8     IN2 ◄── D12   → Motor C      │       │ IN1 ◄── A0   IN2 ◄── A1 → Motor A │
  │ IN3 ◄── D2     IN4 ◄── D4    → Motor D      │       │ IN3 ◄── D6   IN4 ◄── D9 → Motor B │
  │ GND ──────────────────────────────┐         │       │ GND ─────────────┐          │
  └───────────────────────────────────│─────────┘       └──────────────────│──────────┘
                                      │                                    │
  BATERÍA (−) ────────────────────────┴──────────── GND COMÚN ─────────────┴──────┐
                                                                                   │
  ┌──────────────────────── ARDUINO UNO / NANO ───────────────────────────┐        │
  │  D3  ──► TRIG  ┐ Sensor ultrasónico DELANTERO (HC-SR04)                │        │
  │  D5  ◄── ECHO  ┘ VCC = 5V Arduino, GND común                           │        │
  │  A2  ──► TRIG  ┐ Sensor ultrasónico TRASERO  (VERIFICAR: ver nota)     │        │
  │  A3  ◄── ECHO  ┘ VCC = 5V Arduino, GND común                           │        │
  │  D7  ◄── TXD   ┐ HC-05 (VCC 5V, GND común)                             │        │
  │  D13 ─ ─ RXD   ┘ OPCIONAL con divisor 1k/2k (sección 4)                │        │
  │  GND ──────────────────────────────────────────────────────────────────┼────────┘
  └────────────────────────────────────────────────────────────────────────┘
```

## 2. Tabla de pines

| Función | Pin Arduino | Destino | Observación |
|---|---|---|---|
| Motor A (der.) IN1 / IN2 | A0 / A1 | L298N #2 IN1 / IN2 | usados como salidas digitales |
| Motor B (der.) IN3 / IN4 | 6 / 9 | L298N #2 IN3 / IN4 | |
| Motor C (izq.) IN1 / IN2 | 8 / 12 | L298N #1 IN1 / IN2 | sentido invertido en software (`SENTIDO_C = -1`) |
| Motor D (izq.) IN3 / IN4 | 2 / 4 | L298N #1 IN3 / IN4 | sacudida de arranque |
| Sensor delantero TRIG / ECHO | 3 / 5 | HC-SR04 | |
| Sensor trasero TRIG / ECHO | **A2 / A3** | HC-SR04 | ver nota |
| HC-05 TXD | 7 | SoftwareSerial RX | 9600 baudios |
| HC-05 RXD | 13 (opcional) | SoftwareSerial TX | solo con divisor de tensión |
| ENA / ENB | — | puentes colocados | potencia siempre habilitada |

**Posición delantera/trasera de cada motor:** el código solo define el lado (A/B derecho, C/D izquierdo). La app dibuja A y C adelante; verifique con la prueba individual de motores y anote la posición real.

### Nota: sensor trasero (discrepancia)
El comentario del firmware original indica **TRIG = 10, ECHO = 11**, pero el código usa **TRIG = A2, ECHO = A3**. Ambos firmwares conservan **A2/A3**. Antes de las pruebas:
1. Verifique físicamente a qué pines está conectado el sensor trasero.
2. Envíe `D` desde Serial Bluetooth Terminal (o el Monitor Serie USB a 9600) y acerque la mano al sensor trasero: debe cambiar la lectura "Trasero".
3. Si está en 10/11, cambie `TRIG_TRAS`/`ECHO_TRAS` en el `.ino` (o recablee a A2/A3) y documente el cambio.

## 3. Comportamiento real del L298N con ENA/ENB puenteados

Según la hoja de datos del L298 (STMicroelectronics), con la entrada Enable en alto:

| IN1 | IN2 | Resultado |
|---|---|---|
| H | L | gira en un sentido |
| L | H | gira en el otro sentido |
| L | L | **frenado rápido** (motor en cortocircuito por los transistores inferiores) |
| H | H | **frenado rápido** (por los transistores superiores) |

La **parada libre** (motor suelto, "free running stop") solo se obtiene con **Enable en bajo**. Con los puentes ENA/ENB colocados **no es posible**: el comando `S` ("parar libre" en el original) en realidad también frena. La diferencia entre `S` y `X` es mínima en la práctica.
Para tener parada libre real habría que retirar los puentes y conectar ENA/ENB a pines del Arduino (no implementado: implica cambiar el cableado).

El PWM por software alterna "marcha" con IN1 = IN2 = LOW, es decir, entre pulsos el motor frena (decaimiento lento). Es el comportamiento del original y se mantiene.

## 4. Conexión opcional para telemetría (bidireccional)

Permite que la app reciba distancias, bloqueos, estado de motores, confirmaciones y eventos.

```
 Arduino D13 (TX, 5 V) ──[ R1 = 1 kΩ ]──┬──► HC-05 RXD (3,3 V)
                                         │
                                    [ R2 = 2 kΩ ]
                                         │
                                        GND
```

- Tensión en RXD ≈ 5 V × 2k / (1k + 2k) = **3,3 V**. También sirve 2,2 kΩ / 3,3 kΩ (≈ 3,0 V).
- El RXD del HC-05 trabaja a 3,3 V: **no conectarlo directo a 5 V** (algunos módulos lo toleran, no está garantizado).
- El TXD del HC-05 (3,3 V) hacia el pin 7 ya funciona: 3,3 V supera el umbral alto del ATmega328P a 5 V (0,6 × VCC = 3,0 V) con poco margen. Si hay errores de recepción, usar un adaptador de nivel bidireccional.
- El LED del pin 13 parpadeará al transmitir: es normal.
- Luego, en la app: Configuración → **Comunicación bidireccional** = activada, protocolo **Avanzado**.

**Precauciones:** desconectar la batería antes de cablear; GND común obligatorio; cables cortos; verificar con multímetro los 3,3 V en el punto medio del divisor antes de conectar el HC-05.

## 5. Alimentación y recomendaciones de hardware (no implementadas, sugeridas)

- Arrancar 4 motores a 255 genera un pico de corriente: si el Arduino se alimenta de la misma batería puede reiniciarse (caída de tensión). El firmware avanzado lo informa con el evento `BOOT` y nunca reanuda la marcha tras un reinicio.
- Durante el arranque del bootloader (≈1–2 s) los pines de motor quedan como entradas flotantes. Recomendado: **resistencias de 10 kΩ a GND en IN1–IN4** de ambos L298N.
- El L298N cae ≈2 V internamente: considerar la tensión real en los motores.

## Compatibilidad de placas

| Placa | Compila | Funciona con este cableado | Motivo |
|---|---|---|---|
| Uno / Nano (ATmega328P) | Sí | **Sí (referencia)** | |
| Mega 2560 | Sí | **No sin recablear** | SoftwareSerial RX no funciona en el pin 7 (solo 10–15, 50–53, A8–A15) |
| Leonardo / Micro | Sí | **No sin recablear** | RX solo en 8–11, 14–16; sin Timer2 (usa PWM en el loop) |

Compilación verificada con `arduino-cli` y core `arduino:avr` 1.8.8.
