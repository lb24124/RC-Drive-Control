package com.rcdrive.control.sim

import com.rcdrive.control.protocol.Checksum
import com.rcdrive.control.protocol.DifferentialMixer
import kotlin.math.abs
import kotlin.math.max

/**
 * Modelo del vehiculo para el MODO SIMULACION. Reproduce la logica de seguridad de
 * firmware_avanzado.ino (tramas, comandos de una letra, bloqueos por obstaculo,
 * enclavamientos, watchdog, emergencia) sin hardware. No modela la electrica real,
 * los retardos escalonados ni la sacudida.
 *
 * Todos los datos que produce son SIMULADOS.
 */
class SimulatedVehicle(private val emit: (String) -> Unit) {
    // Parametros (mismos nombres que el firmware)
    var velMax = 150; var velPrueba = 150; var distMin = 5; var giro = 100
    var watchdogMs = 500; var telemEvery = 3; var sensores = true; var legacyFirmware = false

    // Entorno simulado (lo ajusta el usuario): distancia a obstaculos en cm, null = sin eco
    var envFront: Double? = 60.0
    var envRear: Double? = null

    // Estado
    var leftPct = 0; private set
    var rightPct = 0; private set
    var testMotor = -1; private set
    var testPct = 0; private set
    var braking = false; private set
    var estop = false; private set
    var requireNeutral = true; private set
    var latchFront = false; private set
    var latchRear = false; private set
    var blockFront = false; private set
    var blockRear = false; private set
    private var direction = 0 // +1 avance, -1 retroceso
    private var session = false
    private var lastFrameMs = 0L
    private var legacyState = 'S'
    private var frameCount = 0
    private var seq = 0
    private val events = ArrayDeque<String>()
    private var nearF = 0; private var farF = 0; private var noEchoF = 0
    private var nearR = 0; private var farR = 0; private var noEchoR = 0
    private var lastSensorMs = 0L
    private var measureFront = true

    // Receptor
    private enum class Rx { FREE, FRAME, RESYNC }
    private var rx = Rx.FREE
    private val buf = StringBuilder()

    fun reset() {
        stopAll(); estop = false; requireNeutral = true; latchFront = false; latchRear = false
        session = false; events.clear(); queue("BOOT")
    }

    fun motorPct(): List<Int> =
        if (testMotor >= 0) List(4) { if (it == testMotor) testPct else 0 }
        else DifferentialMixer.perMotor(DifferentialMixer.Sides(leftPct, rightPct))

    private fun stopAll() { leftPct = 0; rightPct = 0; testMotor = -1; testPct = 0; braking = false; direction = 0 }
    private fun brakeAll() { stopAll(); braking = true }
    private fun queue(e: String) { if (events.size < 4) events.addLast(e) }
    private fun safetyStop(e: String) { brakeAll(); queue(e) }
    private fun line(body: String) = emit("$$body*${Checksum.hex(body)}")

    fun receive(data: String, nowMs: Long) { data.forEach { receiveByte(it, nowMs) } }

    private fun receiveByte(ch: Char, nowMs: Long) {
        if (!legacyFirmware && ch == '<') { rx = Rx.FRAME; buf.clear(); return }
        if (rx == Rx.FRAME) {
            if (ch == '>') {
                rx = Rx.FREE
                val s = buf.toString()
                val star = s.lastIndexOf('*')
                if (star < 1 || star != s.length - 3) return
                val cs = s.substring(star + 1).toIntOrNull(16) ?: return
                val body = s.substring(0, star)
                if (Checksum.xor(body) == cs) frame(body, nowMs)
            } else if (buf.length < 39) buf.append(ch) else rx = Rx.RESYNC
            return
        }
        val c = ch.uppercaseChar()
        if (c == 'S' || c == 'X') { lastFrameMs = nowMs; legacy(c); return }
        if (rx == Rx.RESYNC) { if (c == '>' || c == '\n') rx = Rx.FREE; return }
        when (c) {
            '\r', '\n', ' ' -> {}
            'F', 'B', 'L', 'R' -> { lastFrameMs = nowMs; legacy(c) }
            in '1'..'8' -> {
                lastFrameMs = nowMs
                if (!estop) test(if (c <= '4') c - '1' else c - '5', if (c <= '4') 1 else -1, 100)
            }
            'D' -> {}
            else -> if (!legacyFirmware) rx = Rx.RESYNC
        }
    }

