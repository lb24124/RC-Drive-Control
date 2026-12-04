package com.rcdrive.control.link

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class BtDevice(val name: String, val address: String, val paired: Boolean) {
    /** El HC-05 suele anunciarse como "HC-05" o "HC-06"/"BT04"/"JDY". */
    val looksLikeHc05 get() = name.contains("HC-0", true) || name.contains("BT04", true) || name.contains("JDY", true)
}

/** Lista de dispositivos emparejados y busqueda (descubrimiento) Bluetooth Classic. */
@SuppressLint("MissingPermission")
class BluetoothDevices(private val context: Context) {
    val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val _devices = MutableStateFlow<List<BtDevice>>(emptyList())
    val devices: StateFlow<List<BtDevice>> = _devices
    private val _discovering = MutableStateFlow(false)
    val discovering: StateFlow<Boolean> = _discovering
    private var receiverRegistered = false

    val isSupported get() = adapter != null
    val isEnabled get() = runCatching { adapter?.isEnabled == true }.getOrDefault(false)

    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasConnectPermission(): Boolean = Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun hasScanPermission(): Boolean = if (Build.VERSION.SDK_INT >= 31)
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
    else ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun refreshPaired() {
        if (!hasConnectPermission()) return
        val paired = runCatching { adapter?.bondedDevices?.toList() }.getOrNull().orEmpty()
            .map { BtDevice(it.name ?: it.address, it.address, true) }
        val found = _devices.value.filter { !it.paired && paired.none { p -> p.address == it.address } }
        _devices.value = (paired + found).sortedWith(compareByDescending<BtDevice> { it.looksLikeHc05 }.thenBy { it.name })
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val d: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33)
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    d ?: return
                    // Solo Bluetooth Classic (el HC-05 no es BLE)
                    if (runCatching { d.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_CLASSIC) == BluetoothDevice.DEVICE_TYPE_LE) return
                    val name = runCatching { d.name }.getOrNull() ?: d.address
                    if (_devices.value.none { it.address == d.address }) {
                        _devices.value = _devices.value + BtDevice(name, d.address, d.bondState == BluetoothDevice.BOND_BONDED)
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> _discovering.value = false
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> refreshPaired()
            }
        }
    }

    fun startDiscovery(): Boolean {
        val a = adapter ?: return false
        if (!hasScanPermission()) return false
        if (!receiverRegistered) {
            val f = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            }
            ContextCompat.registerReceiver(context, receiver, f, ContextCompat.RECEIVER_EXPORTED)
            receiverRegistered = true
        }
        runCatching { if (a.isDiscovering) a.cancelDiscovery() }
        val ok = runCatching { a.startDiscovery() }.getOrDefault(false)
        _discovering.value = ok
        return ok
    }

    fun cancelDiscovery() {
        runCatching { if (hasScanPermission()) adapter?.cancelDiscovery() }
        _discovering.value = false
    }

    fun device(address: String): BluetoothDevice? = runCatching { adapter?.getRemoteDevice(address) }.getOrNull()

    /** Inicia el emparejamiento (Android muestra el dialogo del PIN; HC-05: 1234 o 0000). */
    fun pair(address: String): Boolean = runCatching { device(address)?.createBond() == true }.getOrDefault(false)

    fun release() {
        cancelDiscovery()
        if (receiverRegistered) runCatching { context.unregisterReceiver(receiver) }
        receiverRegistered = false
    }
}
