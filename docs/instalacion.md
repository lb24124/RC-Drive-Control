# Manual de instalación y compilación

## 1. Instalar la app (APK)

1. Copie `releases/RC-Drive-Control-1.1.0.apk` al teléfono (cable USB, Drive, etc.).
2. Ábralo y permita "Instalar apps de origen desconocido" para la app desde la que lo abre.
3. Requisitos: **Android 7.0 (API 24) o superior**, Bluetooth Classic. Orientación horizontal.
4. Al abrir por primera vez, pulse **Conceder permisos** (Android 12+: "Dispositivos cercanos"; Android 6–11: "Ubicación", requerida por Android solo para buscar dispositivos).

> El APK entregado está firmado con la **clave de depuración** del entorno de compilación (válido para instalar y probar). Para distribuirlo, fírmelo con una clave propia (sección 3.3). Si instaló una versión firmada con otra clave, desinstálela antes.

## 2. Cargar el firmware en el Arduino

Archivos:
- `firmware/original/firmware_original.ino` — sin modificaciones (referencia).
- `firmware/avanzado/firmware_avanzado.ino` — mejorado (necesario para el protocolo Avanzado).

### Con Arduino IDE 2.x
1. Abra el `.ino`. El IDE pedirá moverlo a una carpeta con el mismo nombre: acepte (es un requisito del IDE).
2. Herramientas → Placa: **Arduino Uno** (o Nano; en Nano clones elegir "ATmega328P (Old Bootloader)" si falla la carga).
3. No hace falta desconectar el HC-05 (usa SoftwareSerial en el pin 7, no el puerto de carga). **Levante las ruedas** antes de cargar.
4. Cargar. Abra el Monitor Serie a 9600: debe mostrar `Listo - RCDC-AV 2.0.0 (PRIMERAS PRUEBAS…)`.

### Con arduino-cli
```bash
arduino-cli core install arduino:avr
```
```bash
mkdir -p /tmp/firmware_avanzado && cp firmware/avanzado/firmware_avanzado.ino /tmp/firmware_avanzado/
```
```bash
arduino-cli compile -b arduino:avr:uno /tmp/firmware_avanzado
```
```bash
arduino-cli upload -b arduino:avr:uno -p /dev/ttyUSB0 /tmp/firmware_avanzado
```

### Primeras pruebas físicas
El firmware avanzado arranca con `PRIMERAS_PRUEBAS = true`: potencia máxima 150/255 y **sacudida del motor D desactivada**. Cuando el vehículo esté verificado, cambie a `false` para recuperar los valores originales (255 y sacudida activa), o ajústelos desde la app.

## 3. Compilar el APK nuevamente

### 3.1 Android Studio
1. Android Studio (Narwhal 2025.1 o posterior), **File → Open** → carpeta `android-app`.
2. Espere la sincronización de Gradle (descarga dependencias la primera vez).
3. **Build → Build App Bundle(s)/APK(s) → Build APK(s)**.

### 3.2 Línea de comandos
Requisitos: JDK 17 o 21, Android SDK con `platforms;android-36`.
```bash
cd android-app
```
```bash
echo "sdk.dir=/ruta/al/Android/Sdk" > local.properties
```
```bash
./gradlew assembleRelease
```
Resultado: `android-app/app/build/outputs/apk/release/app-release.apk`.

Pruebas automáticas:
```bash
./gradlew testDebugUnitTest
```
```bash
./gradlew lintRelease
```
Firmware (lógica en PC, requiere g++):
```bash
firmware/pruebas/ejecutar_pruebas.sh
```

### 3.3 Firma propia (opcional)
```bash
keytool -genkeypair -v -keystore rcdrive.jks -alias rcdrive -keyalg RSA -keysize 2048 -validity 10000
```
Cree `android-app/keystore.properties` (no se versiona):
```
storeFile=../rcdrive.jks
storePassword=****
keyAlias=rcdrive
keyPassword=****
```
`./gradlew assembleRelease` usará esa clave automáticamente.

### Versiones utilizadas
Gradle 8.14.3 · Android Gradle Plugin 8.13.2 · Kotlin 2.2.21 · Compose BOM 2025.12.01 · compileSdk/targetSdk 36 · minSdk 24 · DataStore 1.1.7 · Coroutines 1.10.2. Existen versiones más nuevas; se eligió un conjunto estable y compatible entre sí.