    private fun allowed(dir: Int, isLegacy: Boolean): Boolean {
        if (legacyFirmware) return !(dir > 0 && blockFront) && !(dir < 0 && blockRear)
        if (dir > 0) {
            if (blockFront) { latchFront = true; queue("BLD"); return false }
            if (latchFront) { queue("SOL"); return false }
        } else if (dir < 0) {
            if (blockRear) { latchRear = true; queue("BLT"); return false }
            if (latchRear) { queue("SOL"); return false }
        }
        return true
    }

    private fun legacy(c: Char) {
        if (c == 'S' || c == 'X') {
            if (c == 'S') stopAll() else brakeAll()
            legacyState = c; latchFront = false; latchRear = false; requireNeutral = false
            return
        }
        if (estop) return
        if (c != 'F') latchFront = false
        if (c != 'B') latchRear = false
        val dir = when (c) { 'F' -> 1; 'B' -> -1; else -> 0 }
        if (!allowed(dir, true)) { stopAll(); legacyState = 'S'; return }
        legacyState = c; braking = false; testMotor = -1; direction = dir
        val v = 100
        when (c) {
            'F' -> { leftPct = v; rightPct = v }
            'B' -> { leftPct = -v; rightPct = -v }
            'L' -> { leftPct = -v; rightPct = v }
            'R' -> { leftPct = v; rightPct = -v }
        }
    }

    private fun test(motor: Int, dir: Int, pct: Int) {
        if (motor !in 0..3 || estop) return
        if (dir == 0 || pct <= 0) { if (testMotor >= 0) stopAll(); return }
        stopAll(); testMotor = motor; testPct = dir.coerceIn(-1, 1) * pct * velPrueba / 255
    }

    private fun frame(body: String, nowMs: Long) {
        val f = body.split(',')
        if (f[0].length != 1) return
        lastFrameMs = nowMs; session = true
        when (f[0][0]) {
            'M' -> {
                if (f.size >= 3) move(f[1].toIntOrNull() ?: 0, f[2].toIntOrNull() ?: 0, f.getOrNull(3)?.toIntOrNull() ?: 0)
                f.getOrNull(4)?.toIntOrNull()?.let { seq = it }
                slot()
            }
            'T' -> {
                if (f.size >= 4) {
                    if (requireNeutral || estop) test(0, 0, 0)
                    else test(f[1].toInt(), f[2].toInt(), f[3].toInt())
                }
                slot()
            }
            'E' -> { estop = true; safetyStop("EST"); requireNeutral = true; slot() }
            'A' -> { if (estop) { estop = false; queue("ARM") }; stopAll(); requireNeutral = true; slot() }
            'H' -> slot()
            'Q' -> line("F,RCDC-SIM,2.0.0,1")
            'P' -> if (f.size >= 3) param(f[1], f[2].toIntOrNull() ?: 0)
        }
    }

    private fun param(k: String, v: Int) {
        val real = when (k) {
            "VM" -> v.coerceIn(0, 255).also { velMax = it }
            "VP" -> v.coerceIn(0, 255).also { velPrueba = it }
            "DS" -> v.coerceIn(2, 60).also { distMin = it }
            "GI" -> v.coerceIn(0, 200).also { giro = it }
            "WD" -> v.coerceIn(200, 3000).also { watchdogMs = it }
            "TL" -> v.coerceIn(0, 20).also { telemEvery = it }
            "SE" -> (if (v != 0) 1 else 0).also { sensores = it == 1; if (!sensores) { blockFront = false; blockRear = false } }
            "RA" -> v.coerceIn(1, 255)
            "ES", "KI" -> if (v != 0) 1 else 0
            "KM" -> v.coerceIn(0, 300)
            "DA", "DM" -> v.coerceIn(0, 255)
            else -> { line("C,ERR,0"); return }
        }
        line("C,$k,$real")
    }

