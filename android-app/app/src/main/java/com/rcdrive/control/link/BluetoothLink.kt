package com.rcdrive.control.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference

/**
 * Conexion Bluetooth Classic SPP/RFCOMM con el HC-05 (APIs oficiales de Android).
 * La conexion, lectura y escritura se ejecutan en Dispatchers.IO.
 */
@SuppressLint("MissingPermission") // los permisos se verifican antes de crear el enlace
class BluetoothLink(
    private val adapter: BluetoothAdapter,
    private val log: CommLog,
) : VehicleLink {

    companion object {
        /** UUID estandar del perfil de puerto serie (SPP). */
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<LinkState>(LinkState.Disconnected)
    override val state: StateFlow<LinkState> = _state
    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    override val incomingLines: SharedFlow<String> = _incoming
    override val isSimulated = false

    @Volatile private var socket: BluetoothSocket? = null
    private var out: OutputStream? = null
    private val priorityQueue = ConcurrentLinkedQueue<String>()
    private val latestMovement = AtomicReference<String?>(null)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var ioJobs = mutableListOf<Job>()
    @Volatile private var generation = 0

    /** Conecta (bloqueante, llamar desde corrutina). Devuelve true si se conecto. */
    suspend fun connect(device: BluetoothDevice): Boolean = withContext(Dispatchers.IO) {
        disconnectInternal(updateState = false)
        val name = runCatching { device.name }.getOrNull() ?: device.address
        _state.value = LinkState.Connecting(name)
        log.add(LogDir.INFO, "Conectando con $name (${device.address})…")
        runCatching { adapter.cancelDiscovery() }
        val s = tryConnect { device.createRfcommSocketToServiceRecord(SPP_UUID) }
            ?: tryConnect { device.createInsecureRfcommSocketToServiceRecord(SPP_UUID) }
        if (s == null) {
            _state.value = LinkState.Error("No se pudo conectar con $name. Verifique que esté encendido, emparejado y fuera de otra conexión.")
            log.add(LogDir.ERROR, "Fallo de conexión con $name")
            return@withContext false
        }
        socket = s
        out = s.outputStream
        priorityQueue.clear(); latestMovement.set(null)
        _state.value = LinkState.Connected(name, device.address)
        log.add(LogDir.INFO, "Conectado con $name")
        val gen = generation
        ioJobs += scope.launch { readLoop(s.inputStream, gen) }
        ioJobs += scope.launch { writeLoop(gen) }
        true
    }

    private fun tryConnect(factory: () -> BluetoothSocket): BluetoothSocket? = try {
        val s = factory()
        try { s.connect(); s } catch (e: IOException) { runCatching { s.close() }; null }
    } catch (e: IOException) { null } catch (e: SecurityException) { null }

    private suspend fun readLoop(input: InputStream, gen: Int) {
        val buf = ByteArray(256)
        val line = StringBuilder()
        try {
            while (scope.isActive) {
                val n = input.read(buf)
                if (n < 0) throw IOException("fin de flujo")
                for (i in 0 until n) {
                    val c = (buf[i].toInt() and 0xFF).toChar()
                    if (c == '\n' || c == '\r') {
                        if (line.isNotEmpty()) { _incoming.emit(line.toString()); line.clear() }
                    } else if (line.length < 200) line.append(c)
                }
            }
        } catch (e: IOException) {
            onConnectionLost("Conexión Bluetooth perdida", gen)
        }
    }

    private suspend fun writeLoop(gen: Int) {
        try {
            while (scope.isActive) {
                wake.receive()
                while (true) {
                    val p = priorityQueue.poll()
                    val msg = p ?: latestMovement.getAndSet(null) ?: break
                    out?.write(msg.toByteArray(Charsets.US_ASCII)) ?: break
                    out?.flush()
                }
            }
        } catch (e: IOException) {
            onConnectionLost("Error de escritura Bluetooth", gen)
        }
    }

    @Synchronized
    private fun onConnectionLost(reason: String, gen: Int) {
        if (gen == generation && _state.value is LinkState.Connected) {
            log.add(LogDir.ERROR, reason)
            disconnectInternal(updateState = false)
            _state.value = LinkState.Error(reason)
        }
    }

    override fun sendMovement(data: String) {
        if (_state.value !is LinkState.Connected) return
        latestMovement.set(data)
        wake.trySend(Unit)
    }

    override fun sendPriority(data: String) {
        if (_state.value !is LinkState.Connected) return
        latestMovement.set(null)  // una orden prioritaria descarta el movimiento pendiente
        priorityQueue.add(data)
        wake.trySend(Unit)
    }

    /** Envia una parada y cierra el socket. */
    override fun disconnect() {
        if (_state.value is LinkState.Connected) {
            runCatching { out?.write("S".toByteArray()); out?.flush() }
            log.add(LogDir.INFO, "Desconectado por el usuario")
        }
        disconnectInternal(updateState = true)
    }

    @Synchronized
    private fun disconnectInternal(updateState: Boolean) {
        generation++
        ioJobs.forEach { it.cancel() }; ioJobs.clear()
        runCatching { socket?.close() }
        socket = null; out = null
        if (updateState) _state.value = LinkState.Disconnected
    }
}
