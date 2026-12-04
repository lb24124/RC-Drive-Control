# Protocolo de comunicación

Enlace: Bluetooth Classic SPP/RFCOMM (UUID `00001101-0000-1000-8000-00805F9B34FB`), HC-05 a **9600 baudios, 8N1**. ASCII.

La app tiene dos protocolos seleccionables (Configuración o pantalla de inicio):

| Protocolo | Firmware | Qué permite |
|---|---|---|
| **Compatible** | original o avanzado | comandos de una letra; sin curvas, sin potencia variable, sin watchdog, sin telemetría |
| **Avanzado** | solo `firmware_avanzado.ino` | conducción proporcional, curvas, watchdog, emergencia enclavada, parámetros, telemetría |

## 1. Comandos de una letra (compatibles con el original)

Aceptados por **ambos** firmwares, también desde Serial Bluetooth Terminal. Mayúsculas o minúsculas.

| Cmd | Función | Nota firmware avanzado |
|---|---|---|
| `F` `B` `L` `R` | adelante / atrás / giro izq. en eje / giro der. en eje | potencia = VM. Una orden idéntica repetida no reinicia nada |
| `S` | parar (IN1=IN2=LOW; con ENA/ENB puestos también frena) | prioridad absoluta, libera enclavamientos |
| `X` | frenado activo (IN1=IN2=HIGH) | prioridad absoluta |
| `D` | mostrar/ocultar distancias (Monitor Serie; por Bluetooth solo con TX cableado y telemetría activa) | |
| `1`–`4` | motor A–D adelante (prueba) | potencia = VP |
| `5`–`8` | motor A–D atrás (prueba) | |

**Cambio en el firmware avanzado:** tras un bloqueo por obstáculo, `F` (o `B`) se rechaza hasta recibir otra orden (p. ej. `S`), para que una orden repetida no reanude sola la marcha. Se controla con `LEGACY_REQUIERE_S_TRAS_BLOQUEO`.

### Cómo los envía la app (protocolo Compatible)
- Solo cuando el comando cambia (nunca repite `F`, para evitar reanudaciones involuntarias).
- `S` y `X` se envían 3 veces (0, 60, 120 ms) por si se pierde un byte.
- Prueba de motores: dígito al pulsar, `S` ×3 al soltar.
- **El firmware original no tiene watchdog:** si se pierde la conexión, el vehículo sigue ejecutando el último comando.

## 2. Tramas del protocolo avanzado (App → Arduino)

Formato: `<CUERPO*CS>` donde `CS` = XOR de todos los caracteres de `CUERPO`, en 2 dígitos hexadecimales.

Ejemplo: `<M,60,-20,0,17*XX>`. Se descartan tramas con checksum incorrecto, de más de 39 caracteres o que tarden más de 150 ms en completarse.

| Trama | Campos | Función |
|---|---|---|
| `M,acel,dir,flags,seq` | acel −100..100 (+ adelante); dir −100..100 (+ derecha); flags bit0 = freno; seq 0..255 | movimiento. **acel = 0 y dir ≠ 0 → giro sobre el eje.** También es el heartbeat |
| `T,motor,sentido,pot` | motor 0..3 (A..D); sentido −1/0/1; pot 0..100 % de VP | prueba individual; debe repetirse (watchdog) |
| `E` | — | **parada de emergencia enclavada** (frenado activo) |
| `A` | — | rearmar emergencia (además exige recibir neutro) |
| `H` | — | heartbeat sin orden |
| `Q` | — | pide identificación (`$F`) |
| `P,clave,valor` | ver tabla | cambia un parámetro (no se guarda en EEPROM) |

La app envía `M` cada **100 ms** (y al cambiar la orden, con un máximo de 20 tramas/s para no saturar 9600 baudios). Las órdenes de parada/emergencia van por un canal prioritario; la emergencia se envía como `X<E*CS>` repetida 3 veces.

### Parámetros `P`

