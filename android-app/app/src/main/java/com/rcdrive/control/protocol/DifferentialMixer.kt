package com.rcdrive.control.protocol

/**
 * Mezcla diferencial identica a la del firmware avanzado (mezclar()).
 * Se usa en la app para mostrar la potencia SOLICITADA por lado y en el simulador.
 *
 * @param throttle -100..100 (+ avance)
 * @param steer    -100..100 (+ derecha)
 * @param turnFactor 0..200 % de reduccion de la rueda interior (100 = se detiene con giro maximo)
 * @return potencia por lado (izquierdo, derecho) en -100..100
 */
object DifferentialMixer {
    data class Sides(val left: Int, val right: Int)

    fun mix(throttle: Int, steer: Int, turnFactor: Int = 100): Sides {
        val t = throttle.coerceIn(-100, 100)
        val s = steer.coerceIn(-100, 100)
        if (t == 0) return Sides(s, -s) // giro sobre el eje
        val outer = kotlin.math.abs(t).toLong()
        val inner = outer * (100L - kotlin.math.abs(s).toLong() * turnFactor.coerceIn(0, 200) / 100L) / 100L
        var l = if (s >= 0) outer else inner
        var r = if (s >= 0) inner else outer
        if (t < 0) { l = -l; r = -r }
        return Sides(l.toInt(), r.toInt())
    }

    /** Potencia por motor A,B (derecha) C,D (izquierda) en % con signo respecto del vehiculo. */
    fun perMotor(sides: Sides): List<Int> = listOf(sides.right, sides.right, sides.left, sides.left)
}
