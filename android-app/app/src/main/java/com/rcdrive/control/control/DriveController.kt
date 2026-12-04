package com.rcdrive.control.control

import com.rcdrive.control.link.CommLog
import com.rcdrive.control.link.LinkState
import com.rcdrive.control.link.LogDir
import com.rcdrive.control.link.VehicleLink
import com.rcdrive.control.protocol.AdvancedEncoder
import com.rcdrive.control.protocol.LegacyCommands
import com.rcdrive.control.protocol.ProtocolMode
import com.rcdrive.control.settings.AppSettings
import com.rcdrive.control.settings.KeyAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

data class MotorTest(val motor: Int, val direction: Int)

data class DriveState(
    val source: InputSource = InputSource.NONE,
    val touch: TouchInput = TouchInput(),
    val keys: List<KeyAction> = emptyList(),
    val powerPct: Int = 60,
    val testPowerPct: Int = 60,
    /** Orden solicitada efectiva (despues de seguridad). */
    val command: DriveCommand = DriveCommand.NEUTRAL,
    /** Ultimo comando de una letra enviado (protocolo compatible). */
    val legacyChar: Char = 'S',
    val emergency: Boolean = false,
    val requireNeutral: Boolean = true,
    val motorTest: MotorTest? = null,
    val lastSent: String = "",
)

/**
 * Logica de conduccion y seguridad del lado de la app.
 *
 * Reglas:
 *  - Soltar los controles de marcha -> parada.
 *  - Parada de emergencia enclavada: solo se rearma con los controles en neutro.
 *  - Tras conectar, reconectar, cambiar de modalidad o perder el foco: se exige soltar
 *    todos los controles antes de aceptar una nueva orden (sin reanudacion automatica).
 *  - Paradas y emergencias se envian por el canal prioritario.
 *  - Protocolo avanzado: trama M cada 100 ms (heartbeat del watchdog), maximo 20 por s.
 *  - Protocolo compatible: un comando solo cuando cambia; S/X se repiten 3 veces.
 *  - Cruceta (tactil y teclado): F/B/L/R mientras se mantiene; soltar -> S; FRENAR -> X con
 *    prioridad; dos direcciones a la vez o soltar el freno -> se exige soltar todo.
 */