| Clave | Rango | Valor inicial firmware | Original | Descripción |
|---|---|---|---|---|
| `VM` | 0–255 | 150 (*) | 255 | potencia máxima de marcha |
| `VP` | 0–255 | 150 (*) | 255 | potencia de prueba |
| `DA` | 0–255 | 255 | 255 | duty de arranque |
| `RA` | 1–255 | 255 | 255 | paso de rampa cada 10 ms (255 = sin rampa) |
| `DS` | 2–60 cm | 5 | 5 | distancia de seguridad |
| `ES` | 0/1 | 1 | 1 | arranque escalonado A20/B30/C10/D0 ms |
| `KI` | 0/1 | 0 (*) | 1 | sacudida del motor D |
| `KM` | 0–300 ms | 80 | 80 | duración de la sacudida |
| `GI` | 0–200 % | 100 | — | reducción de la rueda interior en curvas |
| `WD` | 200–3000 ms | 500 | — | watchdog |
| `TL` | 0–20 | 0 | — | telemetría cada n tramas (0 = no transmite) |
| `SE` | 0/1 | 1 | 1 | sensores activos |
| `DM` | 0–255 | 0 | — | duty mínimo (vencer rozamiento) |

(*) Con `PRIMERAS_PRUEBAS = true`. Con `false` arranca con los valores originales.

### Mezcla diferencial (firmware y app)
```
si acel = 0:   izq = dir,  der = −dir                      (giro sobre el eje)
si no:         ext = |acel|
               int = ext × (100 − |dir| × GI/100) / 100     (−ext .. ext)
               dir ≥ 0 → izq = ext, der = int ;  dir < 0 → izq = int, der = ext
               acel < 0 → se invierten ambos signos
potencia lado = valor × VM / 100
```
Los valores quedan siempre dentro de ±VM (normalizados).

## 3. Respuestas (Arduino → App)

Solo llegan si el **pin 13 está cableado al RXD del HC-05** (ver `conexiones.md`) y `TL > 0`. Formato `$CUERPO*CS` + salto de línea.

| Línea | Contenido |
|---|---|
| `$T,dDel,dTras,flags,A,B,C,D,seq` | distancias en cm (−1 sin eco, −2 sensores desactivados), banderas en hex, potencia aplicada por motor en % con signo respecto del vehículo, último seq recibido |
| `$V,código` | evento |
| `$C,clave,valor` | confirmación del parámetro aplicado (`$C,ERR,0` si la clave no existe) |
| `$F,RCDC-AV,2.0.0,1` | identificación (último campo: 1 = PWM por Timer2) |

Banderas de `$T`: bit0 bloqueo delantero · bit1 bloqueo trasero · bit2 enclavamiento avance · bit3 enclavamiento retroceso · bit4 emergencia · bit5 requiere neutro · bit6 prueba de motor · bit7 frenado activo · bit8 sin eco persistente delantero · bit9 ídem trasero · bit10 sensores desactivados · bit11 sesión de app activa.

Eventos: `BOOT` reinicio · `OBD`/`OBT` frenado por obstáculo · `BLD`/`BLT` orden rechazada por obstáculo · `SOL` suelte el control · `WDG` watchdog · `EST` emergencia · `ARM` rearmado.

**Ventana de transmisión:** `SoftwareSerial` es semidúplex (mientras transmite no recibe). Por eso el Arduino responde inmediatamente después de recibir una trama, en el hueco hasta la siguiente (≈100 ms), y la línea `$T` es corta (~35 ms). Con `TL = 3` se transmite ~1/3 del tiempo útil.

## 4. Robustez

- Un `<` perdido no convierte la trama en comandos de una letra: el primer carácter (`M`, `T`, `P`, …) no es un comando válido y el receptor ignora todo hasta `>` o fin de línea.
- `S` y `X` se aceptan siempre, incluso dentro de esa resincronización.
- Ninguna orden pendiente se acumula: la app solo conserva la **última** orden de movimiento sin enviar; las paradas descartan el movimiento pendiente.
