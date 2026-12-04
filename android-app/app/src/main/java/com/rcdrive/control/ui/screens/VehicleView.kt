package com.rcdrive.control.ui.screens

import androidx.compose.ui.graphics.Color
import com.rcdrive.control.SimSnapshot
import com.rcdrive.control.control.DriveState
import com.rcdrive.control.link.LinkState
import com.rcdrive.control.protocol.DifferentialMixer
import com.rcdrive.control.protocol.ProtocolMode
import com.rcdrive.control.protocol.Telemetry
import com.rcdrive.control.settings.AppSettings
import com.rcdrive.control.ui.components.DataSource
import com.rcdrive.control.ui.components.ObstacleLevel
import com.rcdrive.control.ui.components.ObstacleView
import com.rcdrive.control.ui.theme.Safety

const val TELEMETRY_FRESH_MS = 1500L

data class Warning(val text: String, val color: Color)

data class VehicleView(
    val motors: List<Int>?,
    val source: DataSource,
    val braking: Boolean,
    val front: ObstacleView,
    val rear: ObstacleView,
    val warnings: List<Warning>,
    val directionText: String,
)

/** Reune el estado a mostrar diferenciando datos REALES, SOLICITADOS y SIMULADOS. */
fun buildVehicleView(
    s: AppSettings,
    link: LinkState,
    tel: Telemetry?,
    sim: SimSnapshot?,
    d: DriveState,
    lastEvent: Pair<String, Long>?,
    nowMs: Long,
): VehicleView {
    val connected = link is LinkState.Connected
    val fresh = tel != null && nowMs - tel.receivedAtMs < TELEMETRY_FRESH_MS
    val warnings = mutableListOf<Warning>()

    if (!connected) warnings += Warning(if (link is LinkState.Error) link.message else "Sin conexión con el vehículo", Safety.Danger)
    if (d.emergency) warnings += Warning("PARADA DE EMERGENCIA ACTIVA — rearmar para continuar", Safety.Danger)
    else if (d.requireNeutral && connected) warnings += Warning("Suelte todos los controles para habilitar la marcha", Safety.Warn)
    if (s.protocol == ProtocolMode.COMPATIBLE && sim == null)
        warnings += Warning("Firmware original: SIN parada automática por pérdida de conexión", Safety.Warn)

    fun obstacle(front: Boolean): ObstacleView {
        if (sim != null) {
            val dist = if (front) sim.envFront else sim.envRear
            val blk = if (front) sim.blockFront else sim.blockRear
            return when {
                blk -> ObstacleView(ObstacleLevel.DANGER, "BLOQUEO ${dist ?: "--"} cm (sim)")
                dist == null || dist > 68 -> ObstacleView(ObstacleLevel.NO_ECHO, "Sin eco (sim)")
                dist < s.fwSafetyDistance * 3 -> ObstacleView(ObstacleLevel.CAUTION, "$dist cm (sim)")
                else -> ObstacleView(ObstacleLevel.CLEAR, "$dist cm (sim)")
            }
        }
        if (!fresh) return ObstacleView(ObstacleLevel.UNKNOWN,
            if (s.protocol == ProtocolMode.COMPATIBLE || !s.bidirectional) "Sin telemetría" else "Telemetría sin datos")
        val t = tel!!
        if (t.sensorsDisabled) return ObstacleView(ObstacleLevel.OFF, "Sensores desactivados")
        val dist = if (front) t.distFront else t.distRear
        val blk = if (front) t.blockFront else t.blockRear
        return when {
            blk -> ObstacleView(ObstacleLevel.DANGER, "BLOQUEO ${dist?.let { "$it cm" } ?: ""}")
            dist == null -> ObstacleView(ObstacleLevel.NO_ECHO, "Sin eco (>~65 cm o falla)")
            dist < s.fwSafetyDistance * 3 -> ObstacleView(ObstacleLevel.CAUTION, "$dist cm")
            else -> ObstacleView(ObstacleLevel.CLEAR, "$dist cm")
        }
    }

    val front = obstacle(true)
    val rear = obstacle(false)
    if (front.level == ObstacleLevel.DANGER) warnings += Warning("Obstáculo delantero: avance bloqueado", Safety.Danger)
    if (rear.level == ObstacleLevel.DANGER) warnings += Warning("Obstáculo trasero: retroceso bloqueado", Safety.Danger)
    val latchF = if (sim != null) sim.latchFront else fresh && tel!!.latchFront
    val latchR = if (sim != null) sim.latchRear else fresh && tel!!.latchRear
    if (latchF || latchR) warnings += Warning("Suelte el control y vuelva a ordenar la marcha", Safety.Warn)
    if (fresh && (tel!!.noEchoFront || tel.noEchoRear))
        warnings += Warning("Sin eco persistente: la ausencia de eco NO garantiza vía libre", Safety.Info)
    if (fresh && tel!!.emergency && !d.emergency) warnings += Warning("El Arduino informa emergencia activa", Safety.Danger)
    if (lastEvent != null && nowMs - lastEvent.second < 4000) warnings += Warning(lastEvent.first, Safety.Warn)

    val (motors, source) = when {
        sim != null -> sim.motorPct to DataSource.SIMULATED
        fresh -> tel!!.motorPct to DataSource.REAL
        else -> requestedMotors(s, d) to DataSource.REQUESTED
    }
    val braking = when {
        sim != null -> sim.braking
        fresh -> tel!!.braking
        else -> d.command.brake || (s.protocol == ProtocolMode.COMPATIBLE && d.legacyChar == 'X')
    }
    return VehicleView(motors, source, braking, front, rear, warnings, directionText(s, d))
}