class DriveController(
    private val log: CommLog,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(DriveState())
    val state: StateFlow<DriveState> = _state

    var link: VehicleLink? = null
    var protocol: ProtocolMode = ProtocolMode.COMPATIBLE
        set(v) { if (field != v) { field = v; stopAndRequireNeutral("Cambio de protocolo") } }
    var settings: AppSettings = AppSettings()

    private var seq = 0
    private var lastMoveSentMs = 0L
    private var lastMoveFrame = ""
    private var stopRepeats = 0
    private var lastRepeatMs = 0L
    private var repeatPayload = ""
    private var testFrameMs = 0L

    private val connected get() = link?.state?.value is LinkState.Connected

    // ------------------------------------------------------------------ entradas

    fun setSource(source: InputSource) {
        if (_state.value.source == source) return
        stopAndRequireNeutral("Cambio de modalidad")
        _state.update { it.copy(source = source) }
    }

    fun updateTouch(t: TouchInput) {
        val cur = _state.value.touch
        // No se puede cambiar de marcha con el acelerador pisado
        val gear = if (t.gear != cur.gear && cur.accel > 0f) cur.gear else t.gear
        _state.update { it.copy(touch = t.copy(gear = gear)) }
        recompute(); tick(force = true)
    }

    /** Boton de la cruceta tactil o boton FRENAR (misma logica que el teclado). */
    fun onPad(action: KeyAction, down: Boolean) { onKey(action, down, repeat = false) }

    /** @return true si la tecla fue consumida. */
    fun onKey(action: KeyAction, down: Boolean, repeat: Boolean): Boolean {
        if (repeat) return true   // las repeticiones automaticas no generan nuevas ordenes
        when (action) {
            KeyAction.EMERGENCY -> { if (down) emergencyStop(); return true }
            KeyAction.POWER_UP -> { if (down) changePower(+settings.keyboardPowerStep); return true }
            KeyAction.POWER_DOWN -> { if (down) changePower(-settings.keyboardPowerStep); return true }
            else -> {}
        }
        _state.update {
            val k = it.keys.filter { x -> x != action }
            // Al soltar el freno se exige soltar todo y volver a pulsar (sin reanudacion)
            val rn = it.requireNeutral || (action == KeyAction.BRAKE && !down && action in it.keys)
            it.copy(keys = if (down) k + action else k, requireNeutral = rn)
        }
        recompute(); tick(force = true)
        return true
    }

    fun releaseAllKeys() {
        if (_state.value.keys.isEmpty()) return
        _state.update { it.copy(keys = emptyList()) }
        recompute(); tick(force = true)
    }

    fun setPower(pct: Int) { _state.update { it.copy(powerPct = pct.coerceIn(10, 100)) }; recompute() }
    fun changePower(delta: Int) = setPower(_state.value.powerPct + delta)
    fun setTestPower(pct: Int) { _state.update { it.copy(testPowerPct = pct.coerceIn(10, 100)) } }

    // ------------------------------------------------------------------ seguridad

    fun emergencyStop() {
        _state.update { it.copy(emergency = true, motorTest = null, requireNeutral = true, command = DriveCommand.NEUTRAL, legacyChar = 'X') }
        val payload = if (protocol == ProtocolMode.ADVANCED) "X" + AdvancedEncoder.emergency() else "X"
        sendPriorityRepeated(payload)
        log.add(LogDir.INFO, "PARADA DE EMERGENCIA")
    }

    /** @return mensaje de error o null si se rearmo. */
    fun rearm(): String? {
        if (!rawInputsNeutral()) return "Suelte todos los controles antes de rearmar"
        _state.update { it.copy(emergency = false, requireNeutral = true) }
        if (protocol == ProtocolMode.ADVANCED) send(AdvancedEncoder.rearm(), priority = true)
        log.add(LogDir.INFO, "Emergencia rearmada")
        recompute()
        return null
    }

    fun onFocusLost() = stopAndRequireNeutral("Pérdida de foco de la aplicación")

    fun onLinkConnected() {
        stopRepeats = 0
        _state.update { it.copy(requireNeutral = true, motorTest = null, legacyChar = 'S', command = DriveCommand.NEUTRAL) }
        lastMoveFrame = ""
        if (protocol == ProtocolMode.COMPATIBLE) sendPriorityRepeated("S")
    }

    fun onLinkLost() {
        _state.update { it.copy(touch = it.touch.copy(accel = 0f, brake = false), keys = emptyList(), motorTest = null, requireNeutral = true, command = DriveCommand.NEUTRAL) }
    }

    /** Detiene el vehiculo, suelta todas las entradas y exige neutro. */
    fun stopAndRequireNeutral(reason: String) {
        val had = _state.value
        _state.update {
            it.copy(
                touch = it.touch.copy(accel = 0f, brake = false, steer = 0f),
                keys = emptyList(), motorTest = null, requireNeutral = true,
                command = DriveCommand.NEUTRAL,
            )
        }
        if (connected) {
            if (protocol == ProtocolMode.ADVANCED) {
                send(AdvancedEncoder.move(0, 0, false, nextSeq()), priority = true)
            } else if (had.legacyChar != 'S' || had.motorTest != null) {
                sendPriorityRepeated("S")
                _state.update { it.copy(legacyChar = 'S') }
            }
        }
        if (!had.command.isNeutral || had.motorTest != null) log.add(LogDir.INFO, "Vehículo detenido: $reason")
    }

    // ------------------------------------------------------------------ prueba de motores

    fun startMotorTest(motor: Int, direction: Int) {
        val s = _state.value
        if (s.emergency) return
        _state.update { it.copy(motorTest = MotorTest(motor, direction), requireNeutral = false) }
        if (protocol == ProtocolMode.COMPATIBLE) {
            stopRepeats = 0
            send(LegacyCommands.motorTest(motor, direction).toString(), priority = true)
            _state.update { it.copy(legacyChar = LegacyCommands.motorTest(motor, direction)) }
        } else tick(force = true)
    }

    fun stopMotorTest() {
        if (_state.value.motorTest == null) return
        _state.update { it.copy(motorTest = null) }
        if (protocol == ProtocolMode.COMPATIBLE) { sendPriorityRepeated("S"); _state.update { it.copy(legacyChar = 'S') } }
        else send(AdvancedEncoder.motorTest(0, 0, 0), priority = true)
    }

    fun sendRaw(text: String) = send(text, priority = true)

    // ------------------------------------------------------------------ calculo

    private fun rawInputsNeutral(): Boolean {
        val s = _state.value
        return s.touch.isNeutral && InputMapper.keysNeutral(s.keys.toSet()) && s.motorTest == null
    }

    private fun rawCommand(s: DriveState): DriveCommand = when (s.source) {
        InputSource.TOUCH, InputSource.KEYBOARD -> InputMapper.dpadAdvanced(s.keys.toSet(), s.powerPct)
        else -> DriveCommand.NEUTRAL
    }

    private fun rawLegacy(s: DriveState): Char = when (s.source) {
        InputSource.TOUCH, InputSource.KEYBOARD -> InputMapper.dpadLegacy(s.keys.toSet())
        else -> 'S'
    }

    private fun recompute() {
        _state.update { s ->
            var requireNeutral = s.requireNeutral
            if (requireNeutral && rawInputsNeutral()) requireNeutral = false
            // Dos direcciones a la vez: parada y hay que soltar todo (sin movimiento involuntario)
            if (InputMapper.dpadConflict(s.keys.toSet())) requireNeutral = true
            val cmd = when {
                s.emergency -> DriveCommand.NEUTRAL
                brakeHeld(s) -> DriveCommand(brake = true)   // el freno tiene prioridad absoluta
                requireNeutral -> DriveCommand.NEUTRAL
                else -> rawCommand(s)
            }
            s.copy(command = cmd, requireNeutral = requireNeutral)
        }
    }

    private fun brakeHeld(s: DriveState) =
        (s.source == InputSource.TOUCH || s.source == InputSource.KEYBOARD) && KeyAction.BRAKE in s.keys

    private fun nextSeq(): Int { seq = (seq + 1) and 0xFF; return seq }

    /**
     * Llamar periodicamente (cada ~20 ms) y tras cada cambio de entrada.
     * @param force intenta enviar ya si la orden cambio (respetando 50 ms minimos).
     */
    fun tick(force: Boolean = false) {
        val now = clock()
        recompute()
        // Repeticion de paradas/emergencias (cada 60 ms, 3 veces en total)
        if (stopRepeats > 0 && now - lastRepeatMs >= 60) {
            stopRepeats--; lastRepeatMs = now
            send(repeatPayload, priority = true)
        }
        if (!connected) return
        val s = _state.value
        if (protocol == ProtocolMode.ADVANCED) {
            val test = s.motorTest
            if (test != null && !s.emergency) {
                if (now - testFrameMs >= 100) {
                    testFrameMs = now
                    send(AdvancedEncoder.motorTest(test.motor, test.direction, s.testPowerPct), priority = false)
                }
                return
            }
            val c = s.command
            val body = "${c.throttle},${c.steer},${c.brake}"
            val changed = body != lastMoveFrame
            val since = now - lastMoveSentMs
            if ((changed && force && since >= 50) || (changed && since >= 50) || since >= 100) {
                lastMoveFrame = body; lastMoveSentMs = now
                val frame = AdvancedEncoder.move(c.throttle, c.steer, c.brake, nextSeq())
                link?.sendMovement(frame); log.addMovement(frame)
                _state.update { it.copy(lastSent = frame) }
            }
        } else {
            if (s.motorTest != null) return
            val ch = when { s.emergency -> 'X'; brakeHeld(s) -> 'X'; s.requireNeutral -> 'S'; else -> rawLegacy(s) }
            if (ch != s.legacyChar) {
                _state.update { it.copy(legacyChar = ch) }
                if (ch == 'S' || ch == 'X') sendPriorityRepeated(ch.toString())
                else send(ch.toString(), priority = false)
            }
        }
    }

    private fun sendPriorityRepeated(payload: String) {
        send(payload, priority = true)
        repeatPayload = payload; stopRepeats = 2; lastRepeatMs = clock()
    }

    private fun send(payload: String, priority: Boolean) {
        val l = link ?: return
        if (l.state.value !is LinkState.Connected) return
        if (priority) l.sendPriority(payload) else l.sendMovement(payload)
        log.add(LogDir.TX, payload)
        _state.update { it.copy(lastSent = payload) }
    }
}
