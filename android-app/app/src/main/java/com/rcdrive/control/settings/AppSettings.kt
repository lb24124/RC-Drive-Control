package com.rcdrive.control.settings

import android.view.KeyEvent
import com.rcdrive.control.protocol.ProtocolMode

enum class DriveMode { TOUCH, KEYBOARD }
enum class VisualTheme(val label: String) { RACING("Deportivo rojo"), NEON("Carbono cian"), HIGH_CONTRAST("Alto contraste") }

/** Acciones del teclado fisico (reasignables). */
enum class KeyAction(val label: String) {
    FORWARD("Avanzar"), BACKWARD("Retroceder"), LEFT("Girar izquierda"), RIGHT("Girar derecha"),
    FORWARD_ALT("Avanzar (alternativa)"), BACKWARD_ALT("Retroceder (alternativa)"),
    LEFT_ALT("Izquierda (alternativa)"), RIGHT_ALT("Derecha (alternativa)"),
    BRAKE("Frenado activo"), EMERGENCY("Parada de emergencia"),
    POWER_UP("Aumentar potencia"), POWER_DOWN("Disminuir potencia"),
}

val DEFAULT_KEYS: Map<KeyAction, Int> = mapOf(
    KeyAction.FORWARD to KeyEvent.KEYCODE_W,
    KeyAction.BACKWARD to KeyEvent.KEYCODE_S,
    KeyAction.LEFT to KeyEvent.KEYCODE_A,
    KeyAction.RIGHT to KeyEvent.KEYCODE_D,
    KeyAction.FORWARD_ALT to KeyEvent.KEYCODE_DPAD_UP,
    KeyAction.BACKWARD_ALT to KeyEvent.KEYCODE_DPAD_DOWN,
    KeyAction.LEFT_ALT to KeyEvent.KEYCODE_DPAD_LEFT,
    KeyAction.RIGHT_ALT to KeyEvent.KEYCODE_DPAD_RIGHT,
    KeyAction.BRAKE to KeyEvent.KEYCODE_SPACE,
    KeyAction.EMERGENCY to KeyEvent.KEYCODE_ESCAPE,
    KeyAction.POWER_UP to KeyEvent.KEYCODE_PLUS,
    KeyAction.POWER_DOWN to KeyEvent.KEYCODE_MINUS,
)

/** Teclas adicionales equivalentes (teclado numerico / '=' sin Shift para '+'). */
val EXTRA_KEYS: Map<Int, KeyAction> = mapOf(
    KeyEvent.KEYCODE_NUMPAD_ADD to KeyAction.POWER_UP,
    KeyEvent.KEYCODE_EQUALS to KeyAction.POWER_UP,
    KeyEvent.KEYCODE_NUMPAD_SUBTRACT to KeyAction.POWER_DOWN,
)

/**
 * Configuracion completa. Los campos "fw*" son parametros del Arduino (solo firmware
 * avanzado) que se envian con <P,clave,valor>; el resto son locales de la app.
 */
data class AppSettings(
    // ---- Locales (app) ----
    val driveMode: DriveMode = DriveMode.TOUCH,
    val protocol: ProtocolMode = ProtocolMode.COMPATIBLE,
    /** El TX del Arduino (pin 13) esta cableado al RXD del HC-05 (telemetria). */
    val bidirectional: Boolean = false,
    val steeringSensitivity: Int = 100,     // % (50..200)
    val steeringDeadZone: Int = 5,          // % (0..30)
    val steeringMaxAngle: Int = 135,        // grados de giro del volante virtual
    val keyboardPowerStep: Int = 10,        // % por pulsacion de +/-
    val keyboardTurnPct: Int = 100,         // % de direccion al girar con teclado en marcha
    val sounds: Boolean = true,
    val vibration: Boolean = true,
    val autoReconnect: Boolean = false,
    val theme: VisualTheme = VisualTheme.RACING,
    val keyBindings: Map<KeyAction, Int> = DEFAULT_KEYS,
    val lastDeviceAddress: String? = null,
    val lastDeviceName: String? = null,
    // ---- Firmware avanzado (Arduino) ----
    val fwMaxPower: Int = 150,              // VM 0..255 (original 255; reducido para primeras pruebas)
    val fwTestPower: Int = 150,             // VP 0..255
    val fwProgressive: Boolean = false,     // RA: false = 255 (sin rampa, como el original)
    val fwRampMs: Int = 800,                // tiempo de 0 a maximo con rampa
    val fwSafetyDistance: Int = 5,          // DS cm (original 5)
    val fwStaggered: Boolean = true,        // ES
    val fwKick: Boolean = false,            // KI (original activo; desactivado para primeras pruebas)
    val fwKickMs: Int = 80,                 // KM
    val fwTurnFactor: Int = 100,            // GI 0..200
    val fwWatchdogMs: Int = 500,            // WD 200..3000
    val fwSensors: Boolean = true,          // SE
    val fwTelemetryEvery: Int = 3,          // TL (si bidirectional): cada n tramas
) {
    /** Paso de rampa por cada 10 ms equivalente al tiempo configurado. */
    val fwRampStep: Int get() = if (!fwProgressive) 255 else (255 * 10 / fwRampMs.coerceIn(10, 5000)).coerceIn(1, 255)

    /** Parametros a enviar al firmware avanzado, en orden (TL primero habilita las respuestas). */
    fun firmwareParams(): List<Pair<String, Int>> = listOf(
        "TL" to (if (bidirectional) fwTelemetryEvery.coerceIn(1, 20) else 0),
        "VM" to fwMaxPower.coerceIn(0, 255),
        "VP" to fwTestPower.coerceIn(0, 255),
        "RA" to fwRampStep,
        "DS" to fwSafetyDistance.coerceIn(2, 60),
        "ES" to if (fwStaggered) 1 else 0,
        "KI" to if (fwKick) 1 else 0,
        "KM" to fwKickMs.coerceIn(0, 300),
        "GI" to fwTurnFactor.coerceIn(0, 200),
        "WD" to fwWatchdogMs.coerceIn(200, 3000),
        "SE" to if (fwSensors) 1 else 0,
    )

    fun actionForKey(keyCode: Int): KeyAction? =
        keyBindings.entries.firstOrNull { it.value == keyCode }?.key ?: EXTRA_KEYS[keyCode]
}
