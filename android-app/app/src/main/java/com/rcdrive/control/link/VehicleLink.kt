package com.rcdrive.control.link

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface LinkState {
    data object Disconnected : LinkState
    data class Connecting(val name: String) : LinkState
    data class Connected(val name: String, val address: String) : LinkState
    data class Error(val message: String) : LinkState
}

/**
 * Canal hacia el vehiculo (Bluetooth real o simulacion).
 *
 * - [sendMovement]: ultima orden de movimiento; si hay una pendiente se reemplaza
 *   (nunca se acumulan ordenes atrasadas).
 * - [sendPriority]: paradas, emergencia y configuracion; se envian antes que cualquier
 *   orden de movimiento pendiente.
 */
interface VehicleLink {
    val state: StateFlow<LinkState>
    val incomingLines: SharedFlow<String>
    val isSimulated: Boolean
    fun sendMovement(data: String)
    fun sendPriority(data: String)
    fun disconnect()
}

val LinkState.isConnected get() = this is LinkState.Connected
