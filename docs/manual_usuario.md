# Manual de usuario

Contenido: [1. Emparejamiento Bluetooth](#1-emparejamiento-bluetooth) · [2. Pantalla de inicio](#2-pantalla-de-inicio) · [3. Conducción táctil](#3-conducción-táctil) · [4. Conducción con teclado](#4-conducción-con-teclado) · [5. Modo simulación](#5-modo-simulación) · [6. Configuración](#6-configuración) · [7. Seguridad](#7-seguridad)

---

## 1. Emparejamiento Bluetooth

El HC-05 usa Bluetooth **Classic** (no BLE). Se empareja una sola vez.

**Opción A — desde Android (recomendada)**
1. Encienda el vehículo (LED del HC-05 parpadeando rápido = sin conexión).
2. Android → Ajustes → Bluetooth → Vincular nuevo dispositivo → **HC-05**.
3. PIN: **1234** (algunos módulos: **0000**).

**Opción B — desde la app**
1. Inicio → **Buscar**. Aparecen los dispositivos cercanos (el HC-05 se destaca).
2. Seleccione el dispositivo "Nuevo" → **Emparejar** → ingrese el PIN.

**Conectar**
1. Seleccione el HC-05 en la lista → **Conectar**. En la mayoría de los módulos el LED del HC-05 pasa de parpadeo rápido a 2 destellos cada ~2 s.
2. La app recuerda el último dispositivo.
3. **Desconectar** envía una parada (`S`) y cierra la conexión.

Si no conecta: verifique que ninguna otra app (p. ej. Serial Bluetooth Terminal) esté conectada al HC-05: admite **una sola conexión**.

Puede cambiar entre conducción táctil, teclado y diagnóstico **sin volver a emparejar ni reconectar**: al cambiar de pantalla el vehículo se detiene y exige soltar los controles.

## 2. Pantalla de inicio

- **Conexión Bluetooth:** estado, lista de dispositivos, Buscar / Emparejar / Conectar / Desconectar.
- **Protocolo:** *Compatible* (firmware original) o *Avanzado* (firmware mejorado). Debe coincidir con el firmware cargado.
- **Conducción táctil** / **Conducción con teclado**.
- **Modo simulación** (sin vehículo).
- **Diagnóstico**, **Prueba de motores**, **Configuración**.

## 3. Conducción táctil

Pantalla horizontal en tres sectores. Los botones funcionan **mientras se mantienen pulsados**.

| Sector | Control | Comando | Uso |
|---|---|---|---|
| Izquierdo | **▲ ADELANTE** | `F` | avanzar |
| | **▼ ATRÁS** | `B` | retroceder |
| | **◀ IZQUIERDA** | `L` | giro sobre el propio eje a la izquierda (izquierdos atrás, derechos adelante) |
| | **▶ DERECHA** | `R` | giro sobre el propio eje a la derecha (izquierdos adelante, derechos atrás) |
| | soltar el botón | `S` | parada |
| Central | **Vehículo visto desde arriba** | — | estado de los motores, obstáculos, comando actual y advertencias |
| Derecho | **FRENAR X** | `X` | frenado activo mientras se mantiene; **prioridad absoluta** |
| | **PARADA DE EMERGENCIA** | `X` | frena y bloquea; luego **REARMAR** (con todos los controles sueltos) |
| | **Potencia** | — | solo con protocolo Avanzado |

Reglas de seguridad:
- Dos botones de dirección a la vez → parada (`S`). Hay que soltar todos y volver a pulsar.
- Después de frenar, aunque se mantenga pulsada una dirección, el vehículo **no** reanuda: hay que soltar y volver a pulsar.
- Un botón mantenido envía el comando **una sola vez** (no se repite): no reinicia el arranque escalonado ni la sacudida del motor D.

**Etiqueta de datos** en el vehículo central:
- **REAL (telemetría):** valores informados por el Arduino (requiere conexión bidireccional).
- **SOLICITADO (comando):** lo que la app está pidiendo; no confirma que el vehículo lo ejecute.
- **SIMULADO:** modo simulación.

Firmware recomendado para la cruceta: `firmware/cruceta/firmware_cruceta.ino` con protocolo **Compatible**.

## 4. Conducción con teclado

Conecte un teclado por Bluetooth (Ajustes de Android → Bluetooth) o por **USB OTG**. El teclado se usa **a la vez** que la conexión Bluetooth con el vehículo. Las teclas se traducen al protocolo; nunca se envían crudas al Arduino.

| Tecla | Función |
|---|---|
| W / ↑ | avanzar |
| S / ↓ | retroceder |
| A / ← | girar a la izquierda |
| D / → | girar a la derecha |
| Espacio | `X` frenado activo (mientras se mantiene) |
| Esc | parada de emergencia (también funciona en la pantalla táctil y en diagnóstico) |
| + / − | aumentar / disminuir potencia (también `=` y teclado numérico) |

Reglas (misma lógica que la cruceta):
- Una sola dirección a la vez: W = `F`, S = `B`, A = `L`, D = `R`. A y D giran **sobre el propio eje** (no hay curvas).
- Dos direcciones a la vez → parada; hay que soltar todo y volver a pulsar.
- Espacio = `X` con prioridad; al soltarlo hay que volver a pulsar la dirección. Esc = parada de emergencia (`X` enclavada).
- Al soltar las teclas de movimiento se envía `S`.
- Las repeticiones automáticas de una tecla mantenida se ignoran.
- Si la app pierde el foco (notificación, otra app, pantalla apagada) o el teclado se desconecta, el vehículo se detiene y hay que soltar y volver a pulsar.
- **Protocolo Compatible:** +/− no disponible (potencia fija en el firmware).
- Reasignar teclas: Configuración → Asignación de teclas → **Reasignar** y pulse la tecla nueva.

Las teclas activas se iluminan en pantalla. Arriba a la izquierda se indica si Android detecta un teclado físico.

## 5. Modo simulación

Inicio → **Modo simulación**. Permanece la etiqueta **MODO SIMULACIÓN** en todas las pantallas y **no se envía nada al vehículo real** (la conexión Bluetooth se cierra).

Botón **Panel sim.** (barra superior):
- Distancia del obstáculo delantero/trasero o "sin eco". La distancia **disminuye al avanzar** hacia el obstáculo: permite ver el frenado automático.
- **Simular desconexión:** el vehículo simulado deja de recibir órdenes y su watchdog lo detiene.

El simulador reproduce la lógica de seguridad del firmware avanzado (y del original si el protocolo es Compatible). No simula la parte eléctrica, los retardos escalonados ni la sacudida.

## 6. Configuración

Se divide en:
- **Aplicación (local):** modalidad predeterminada, protocolo, conexión bidireccional, volante (sensibilidad, zona muerta, giro máximo), teclado, sonidos, vibraciones, reconexión automática, tema visual, asignación de teclas.
- **Firmware avanzado (se envía al Arduino):** potencia máxima y de prueba, aceleración progresiva, distancia de seguridad, arranque escalonado, sacudida del motor D, factor de giro, watchdog, sensores, frecuencia de telemetría. Cada valor muestra si el Arduino lo **confirmó** (requiere conexión bidireccional). No se guardan en el Arduino: la app los reenvía al conectar.

Con el protocolo Compatible los parámetros del firmware no se pueden cambiar desde la app (están fijos en el `.ino`).

## 7. Seguridad

- Haga las primeras pruebas con **ruedas levantadas** y potencia reducida.
- **Firmware original:** si se corta la conexión, el vehículo **sigue** con la última orden. Use el firmware avanzado para tener watchdog.
- Al conectar, reconectar, cambiar de pantalla o volver a la app, hay que **soltar todos los controles** antes de que el vehículo acepte una orden.
- Al despejarse un obstáculo el vehículo **no** reanuda solo: suelte y vuelva a ordenar.
- Los giros sobre el eje no se bloquean: **los sensores no ven obstáculos laterales**.
- "Sin eco" no garantiza que el camino esté libre.
- La reconexión automática nunca reanuda el movimiento.
