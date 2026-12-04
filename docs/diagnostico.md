# Diagnóstico y solución de problemas

## 1. Pantalla de diagnóstico

- **Prueba individual de motores** (A/B lado derecho, C/D lado izquierdo). Mantenga pulsado ▲ Adelante o ▼ Atrás; **al soltar se detiene**. Hágalo con las **ruedas levantadas**.
  - Firmware original: envía `1`–`8` y `S` ×3 al soltar. Potencia fija 255. **Sin watchdog**: si se corta la conexión con el botón pulsado, el motor sigue girando.
  - Firmware avanzado: trama `T` cada 100 ms con la potencia elegida; el watchdog corta la prueba si se pierde la conexión.
- **Probar emergencia / Rearmar**, **S parar**, **X freno**, **D distancias**.
- **Estado:** conexión, protocolo, firmware identificado, telemetría, tramas enviadas/recibidas/dañadas, último envío, sensores y bloqueos.
- **Registro** de comandos enviados (azul) y recibidos (verde), con pausa y limpieza. Las tramas `M` repetidas solo se registran cuando cambia su contenido.

### Secuencia de verificación recomendada (ruedas levantadas)
1. Cada motor ▲ y ▼: confirme que gira la rueda esperada y en el sentido correcto. Anote si A/C son delanteros.
2. Si un motor gira al revés: cambie su `SENTIDO` (1 ↔ −1) en el `.ino`.
3. `D` + Monitor Serie (USB, 9600): mueva la mano frente a cada sensor y verifique las distancias. Confirme los pines del sensor trasero (A2/A3 vs 10/11).
4. Conducción a baja potencia en el suelo, con espacio libre.
5. Obstáculo: acérquese lentamente a una pared y verifique el frenado. Ajuste la distancia de seguridad.
6. Desconexión: con el vehículo avanzando lento, apague el Bluetooth del teléfono. **Firmware avanzado:** debe frenar en ≈0,5 s. **Original:** seguirá avanzando (limitación conocida).

## 2. Problemas frecuentes

| Síntoma | Causa probable | Solución |
|---|---|---|
| No aparece el HC-05 | No emparejado, sin permisos, Bluetooth apagado | Empareje desde Ajustes de Android (PIN 1234/0000). Conceda permisos. En Android ≤ 11 active la Ubicación para buscar |
| "No se pudo conectar" | Otro dispositivo/app conectado; HC-05 sin alimentación; fuera de alcance | Cierre Serial Bluetooth Terminal; reinicie el vehículo; acérquese |
| Conecta pero el vehículo no responde | Protocolo incorrecto | Firmware original → protocolo **Compatible**. El firmware avanzado acepta ambos protocolos; el protocolo Avanzado solo funciona con `firmware_avanzado.ino` |
| Responde con Compatible pero no con Avanzado | Firmware original cargado | Cargue `firmware_avanzado.ino` |
| Aviso "Suelte todos los controles" | Seguridad tras conectar, cambiar pantalla o perder foco | Suelte pedales/teclas/volante y vuelva a ordenar |
| Se detiene al rato de avanzar | Watchdog (pérdida de tramas), obstáculo, o reinicio del Arduino por caída de batería | Ver eventos en Diagnóstico (`WDG`, `OBD`, `BOOT`). Verifique batería y cables |
| Evento `BOOT` durante la marcha | El Arduino se reinició (pico de corriente) | Batería cargada, alimentación separada del Arduino, arranque escalonado activo, sacudida desactivada |
| Avance bloqueado sin obstáculo visible | Sensor delantero con lecturas cortas (suelo, ángulo, ruido) | Diagnóstico → `D`; revise montaje y ángulo; ajuste la distancia |
| "Sin eco persistente" | Nada a menos de ~68 cm, o sensor desconectado | Normal en espacios abiertos; si hay un objeto cerca y no lo detecta, revisar cableado |
| No llega telemetría | TX no cableado, divisor incorrecto, "bidireccional" desactivado | Ver `conexiones.md` §4; active la opción; protocolo Avanzado |
| Muchas "tramas dañadas" | Interferencia, nivel lógico, alimentación ruidosa | Cables cortos, GND común, divisor correcto, condensador 100 µF en la alimentación del HC-05 |
| Teclado no responde | Pantalla incorrecta o teclado no detectado | Use la pantalla **Conducción con teclado**; verifique "Teclado físico detectado" |
| Un motor no gira en la prueba | Cableado/driver/motor | Pruebe el sentido contrario; intercambie motores para aislar la falla |
| Con potencia reducida los motores zumban sin girar | Duty insuficiente para vencer el rozamiento | Suba la potencia o use `DM` (duty mínimo) |

## 3. Diagnóstico sin la app

Serial Bluetooth Terminal (o Monitor Serie USB a 9600) acepta los comandos de una letra en ambos firmwares. El firmware avanzado también acepta tramas escritas a mano, por ejemplo `<Q*51>` (identificación) — requiere TX cableado para ver la respuesta por Bluetooth; por USB se ve siempre.

## 4. Pruebas automáticas incluidas

| Prueba | Comando | Qué verifica |
|---|---|---|
| Lógica de los firmwares avanzado (55) y cruceta (34) en PC | `firmware/pruebas/ejecutar_pruebas.sh` | arranque detenido, comandos originales, escalonado, sacudida única, obstáculos, enclavamientos, curvas, giro en eje, watchdog (también en prueba de motores), emergencia, tramas dañadas, prioridad de paradas, pausa de inversión, parámetros, ausencia de eco |
| Unitarias Android (39) | `cd android-app && ./gradlew testDebugUnitTest` | protocolo y checksum, mezcla diferencial, teclado, cruceta (F/B/L/R/S/X, prioridad del freno, dos botones a la vez), controlador de conducción (neutro, emergencia, foco, ritmo de envío, compatibles), simulador |
| Capturas de pantalla (opcional, descarga Robolectric) | `./gradlew testDebugUnitTest -Pscreenshots --tests '*ScreenshotTest*'` | genera `app/build/screenshots/*.png` (Robolectric) |

Estas pruebas **no reemplazan** la verificación con el hardware real.
