package com.rcdrive.control.control

import com.rcdrive.control.settings.KeyAction
import kotlin.math.abs
import kotlin.math.sign

enum class Gear(val label: String) { DRIVE("D"), REVERSE("R"), PIVOT("EJE") }
enum class InputSource { NONE, TOUCH, KEYBOARD, DIAGNOSTIC }

/** Estado de los controles tactiles. accel 0..1, steer -1..1 (ya procesado). */
data class TouchInput(
    val accel: Float = 0f,
    val brake: Boolean = false,
    val steer: Float = 0f,
    val gear: Gear = Gear.DRIVE,
) {
    val isNeutral get() = accel <= 0f && !brake
}

/** Orden efectiva: acel y dir en -100..100. */
data class DriveCommand(val throttle: Int = 0, val steer: Int = 0, val brake: Boolean = false) {
    val isNeutral get() = throttle == 0 && steer == 0 && !brake
    companion object { val NEUTRAL = DriveCommand() }
}

object SteeringProcessor {
    /**
     * Convierte el angulo del volante en direccion -1..1 aplicando zona muerta y sensibilidad.
     * @param angleDeg angulo actual, @param maxAngleDeg tope del volante
     * @param deadZonePct 0..30 %, @param sensitivityPct 50..200 %
     */
    fun process(angleDeg: Float, maxAngleDeg: Float, deadZonePct: Int, sensitivityPct: Int): Float {
        val x = (angleDeg / maxAngleDeg).coerceIn(-1f, 1f)
        val dz = deadZonePct.coerceIn(0, 30) / 100f
        if (abs(x) <= dz) return 0f
        val scaled = (abs(x) - dz) / (1f - dz)
        return (sign(x) * scaled * sensitivityPct.coerceIn(50, 200) / 100f).coerceIn(-1f, 1f)
    }
}

/** Traduccion de los controles a ordenes (protocolo avanzado y compatible). */
object InputMapper {
    fun touchAdvanced(t: TouchInput, powerPct: Int): DriveCommand {
        if (t.brake) return DriveCommand(brake = true)
        if (t.accel <= 0f) return DriveCommand.NEUTRAL
        val p = (t.accel * powerPct).toInt().coerceIn(1, 100)
        val s = (t.steer * 100).toInt().coerceIn(-100, 100)
        return when (t.gear) {
            Gear.DRIVE -> DriveCommand(p, s)
            Gear.REVERSE -> DriveCommand(-p, s)
            Gear.PIVOT -> DriveCommand(0, (t.steer * p).toInt().coerceIn(-100, 100))
        }
    }

    /** Firmware original: sin curvas. D -> F, R -> B, EJE -> L/R. Requiere el pedal. */
    fun touchLegacy(t: TouchInput): Char {
        if (t.brake) return 'X'
        if (t.accel <= 0f) return 'S'
        return when (t.gear) {
            Gear.DRIVE -> 'F'
            Gear.REVERSE -> 'B'
            Gear.PIVOT -> when { t.steer <= -0.3f -> 'L'; t.steer >= 0.3f -> 'R'; else -> 'S' }
        }
    }

    private fun Set<KeyAction>.fwd() = KeyAction.FORWARD in this || KeyAction.FORWARD_ALT in this
    private fun Set<KeyAction>.back() = KeyAction.BACKWARD in this || KeyAction.BACKWARD_ALT in this
    private fun Set<KeyAction>.left() = KeyAction.LEFT in this || KeyAction.LEFT_ALT in this
    private fun Set<KeyAction>.right() = KeyAction.RIGHT in this || KeyAction.RIGHT_ALT in this

    /** Direcciones distintas pulsadas en la cruceta / teclado: subconjunto de F, B, L, R. */
    fun dpadDirections(keys: Set<KeyAction>): Set<Char> = buildSet {
        if (keys.fwd()) add('F'); if (keys.back()) add('B'); if (keys.left()) add('L'); if (keys.right()) add('R')
    }

    /** Dos o mas direcciones distintas a la vez: conflicto (se detiene y exige soltar todo). */
    fun dpadConflict(keys: Set<KeyAction>) = dpadDirections(keys).size >= 2

    /**
     * Cruceta (tactil y teclado) -> comando de una letra del firmware.
     * Freno X con prioridad absoluta; una sola direccion -> F/B/L/R; ninguna o varias -> S.
     */
    fun dpadLegacy(keys: Set<KeyAction>): Char {
        if (KeyAction.BRAKE in keys) return 'X'
        val d = dpadDirections(keys)
        return if (d.size == 1) d.first() else 'S'
    }

    /** Cruceta con protocolo avanzado: mismos movimientos, sin curvas. L/R = giro sobre el eje. */
    fun dpadAdvanced(keys: Set<KeyAction>, powerPct: Int): DriveCommand {
        if (KeyAction.BRAKE in keys) return DriveCommand(brake = true)
        val d = dpadDirections(keys)
        if (d.size != 1) return DriveCommand.NEUTRAL
        val p = powerPct.coerceIn(1, 100)
        return when (d.first()) {
            'F' -> DriveCommand(p, 0)
            'B' -> DriveCommand(-p, 0)
            'L' -> DriveCommand(0, -p)
            else -> DriveCommand(0, p)
        }
    }

    fun keysNeutral(keys: Set<KeyAction>) = !keys.fwd() && !keys.back() && !keys.left() && !keys.right() && KeyAction.BRAKE !in keys

    /** Teclado + firmware avanzado: combinaciones simultaneas; opuestas se anulan. */
    fun keyboardAdvanced(keys: Set<KeyAction>, powerPct: Int, turnPct: Int): DriveCommand {
        if (KeyAction.BRAKE in keys) return DriveCommand(brake = true)
        val t = (if (keys.fwd()) 1 else 0) - (if (keys.back()) 1 else 0)
        val s = (if (keys.right()) 1 else 0) - (if (keys.left()) 1 else 0)
        if (t == 0 && s == 0) return DriveCommand.NEUTRAL
        return if (t != 0) DriveCommand(t * powerPct, s * turnPct.coerceIn(0, 100))
        else DriveCommand(0, s * powerPct)   // giro sobre el eje
    }

    /**
     * Teclado + firmware original: un solo comando a la vez. Gana la ultima tecla de
     * movimiento pulsada cuya opuesta no este tambien pulsada.
     * @param orderedKeys teclas en orden de pulsacion
     */
    fun keyboardLegacy(orderedKeys: List<KeyAction>): Char {
        val set = orderedKeys.toSet()
        if (KeyAction.BRAKE in set) return 'X'
        for (k in orderedKeys.asReversed()) {
            when (k) {
                KeyAction.FORWARD, KeyAction.FORWARD_ALT -> if (!set.back()) return 'F'
                KeyAction.BACKWARD, KeyAction.BACKWARD_ALT -> if (!set.fwd()) return 'B'
                KeyAction.LEFT, KeyAction.LEFT_ALT -> if (!set.right()) return 'L'
                KeyAction.RIGHT, KeyAction.RIGHT_ALT -> if (!set.left()) return 'R'
                else -> {}
            }
        }
        return 'S'
    }
}
