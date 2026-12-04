# Auditoría técnica

Fecha: 2026-12-03. Alcance: firmware original, firmware avanzado, app Android.
**Nada de este documento fue verificado con el vehículo real.** Lo indicado como "probado" se probó por compilación, pruebas automáticas en PC o simulación.

## 1. Análisis del firmware original

| # | Hallazgo | Riesgo | Tratamiento en el firmware avanzado |
|---|---|---|---|
| 1 | Sin watchdog: si se pierde la conexión, el último comando (`F`, `B`, prueba de motor) sigue indefinidamente | **Alto** | Watchdog de 500 ms (configurable) para tramas; frena y exige neutro |
| 2 | Sensor trasero: comentario 10/11, código A2/A3 | Medio | Se mantiene A2/A3; documentado para verificación física |
| 3 | `S` se describe como "parada libre", pero con ENA/ENB puenteados IN1=IN2=LOW es **frenado rápido** (hoja de datos L298). La parada libre es imposible con este cableado | Bajo (documentación) | Documentado; comportamiento conservado |
| 4 | Una orden repetida (`F` cada < 30 ms) reinicia `tOrden` y posterga indefinidamente los motores con retardo (B = 30 ms nunca arranca) | Medio con apps que repiten | Retardo medido desde el cambio de sentido de cada motor; orden idéntica repetida ignorada |
| 5 | Tras un bloqueo por obstáculo, una app que repite `F` reanuda sola al despejarse | **Alto** con apps que repiten | Enclavamiento por sentido: hay que soltar (`S` / acelerador a 0) y volver a ordenar |
| 6 | Ausencia de eco tratada como "libre": reinicia la cuenta. Un obstáculo a < 2 cm (fuera del rango del HC-SR04) o un sensor desconectado nunca bloquean | Medio | Sin eco ni confirma ni libera de inmediato; libera tras 8 lecturas seguidas (≈0,5 s); aviso de "sin eco persistente" |
| 7 | Sin histéresis: oscilación de bloqueo en el límite | Bajo | Histéresis de 2 cm y 2 confirmaciones para liberar |
| 8 | `pulseIn` bloquea hasta ≈4 ms cada 30 ms y congela el PWM por software del loop: con potencia < 255 deforma el ciclo de trabajo | Medio a potencia reducida (nulo a 255) | PWM por interrupción del Timer2 (100 Hz, 100 pasos) + `pulseInLong` |
| 9 | Inversión de sentido inmediata (p. ej. `F`→`B`): pico de corriente y esfuerzo mecánico | Medio | Pausa de 100 ms con el motor detenido antes de invertir |
| 10 | La sacudida de D se repite en cada cambio de sentido de D (F→L→F…) | Bajo | Solo al cambiar de sentido y como máximo 1 vez por segundo; desactivada en primeras pruebas |
| 11 | Frenado por obstáculo usa `S` (LOW/LOW), no `X` | Bajo (ambos frenan) | Usa frenado activo (HIGH/HIGH) |
| 12 | Prueba de motores sin watchdog ni límite de potencia | Medio | Watchdog y potencia de prueba configurable |
| 13 | Distancia mínima 5 cm: cada sensor se lee cada 60 ms y se exigen 2 confirmaciones → 60–120 ms de reacción + frenado. A 1 m/s el vehículo recorre 6–12 cm: puede tocar el obstáculo | **Alto** a velocidad alta | Configurable (2–60 cm). Se conserva 5 cm como valor inicial (pedido); **recomendado 15–25 cm** tras medir |
| 14 | Pines de motor flotantes durante el bootloader (≈1–2 s) | Bajo/medio | `setup()` los pone en LOW primero; recomendado pull-down 10 kΩ (hardware) |
| 15 | Un reinicio por caída de batería deja el sistema listo para la próxima orden | Medio | Tras reiniciar exige neutro; evento `BOOT` |
| 16 | `kickHasta` compara `millis()` sin contemplar desborde (49 días) | Muy bajo | Comparación con resta con signo |
| 17 | `D` solo imprime por USB (TX Bluetooth no cableado) | Informativo | También por Bluetooth si se cablea TX |
| 18 | Arranque de 4 motores a 255 + sacudida: pico de corriente | Medio | Escalonado conservado; sacudida configurable; documentado |

## 2. Diferencias entre firmware original y avanzado

**Sin cambios:** pines, sentido de motores (1, 1, −1, 1), factor 100 %, arranque escalonado A20/B30/C10/D0 ms, sacudida solo en D de 80 ms en sentido contrario, PWM 100 Hz, timeout de eco 4000 µs, lecturas alternadas cada 30 ms, 2 confirmaciones, distancia 5 cm, comandos de una letra, 9600 baudios.

**Cambios:**
1. Protocolo avanzado con checksum (`M`, `T`, `E`, `A`, `H`, `Q`, `P`) además de los comandos originales.
2. Conducción proporcional y curvas por mezcla diferencial con factor de giro.
3. Watchdog, emergencia enclavada, neutro obligatorio tras reinicio/watchdog/rearme.
4. Enclavamiento de reanudación tras obstáculo (también para `F`/`B` repetidos: `LEGACY_REQUIERE_S_TRAS_BLOQUEO`).
5. Bloqueo de curvas con componente de avance/retroceso.
6. Retardo escalonado por motor desde el cambio de sentido; orden repetida ignorada.
7. Sacudida limitada (1/s) y desactivada en `PRIMERAS_PRUEBAS`.
8. Pausa de 100 ms antes de invertir.
9. Filtrado de sensores (lecturas inválidas, sin eco, histéresis).
10. PWM por Timer2 con acceso directo a puertos; `pulseInLong`.
11. Frenado activo ante obstáculo.
12. Parámetros en tiempo de ejecución (no persistentes) y confirmación `$C`.
13. Telemetría y eventos en la ventana posterior a cada trama recibida.
14. `PRIMERAS_PRUEBAS = true`: potencia 150/255 y sin sacudida.