    private fun move(thr: Int, steer: Int, flags: Int) {
        if (estop) { brakeAll(); return }
        val neutral = thr == 0 && steer == 0 && flags and 1 == 0
        if (thr <= 0) latchFront = false
        if (thr >= 0) latchRear = false
        if (neutral) { requireNeutral = false; stopAll(); return }
        if (flags and 1 != 0) { brakeAll(); return }
        if (requireNeutral) { stopAll(); return }
        val dir = thr.coerceIn(-1, 1)
        if (!allowed(dir, false)) { stopAll(); return }
        val s = DifferentialMixer.mix(thr, steer, giro)
        braking = false; testMotor = -1; direction = dir
        leftPct = s.left * velMax / 255; rightPct = s.right * velMax / 255
    }

    private fun slot() {
        if (telemEvery <= 0 || legacyFirmware) return
        if (++frameCount >= telemEvery) {
            frameCount = 0
            events.removeFirstOrNull()?.let { line("V,$it") }
            telemetry()
        }
    }

    private fun flags(): Int {
        var f = 0
        if (blockFront) f = f or 1; if (blockRear) f = f or 2
        if (latchFront) f = f or 4; if (latchRear) f = f or 8
        if (estop) f = f or 16; if (requireNeutral) f = f or 32
        if (testMotor >= 0) f = f or 64; if (braking) f = f or 128
        if (noEchoF >= 33) f = f or 256; if (noEchoR >= 33) f = f or 512
        if (!sensores) f = f or 1024; if (session) f = f or 2048
        return f
    }

    private fun telemetry() {
        val df = if (!sensores) -2 else envFront?.toInt() ?: -1
        val dr = if (!sensores) -2 else envRear?.toInt() ?: -1
        val m = motorPct()
        line("T,${if (df > 68) -1 else df},${if (dr > 68) -1 else dr},${"%X".format(flags())},${m[0]},${m[1]},${m[2]},${m[3]},$seq")
    }

    /** Avanza la simulacion (llamar cada ~10 ms). */
    fun step(nowMs: Long, dtMs: Long) {
        // Cinematica simple: la distancia al obstaculo cambia con la marcha (0.6 m/s a 100 %)
        val speed = (leftPct + rightPct) / 2.0 * 0.06 * dtMs / 100.0 // cm por paso
        if (testMotor < 0 && abs(leftPct + rightPct) > 0) {
            envFront = envFront?.let { max(0.5, it - speed) }
            envRear = envRear?.let { max(0.5, it + speed) }
        }
        // Watchdog
        if (!legacyFirmware && session && nowMs - lastFrameMs > watchdogMs) {
            session = false; requireNeutral = true
            if (leftPct != 0 || rightPct != 0 || testMotor >= 0) safetyStop("WDG") else queue("WDG")
        }
        // Sensores alternados cada 30 ms con 2 confirmaciones
        if (sensores && nowMs - lastSensorMs >= 30) {
            lastSensorMs = nowMs
            if (measureFront) evalSensor(true) else evalSensor(false)
            measureFront = !measureFront
            if (testMotor < 0) {
                if (direction > 0 && blockFront && (leftPct != 0 || rightPct != 0)) {
                    if (!legacyFirmware) latchFront = true
                    if (legacyFirmware) stopAll() else safetyStop("OBD")
                } else if (direction < 0 && blockRear && (leftPct != 0 || rightPct != 0)) {
                    if (!legacyFirmware) latchRear = true
                    if (legacyFirmware) stopAll() else safetyStop("OBT")
                }
            }
        }
    }

    private fun evalSensor(front: Boolean) {
        val d = (if (front) envFront else envRear)?.toInt()?.takeIf { it in 1..68 }
        var near = if (front) nearF else nearR
        var far = if (front) farF else farR
        var noEcho = if (front) noEchoF else noEchoR
        var block = if (front) blockFront else blockRear
        if (d == null) {
            noEcho = (noEcho + 1).coerceAtMost(255); near = 0
            if (block && noEcho >= 8 && !legacyFirmware) { block = false; far = 0 }
            if (legacyFirmware) block = false
        } else {
            noEcho = 0
            if (d < distMin) { far = 0; near = (near + 1).coerceAtMost(2); if (near >= 2) block = true }
            else { near = 0; if (d >= distMin + (if (legacyFirmware) 0 else 2)) { far = (far + 1).coerceAtMost(2); if (far >= 2 || legacyFirmware) block = false } }
        }
        if (front) { nearF = near; farF = far; noEchoF = noEcho; blockFront = block }
        else { nearR = near; farR = far; noEchoR = noEcho; blockRear = block }
    }
}
