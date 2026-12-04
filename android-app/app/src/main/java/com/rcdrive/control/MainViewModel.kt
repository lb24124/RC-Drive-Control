package com.rcdrive.control

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rcdrive.control.control.DriveController
import com.rcdrive.control.control.InputSource
import com.rcdrive.control.feedback.Feedback
import com.rcdrive.control.link.BluetoothDevices
import com.rcdrive.control.link.BluetoothLink
import com.rcdrive.control.link.CommLog
import com.rcdrive.control.link.LinkState
import com.rcdrive.control.link.LogDir
import com.rcdrive.control.link.VehicleLink
import com.rcdrive.control.protocol.AdvancedEncoder
import com.rcdrive.control.protocol.IncomingMessage
import com.rcdrive.control.protocol.IncomingParser
import com.rcdrive.control.protocol.ProtocolMode
import com.rcdrive.control.protocol.Telemetry
import com.rcdrive.control.settings.AppSettings
import com.rcdrive.control.settings.KeyAction
import com.rcdrive.control.settings.SettingsRepository
import com.rcdrive.control.sim.SimulatedLink
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class Screen { HOME, TOUCH, KEYBOARD, DIAGNOSTICS, SETTINGS }

/** Estado del vehiculo simulado para la vista (datos SIMULADOS). */
data class SimSnapshot(
    val motorPct: List<Int>, val envFront: Int?, val envRear: Int?,
    val blockFront: Boolean, val blockRear: Boolean, val latchFront: Boolean, val latchRear: Boolean,
    val braking: Boolean, val estop: Boolean, val requireNeutral: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    val log = CommLog()
    val controller = DriveController(log)
    val bt = BluetoothDevices(app)
    val feedback = Feedback(app)
    private val repo = SettingsRepository(app)

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings
    private var settingsLoaded = false

    val screen = MutableStateFlow(Screen.HOME)
    val simulation = MutableStateFlow(false)
    val selectedAddress = MutableStateFlow<String?>(null)
    val keyCapture = MutableStateFlow<KeyAction?>(null)
    val message = MutableStateFlow<String?>(null)
    val permissionsOk = MutableStateFlow(false)
    val now = MutableStateFlow(System.currentTimeMillis())
    /** Hay un teclado fisico (Bluetooth o USB OTG) conectado. Lo actualiza MainActivity. */
    val keyboardConnected = MutableStateFlow(false)

    val telemetry = MutableStateFlow<Telemetry?>(null)
    val firmwareInfo = MutableStateFlow<IncomingMessage.FirmwareInfo?>(null)
    val confirmations = MutableStateFlow<Map<String, Int>>(emptyMap())
    val lastEvent = MutableStateFlow<Pair<String, Long>?>(null)

    private val btLink: BluetoothLink? = bt.adapter?.let { BluetoothLink(it, log) }
    val simLink = SimulatedLink(log)
    private val activeLink = MutableStateFlow<VehicleLink?>(btLink)

    val linkState: StateFlow<LinkState> = activeLink
        .flatMapLatest { it?.state ?: flowOf(LinkState.Disconnected) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LinkState.Disconnected)

    val simSnapshot: StateFlow<SimSnapshot?> = simLink.version.map {
        if (!simulation.value) null else {
            var s: SimSnapshot? = null
            simLink.withVehicle { v ->
                s = SimSnapshot(v.motorPct(), v.envFront?.toInt(), v.envRear?.toInt(), v.blockFront, v.blockRear,
                    v.latchFront, v.latchRear, v.braking, v.estop, v.requireNeutral)
            }
            s
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var lastSentParams: Map<String, Int> = emptyMap()
    private var reconnectJob: Job? = null
    private var userDisconnected = false
    private var lastObstacleBeep = 0L

    init {
        controller.link = btLink
        viewModelScope.launch {
            repo.settings.collect { s ->
                _settings.value = s
                if (!settingsLoaded) { settingsLoaded = true; selectedAddress.value = s.lastDeviceAddress }
                applySettings(s)
            }
        }
        viewModelScope.launch {
            var prev: LinkState = LinkState.Disconnected
            linkState.collect { st ->
                onLinkStateChanged(prev, st); prev = st
            }
        }
        viewModelScope.launch {
            activeLink.flatMapLatest { it?.incomingLines ?: emptyFlow() }.collect { handleLine(it) }
        }
        // Ciclo de envio: 50 Hz de evaluacion, tramas limitadas por el controlador
        viewModelScope.launch { while (true) { controller.tick(); delay(20) } }
        viewModelScope.launch { while (true) { now.value = System.currentTimeMillis(); delay(250) } }
    }

    // ------------------------------------------------------------------ configuracion

    private fun applySettings(s: AppSettings) {
        controller.settings = s
        controller.protocol = s.protocol
        feedback.soundEnabled = s.sounds
        feedback.vibrationEnabled = s.vibration
        simLink.withVehicle { it.legacyFirmware = s.protocol == ProtocolMode.COMPATIBLE }
        if (linkState.value is LinkState.Connected && s.protocol == ProtocolMode.ADVANCED) {
            val changed = s.firmwareParams().filter { (k, v) -> lastSentParams[k] != v }
            if (changed.isNotEmpty()) sendParams(changed)
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val n = transform(_settings.value)
        _settings.value = n
        applySettings(n)
        viewModelScope.launch { repo.save(n) }
    }

    fun resetSettings() = updateSettings {
        AppSettings(lastDeviceAddress = it.lastDeviceAddress, lastDeviceName = it.lastDeviceName)
    }

    private fun sendParams(params: List<Pair<String, Int>>) {
        viewModelScope.launch {
            for ((k, v) in params) {
                controller.sendRaw(AdvancedEncoder.param(k, v))
                lastSentParams = lastSentParams + (k to v)
                confirmations.value = confirmations.value - k
                delay(120)
            }
        }
    }

    private fun sendFullConfig() {
        lastSentParams = emptyMap(); confirmations.value = emptyMap(); firmwareInfo.value = null
        viewModelScope.launch {
            delay(300)
            sendParams(_settings.value.firmwareParams())
            delay(120L * 12)
            controller.sendRaw(AdvancedEncoder.query())
        }
    }

    // ------------------------------------------------------------------ navegacion / entradas

    fun navigate(to: Screen) {
        controller.setSource(
            when (to) {
                Screen.TOUCH -> InputSource.TOUCH
                Screen.KEYBOARD -> InputSource.KEYBOARD
                Screen.DIAGNOSTICS -> InputSource.DIAGNOSTIC
                else -> InputSource.NONE
            }
        )
        if (to == Screen.TOUCH || to == Screen.KEYBOARD) {
            updateSettings { it.copy(driveMode = if (to == Screen.TOUCH) com.rcdrive.control.settings.DriveMode.TOUCH else com.rcdrive.control.settings.DriveMode.KEYBOARD) }
        }
        screen.value = to
    }

    fun onFocusLost() = controller.onFocusLost()

    fun onInputDeviceRemoved() {
        if (controller.state.value.keys.isNotEmpty()) {
            controller.releaseAllKeys()
            message.value = "Teclado desconectado: vehículo detenido"
        }
    }

    /** @return true si la tecla fue consumida por la app. */
    fun onKeyEvent(keyCode: Int, down: Boolean, repeat: Boolean): Boolean {
        keyCapture.value?.let { action ->
            if (down && !repeat) {
                assignKey(action, keyCode)
                keyCapture.value = null
            }
            return true
        }
        val action = _settings.value.actionForKey(keyCode) ?: return false
        return when (screen.value) {
            Screen.KEYBOARD -> controller.onKey(action, down, repeat)
            Screen.TOUCH, Screen.DIAGNOSTICS ->
                if (action == KeyAction.EMERGENCY) { if (down && !repeat) emergencyStop(); true } else false
            else -> false
        }
    }

    private fun assignKey(action: KeyAction, keyCode: Int) = updateSettings { s ->
        val m = s.keyBindings.toMutableMap()
        val previous = m[action]
        // Si la tecla ya estaba asignada a otra accion, se intercambian
        m.entries.firstOrNull { it.value == keyCode && it.key != action }?.let { e -> if (previous != null) m[e.key] = previous }
        m[action] = keyCode
        s.copy(keyBindings = m)
    }

    fun emergencyStop() {
        controller.emergencyStop()
        feedback.signal(Feedback.Kind.EMERGENCY)
    }

    fun rearm() { controller.rearm()?.let { message.value = it } }

    // ------------------------------------------------------------------ conexion

    fun connectSelected() {
        val addr = selectedAddress.value ?: run { message.value = "Seleccione un dispositivo"; return }
        connect(addr)
    }

    private fun connect(address: String) {
        val link = btLink ?: run { message.value = "Este dispositivo no tiene Bluetooth"; return }
        if (!bt.hasConnectPermission()) { message.value = "Faltan permisos de Bluetooth"; return }
        if (!bt.isEnabled) { message.value = "Active el Bluetooth del teléfono"; return }
        if (simulation.value) setSimulation(false)
        val dev = bt.device(address) ?: run { message.value = "Dirección inválida"; return }
        userDisconnected = false
        reconnectJob?.cancel()
        viewModelScope.launch {
            if (link.connect(dev)) {
                val name = (link.state.value as? LinkState.Connected)?.name
                updateSettings { it.copy(lastDeviceAddress = address, lastDeviceName = name) }
            }
        }
    }

    fun disconnect() {
        userDisconnected = true
        reconnectJob?.cancel()
        controller.stopAndRequireNeutral("Desconexión")
        activeLink.value?.disconnect()
    }

    fun pairSelected() {
        val addr = selectedAddress.value ?: return
        if (!bt.pair(addr)) message.value = "No se pudo iniciar el emparejamiento"
        else message.value = "Ingrese el PIN del HC-05 (normalmente 1234 o 0000)"
    }

    fun setSimulation(on: Boolean) {
        if (simulation.value == on) return
        controller.stopAndRequireNeutral("Cambio de modo simulación")
        activeLink.value?.disconnect()
        simulation.value = on
        val link: VehicleLink? = if (on) simLink else btLink
        activeLink.value = link
        controller.link = link
        if (on) simLink.connect()
    }

    private fun onLinkStateChanged(prev: LinkState, st: LinkState) {
        if (st is LinkState.Connected && prev !is LinkState.Connected) {
            telemetry.value = null
            controller.onLinkConnected()
            feedback.signal(Feedback.Kind.CONNECTED)
            if (_settings.value.protocol == ProtocolMode.ADVANCED) sendFullConfig()
        } else if (prev is LinkState.Connected && st !is LinkState.Connected) {
            controller.onLinkLost()
            telemetry.value = null
            if (!userDisconnected) {
                feedback.signal(Feedback.Kind.DISCONNECTED)
                message.value = "Conexión perdida. " + if (_settings.value.protocol == ProtocolMode.COMPATIBLE)
                    "ATENCIÓN: el firmware original NO se detiene solo al perder la conexión." else
                    "El watchdog del firmware avanzado detiene el vehículo."
                maybeAutoReconnect()
            }
        }
    }

    private fun maybeAutoReconnect() {
        val s = _settings.value
        val addr = s.lastDeviceAddress ?: return
        if (!s.autoReconnect || simulation.value || btLink == null) return
        reconnectJob?.cancel()
        reconnectJob = viewModelScope.launch {
            repeat(5) { attempt ->
                delay(3000)
                if (userDisconnected || linkState.value is LinkState.Connected) return@launch
                log.add(LogDir.INFO, "Reconexión automática, intento ${attempt + 1}/5")
                bt.device(addr)?.let { if (btLink.connect(it)) return@launch }
            }
        }
    }

    // ------------------------------------------------------------------ recepcion

    private fun handleLine(line: String) {
        val t = System.currentTimeMillis()
        when (val m = IncomingParser.parse(line, t)) {
            is IncomingMessage.TelemetryMsg -> {
                val old = telemetry.value
                telemetry.value = m.telemetry
                val nowBlocked = m.telemetry.blockFront || m.telemetry.blockRear
                val wasBlocked = old != null && (old.blockFront || old.blockRear)
                if (nowBlocked && !wasBlocked && t - lastObstacleBeep > 1500) {
                    lastObstacleBeep = t; feedback.signal(Feedback.Kind.OBSTACLE)
                }
                log.add(LogDir.RX, line)
            }
            is IncomingMessage.Event -> {
                lastEvent.value = m.description to t
                log.add(LogDir.RX, "$line  (${m.description})")
                when (m.code) {
                    "OBD", "OBT", "BLD", "BLT" -> if (t - lastObstacleBeep > 800) { lastObstacleBeep = t; feedback.signal(Feedback.Kind.OBSTACLE) }
                    "WDG", "SOL", "BOOT" -> feedback.signal(Feedback.Kind.WARNING)
                    "EST" -> feedback.signal(Feedback.Kind.EMERGENCY)
                }
            }
            is IncomingMessage.ParamConfirm -> {
                confirmations.value = confirmations.value + (m.key to m.value)
                log.add(LogDir.RX, line)
            }
            is IncomingMessage.FirmwareInfo -> { firmwareInfo.value = m; log.add(LogDir.RX, line) }
            is IncomingMessage.Corrupt -> log.corrupt(line)
            is IncomingMessage.Text -> log.add(LogDir.RX, line)
        }
    }

    // ------------------------------------------------------------------ simulacion

    fun simSetObstacle(front: Boolean, cm: Int?) = simLink.withVehicle {
        if (front) it.envFront = cm?.toDouble() else it.envRear = cm?.toDouble()
    }
    fun simDisconnect() = simLink.simulateDisconnect()
    fun simReconnect() = simLink.reconnect()

    override fun onCleared() {
        controller.stopAndRequireNeutral("Cierre de la aplicación")
        activeLink.value?.disconnect()
        simLink.disconnect()
        bt.release()
        feedback.release()
    }
}