private fun requestedMotors(s: AppSettings, d: DriveState): List<Int> {
    d.motorTest?.let { t ->
        val pct = if (s.protocol == ProtocolMode.ADVANCED) d.testPowerPct else 100
        return List(4) { if (it == t.motor) t.direction * pct else 0 }
    }
    if (s.protocol == ProtocolMode.COMPATIBLE) {
        return when (d.legacyChar) {
            'F' -> listOf(100, 100, 100, 100)
            'B' -> listOf(-100, -100, -100, -100)
            'L' -> listOf(100, 100, -100, -100)
            'R' -> listOf(-100, -100, 100, 100)
            else -> listOf(0, 0, 0, 0)
        }
    }
    val c = d.command
    if (c.brake) return listOf(0, 0, 0, 0)
    return DifferentialMixer.perMotor(DifferentialMixer.mix(c.throttle, c.steer, s.fwTurnFactor))
}

private fun directionText(s: AppSettings, d: DriveState): String {
    if (d.emergency) return "EMERGENCIA"
    if (s.protocol == ProtocolMode.COMPATIBLE) return when (d.legacyChar) {
        'F' -> "ADELANTE (F)"; 'B' -> "ATRÁS (B)"; 'L' -> "GIRO IZQ. (L)"; 'R' -> "GIRO DER. (R)"
        'X' -> "FRENO ACTIVO (X)"; in '1'..'8' -> "PRUEBA MOTOR (${d.legacyChar})"; else -> "DETENIDO (S)"
    }
    val c = d.command
    return when {
        d.motorTest != null -> "PRUEBA MOTOR ${"ABCD"[d.motorTest.motor]}"
        c.brake -> "FRENO ACTIVO"
        c.throttle > 0 && c.steer != 0 -> "ADELANTE + ${if (c.steer > 0) "DER." else "IZQ."}"
        c.throttle < 0 && c.steer != 0 -> "ATRÁS + ${if (c.steer > 0) "DER." else "IZQ."}"
        c.throttle > 0 -> "ADELANTE"
        c.throttle < 0 -> "ATRÁS"
        c.steer != 0 -> "GIRO EN EJE ${if (c.steer > 0) "DER." else "IZQ."}"
        else -> "DETENIDO"
    }
}