Recursos (Uno): 13 330 bytes de flash (41 %), 890 bytes de RAM (43 %). Original: 5 752 / 553.

## 3. Restricciones del hardware

- HC-05 solo transmite al Arduino (RXD sin cablear) → sin telemetría ni confirmaciones hasta cablear pin 13 con divisor.
- SoftwareSerial es semidúplex a 9600 baudios: al transmitir no recibe; capacidad ≈960 bytes/s.
- Con ENA/ENB puenteados no hay parada libre.
- HC-SR04: rango útil ≈2–400 cm; con timeout de 4000 µs el máximo es ≈68 cm. No detecta obstáculos laterales ni superficies muy inclinadas/absorbentes.
- Placa de referencia Uno/Nano: SoftwareSerial en pin 7 no funciona en Mega ni Leonardo.

## 4. Estado de verificación

Leyenda: ✅ verificado por el medio indicado · ⚠️ implementado, requiere verificación física · ❌ no verificable en este entorno.

| Ítem | Implementado | Verificación realizada | Verificación física pendiente |
|---|---|---|---|
| Compilación firmware original | Sí | ✅ arduino-cli, Uno | carga en la placa |
| Compilación firmware avanzado | Sí | ✅ Uno, Nano, Mega, Leonardo (compila) | carga en la placa |
| Lógica firmware avanzado | Sí | ✅ 55 comprobaciones en PC con stub de Arduino | ⚠️ todo el comportamiento eléctrico |
| Compilación APK / ausencia de errores | Sí | ✅ `assembleRelease`, 0 errores de compilación, lint sin errores, 39 pruebas unitarias (v1.1.0) | — |
| Modo táctil | Sí | ✅ pruebas unitarias del mapeo | ⚠️ tacto real, multitáctil en el teléfono |
| Pulsaciones simultáneas (multitáctil y teclado) | Sí | ✅ teclado: pruebas unitarias. Multitáctil: cada control procesa su propio puntero (Compose) | ⚠️ en dispositivo |
| Modo teclado | Sí | ✅ pruebas unitarias (combinaciones, opuestas, repeticiones, última tecla) | ⚠️ teclado BT/OTG real |
| Comunicación Bluetooth / HC-05 | Sí (SPP RFCOMM, APIs oficiales) | ❌ sin hardware Bluetooth en el entorno | ⚠️ conexión real con HC-05 |
| Compatibilidad comandos originales | Sí | ✅ pruebas firmware + app (`F`, `S`×3, `1`–`8`) | ⚠️ con firmware original |
| Conducción diferencial | Sí | ✅ pruebas de la mezcla (firmware y app iguales) | ⚠️ comportamiento real de giro (patinamiento 4WD) |
| Arranque escalonado | Sí | ✅ prueba en PC (tiempos) | ⚠️ |
| Sacudida motor D | Sí (desactivada por defecto) | ✅ prueba en PC (una vez por orden) | ⚠️ efecto en corriente, sensores y motor |
| Sensores ultrasónicos | Sí | ✅ lógica de filtrado en PC | ⚠️ lecturas reales, pines del trasero |
| Frenado por obstáculos | Sí | ✅ PC y simulador | ⚠️ distancia real de frenado |
| Parada de emergencia | Sí | ✅ PC, unitarias, simulador | ⚠️ |
| Pérdida de conexión (watchdog) | Sí (firmware avanzado) | ✅ PC y simulador | ⚠️ apagando Bluetooth en marcha |
| Pérdida de foco | Sí | ✅ unitarias (controlador) | ⚠️ en dispositivo |
| Reconexión sin movimiento involuntario | Sí | ✅ unitarias (neutro obligatorio) | ⚠️ |
| Prueba individual de motores | Sí | ✅ unitarias y PC (watchdog incluido) | ⚠️ |
| Configuración y confirmación | Sí | ✅ PC (`$C`), unitarias de parámetros | ⚠️ requiere TX cableado |
| Modo simulación | Sí | ✅ unitarias del simulador | — |
| Calidad visual | Sí | ❌ capturas no ejecutadas (ver §5) | ⚠️ revisar en teléfono y distintos tamaños |
| Ejecución de la app en un dispositivo | — | ❌ el entorno no tiene emulador (sin KVM) | ⚠️ **pendiente** |

## 5. Capturas de pantalla

Las pruebas `ScreenshotTest` (Robolectric, opcionales con `-Pscreenshots`) generan imágenes de las pantallas en `android-app/app/build/screenshots/`.
**No se pudieron ejecutar en este entorno:** Maven Central respondió HTTP 429 (demasiadas solicitudes) al descargar el runtime gráfico de Robolectric. Por lo tanto **la calidad visual no fue verificada con capturas**; solo se verificó que las pantallas compilan. Ejecútelas en Android Studio o revise la app en un teléfono.

## 6. Limitaciones conocidas

- Firmware original: sin parada por pérdida de conexión (la app lo advierte).
- Sin telemetría (cableado actual) la app muestra comandos **solicitados**, no valores reales.
- Los parámetros del firmware no persisten tras reiniciar el Arduino (la app los reenvía al conectar).
- El simulador no modela retardos escalonados, sacudida ni la parte eléctrica.
- Giros sobre el eje permitidos con obstáculos: los sensores no cubren los laterales.
- Distancia de seguridad de 5 cm probablemente insuficiente a alta velocidad.
- APK firmado con clave de depuración.
