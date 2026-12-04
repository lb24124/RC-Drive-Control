package com.rcdrive.control.protocol

/**
 * Protocolos de comunicacion con el Arduino.
 *
 * COMPATIBLE: comandos de una letra del firmware original (F B L R S X D 1..8).
 * AVANZADO:   tramas "<TIPO,campos*CS>" del firmware_avanzado.ino (ver docs/protocolo.md).
 */
enum class ProtocolMode { COMPATIBLE, ADVANCED }

object Checksum {
    /** XOR de todos los caracteres del cuerpo (entre '<'/'$' y '*'). */
    fun xor(body: String): Int = body.fold(0) { acc, c -> acc xor (c.code and 0xFF) }
    fun hex(body: String): String = "%02X".format(xor(body))
}

/** Codificador del protocolo avanzado (App -> Arduino). */
object AdvancedEncoder {
    fun frame(body: String): String = "<$body*${Checksum.hex(body)}>"

    /** Movimiento: acel y dir en -100..100 (dir > 0 = derecha). */
    fun move(throttle: Int, steer: Int, brake: Boolean, seq: Int): String =
        frame("M,${throttle.coerceIn(-100, 100)},${steer.coerceIn(-100, 100)},${if (brake) 1 else 0},${seq and 0xFF}")

    /** Prueba individual: motor 0..3 (A..D), sentido -1/0/1, potencia 0..100 %. */
    fun motorTest(motor: Int, direction: Int, powerPct: Int): String =
        frame("T,${motor.coerceIn(0, 3)},${direction.coerceIn(-1, 1)},${powerPct.coerceIn(0, 100)}")

    fun emergency(): String = frame("E")
    fun rearm(): String = frame("A")
    fun heartbeat(): String = frame("H")
    fun query(): String = frame("Q")
    fun param(key: String, value: Int): String {
        require(key.length == 2) { "Clave de parametro de 2 letras" }
        return frame("P,$key,$value")
    }
}

/** Comandos del firmware original (y aceptados tambien por el avanzado). */
object LegacyCommands {
    const val FORWARD = 'F'
    const val BACKWARD = 'B'
    const val LEFT = 'L'
    const val RIGHT = 'R'
    const val STOP = 'S'
    const val BRAKE = 'X'
    const val DEBUG_DISTANCES = 'D'

    /** Prueba de motor: motor 0..3 (A..D), sentido +1 adelante / -1 atras. */
    fun motorTest(motor: Int, direction: Int): Char {
        require(motor in 0..3)
        return if (direction > 0) '1' + motor else '5' + motor
    }
}

/** Telemetria recibida del firmware avanzado ($T). */
data class Telemetry(
    /** cm, null = sin eco; -2 en la trama = sensores desactivados. */
    val distFront: Int?,
    val distRear: Int?,
    val sensorsDisabled: Boolean,
    val flags: Int,
    /** Potencia aplicada por motor A,B,C,D en % con signo (+ = empuja hacia adelante). */
    val motorPct: List<Int>,
    val seq: Int,
    val receivedAtMs: Long,
) {
    val blockFront get() = flags and (1 shl 0) != 0
    val blockRear get() = flags and (1 shl 1) != 0
    val latchFront get() = flags and (1 shl 2) != 0
    val latchRear get() = flags and (1 shl 3) != 0
    val emergency get() = flags and (1 shl 4) != 0
    val requiresNeutral get() = flags and (1 shl 5) != 0
    val motorTest get() = flags and (1 shl 6) != 0
    val braking get() = flags and (1 shl 7) != 0
    val noEchoFront get() = flags and (1 shl 8) != 0
    val noEchoRear get() = flags and (1 shl 9) != 0
    val appSession get() = flags and (1 shl 11) != 0
}

sealed interface IncomingMessage {
    data class TelemetryMsg(val telemetry: Telemetry) : IncomingMessage
    data class Event(val code: String) : IncomingMessage {
        val description: String get() = EVENT_TEXT[code] ?: "Evento $code"
    }
    data class ParamConfirm(val key: String, val value: Int) : IncomingMessage
    data class FirmwareInfo(val name: String, val version: String, val timerPwm: Boolean) : IncomingMessage
    data class Text(val text: String) : IncomingMessage
    data class Corrupt(val raw: String) : IncomingMessage
}

val EVENT_TEXT = mapOf(
    "BOOT" to "Arduino reiniciado (motores detenidos)",
    "OBD" to "Obstáculo delantero: frenado automático",
    "OBT" to "Obstáculo trasero: frenado automático",
    "BLD" to "Avance bloqueado por obstáculo delantero",
    "BLT" to "Retroceso bloqueado por obstáculo trasero",
    "SOL" to "Suelte el control antes de volver a ordenar la marcha",
    "WDG" to "Watchdog: comunicación perdida, vehículo detenido",
    "EST" to "Parada de emergencia activada",
    "ARM" to "Emergencia rearmada",
)

/** Decodifica las lineas que envia el Arduino. */
object IncomingParser {
    fun parse(line: String, nowMs: Long): IncomingMessage {
        val l = line.trim()
        if (!l.startsWith("$")) return IncomingMessage.Text(l)
        val star = l.lastIndexOf('*')
        if (star < 2 || star + 3 > l.length) return IncomingMessage.Corrupt(l)
        val body = l.substring(1, star)
        val cs = l.substring(star + 1, star + 3).toIntOrNull(16) ?: return IncomingMessage.Corrupt(l)
        if (Checksum.xor(body) != cs) return IncomingMessage.Corrupt(l)
        val f = body.split(',')
        return try {
            when (f[0]) {
                "T" -> {
                    val df = f[1].toInt(); val dr = f[2].toInt()
                    IncomingMessage.TelemetryMsg(
                        Telemetry(
                            distFront = df.takeIf { it >= 0 },
                            distRear = dr.takeIf { it >= 0 },
                            sensorsDisabled = df == -2,
                            flags = f[3].toInt(16),
                            motorPct = listOf(f[4].toInt(), f[5].toInt(), f[6].toInt(), f[7].toInt()),
                            seq = f[8].toInt(),
                            receivedAtMs = nowMs,
                        )
                    )
                }
                "V" -> IncomingMessage.Event(f[1])
                "C" -> IncomingMessage.ParamConfirm(f[1], f[2].toInt())
                "F" -> IncomingMessage.FirmwareInfo(f[1], f[2], f.getOrNull(3) == "1")
                else -> IncomingMessage.Text(l)
            }
        } catch (e: RuntimeException) {
            IncomingMessage.Corrupt(l)
        }
    }
}
