# RC Drive Control

Aplicación Android nativa (Kotlin + Jetpack Compose) y firmware Arduino para controlar por **Bluetooth Classic (HC-05, SPP/RFCOMM)** un vehículo de 4 motores DC con 2 drivers L298N, dirección diferencial y 2 sensores ultrasónicos.

- Conducción **táctil** con cruceta de 4 botones (`F` `B` `L` `R`, soltar = `S`) y botón **FRENAR** (`X`).
- Conducción con **teclado físico** (Bluetooth o USB OTG, teclas reasignables).
- **Modo simulación**, **diagnóstico** y **prueba individual de motores**.
- Dos protocolos: **Compatible** (comandos originales `F B L R S X D 1–8`) y **Avanzado** (proporcional, curvas, watchdog, telemetría).
- Funciona sin Internet. Interfaz en español, horizontal, tema oscuro deportivo.
- **Versión web** (Chrome en PC Windows y Android, Web Serial): https://rc-drive-control.vercel.app — código en [`web-app/`](web-app/README.md).

## Contenido

```
RC-Drive-Control/
├── android-app/                     Proyecto Android Studio / Gradle
├── firmware/
│   ├── original/firmware_original.ino   Firmware actual, sin modificar
│   ├── avanzado/firmware_avanzado.ino   Firmware mejorado (mismo cableado)
│   ├── cruceta/firmware_cruceta.ino     Original + sensor delantero 15 cm (para la cruceta)
│   └── pruebas/                         Pruebas de lógica del firmware en PC
├── docs/
│   ├── conexiones.md    Diagrama de conexiones, L298N, cableado opcional de telemetría
│   ├── protocolo.md     Protocolo de comunicación
│   ├── instalacion.md   Instalación del APK, carga del firmware, recompilación
│   ├── manual_usuario.md  Emparejamiento, conducción táctil y con teclado, simulación, configuración
│   ├── diagnostico.md   Diagnóstico y solución de problemas
│   └── auditoria.md     Análisis del original, diferencias, estado de verificación
├── releases/
│   ├── RC-Drive-Control-1.1.0.apk   Versión actual (cruceta)
│   └── RC-Drive-Control-1.0.0.apk   Versión anterior (volante y pedales)
└── README.md
```

## Inicio rápido

1. Cargue `firmware/cruceta/firmware_cruceta.ino` en el Arduino Uno/Nano (o mantenga el original). Ver [instalacion.md](docs/instalacion.md).
2. Instale `releases/RC-Drive-Control-1.1.0.apk` (Android 7.0+). Se instala como actualización de la 1.0.0.
3. Empareje el HC-05 (PIN 1234/0000), conéctese desde la app y elija el protocolo **Compatible**.
4. **Primeras pruebas con las ruedas levantadas**: Diagnóstico → prueba de cada motor.

## Arquitectura de la app (MVVM)

| Capa | Paquete | Contenido |
|---|---|---|
| Interfaz gráfica | `ui/screens`, `ui/theme` | pantallas Compose: inicio, táctil, teclado, diagnóstico, configuración |
| Controles táctiles | `ui/components` | volante, pedales, botón mantener-pulsado, vista del vehículo |
| Controles de teclado | `control/DriveInputs.kt`, `MainActivity.dispatchKeyEvent` | traducción de teclas a órdenes |
| Seguridad / conducción | `control/DriveController.kt` | neutro obligatorio, emergencia enclavada, foco, ritmo de envío |
| Protocolo | `protocol/` | codificación, checksum, telemetría, mezcla diferencial |
| Bluetooth | `link/` | SPP/RFCOMM, descubrimiento, emparejamiento, cola con prioridad |
| Configuración | `settings/` | DataStore |
| Simulación | `sim/` | vehículo simulado con la lógica del firmware avanzado |
| ViewModel | `MainViewModel.kt` | StateFlow, corrutinas |

La seguridad principal está en el **firmware avanzado** (watchdog, bloqueos, emergencia); la app agrega una segunda capa.

## Versiones

| Versión | Cambios |
|---|---|
| **1.1.0** | Cruceta direccional (`F` `B` `L` `R`, soltar = `S`) y botón FRENAR (`X`) en lugar de volante, acelerador y selector de marcha. Teclado con la misma lógica (A/D = giro sobre el eje). Freno con prioridad, dos direcciones a la vez = parada, sin reanudación tras frenar. Nuevo `firmware_cruceta.ino` (sensor delantero a 15 cm). |
| 1.0.0 | Versión inicial: volante, acelerador, marchas D/R/EJE, protocolos Compatible y Avanzado. |

## Estado (2026-12-04)

**Implementado:** todo lo listado arriba. **Verificado sin hardware:**
- Firmware original y avanzado compilan (arduino-cli, core AVR 1.8.8). Avanzado en Uno: 41 % flash, 43 % RAM.
- Firmware cruceta: compila (Uno y Nano); **34/34** comprobaciones de lógica en PC (comandos, giros, sensor delantero a 15 cm, sin reanudación).
- Firmware avanzado: **55/55** comprobaciones de lógica en PC (`firmware/pruebas`).
- App 1.1.0: compila sin errores; **39/39** pruebas unitarias; lint sin errores; APK release generado.

**No verificado (requiere el vehículo y un teléfono):** conexión real con el HC-05, comportamiento de motores, sensores, distancias de frenado, multitáctil y teclado en dispositivo. El entorno de desarrollo no dispone de emulador Android ni de Bluetooth, y las capturas de pantalla automáticas no pudieron ejecutarse (Maven Central devolvió 429), por lo que **el aspecto visual no fue revisado**. Detalle en [auditoria.md](docs/auditoria.md).

**Advertencias importantes**
- Firmware original: **no se detiene al perder la conexión**.
- Verifique los pines del sensor trasero (código A2/A3; comentario original 10/11).
- Con ENA/ENB puenteados no existe parada libre: `S` y `X` frenan.
- 5 cm de distancia de seguridad es probablemente poco a velocidad alta; mida y ajuste.
