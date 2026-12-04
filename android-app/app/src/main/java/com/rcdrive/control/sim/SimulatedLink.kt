package com.rcdrive.control.sim

import com.rcdrive.control.link.CommLog
import com.rcdrive.control.link.LinkState
import com.rcdrive.control.link.LogDir
import com.rcdrive.control.link.VehicleLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Enlace simulado: NUNCA envia nada al vehiculo real. */
class SimulatedLink(private val log: CommLog) : VehicleLink {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<LinkState>(LinkState.Disconnected)
    override val state: StateFlow<LinkState> = _state
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incomingLines: SharedFlow<String> = _incoming
    override val isSimulated = true

    val vehicle = SimulatedVehicle { line -> _incoming.tryEmit(line) }
    private val _version = MutableStateFlow(0L)
    /** Cambia en cada paso de simulacion (para refrescar la vista). */
    val version: StateFlow<Long> = _version
    private var job: Job? = null
    private val lock = Any()

    fun connect() {
        vehicle.reset()
        _state.value = LinkState.Connected("Vehículo simulado", "SIM")
        log.add(LogDir.INFO, "Simulación iniciada (no se envía nada al vehículo real)")
        if (job == null) job = scope.launch {
            var last = System.currentTimeMillis()
            while (isActive) {
                delay(10)
                val now = System.currentTimeMillis()
                synchronized(lock) { vehicle.step(now, now - last) }
                last = now
                _version.value = now
            }
        }
    }

    /** Corta el enlace sin avisar al vehiculo (como una perdida de señal real). */
    fun simulateDisconnect() {
        if (_state.value is LinkState.Connected) {
            _state.value = LinkState.Error("Desconexión simulada")
            log.add(LogDir.ERROR, "Desconexión simulada: el vehículo deja de recibir órdenes")
        }
    }

    fun reconnect() {
        _state.value = LinkState.Connected("Vehículo simulado", "SIM")
        log.add(LogDir.INFO, "Simulación reconectada")
    }

    fun withVehicle(block: (SimulatedVehicle) -> Unit) = synchronized(lock) { block(vehicle) }

    private fun deliver(data: String) {
        if (_state.value !is LinkState.Connected) return
        synchronized(lock) { vehicle.receive(data, System.currentTimeMillis()) }
    }

    override fun sendMovement(data: String) = deliver(data)
    override fun sendPriority(data: String) = deliver(data)
    override fun disconnect() {
        job?.cancel(); job = null
        _state.value = LinkState.Disconnected
        log.add(LogDir.INFO, "Simulación detenida")
    }
}
