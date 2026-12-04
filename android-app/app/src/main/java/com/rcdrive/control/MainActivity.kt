package com.rcdrive.control

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.hardware.input.InputManager
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.rcdrive.control.ui.screens.DiagnosticsScreen
import com.rcdrive.control.ui.screens.HomeScreen
import com.rcdrive.control.ui.screens.KeyboardDriveScreen
import com.rcdrive.control.ui.screens.SettingsScreen
import com.rcdrive.control.ui.screens.TouchDriveScreen
import com.rcdrive.control.ui.theme.LocalRc
import com.rcdrive.control.ui.theme.RcTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private lateinit var inputManager: InputManager

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val ok = r.values.all { it }
        vm.permissionsOk.value = vm.bt.hasConnectPermission()
        if (ok) vm.bt.refreshPaired() else vm.message.value = "Sin permisos de Bluetooth no es posible conectar con el HC-05"
    }
    private val enableBtLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.bt.refreshPaired()
    }

    private val inputListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = updateKeyboard()
        override fun onInputDeviceChanged(deviceId: Int) = updateKeyboard()
        override fun onInputDeviceRemoved(deviceId: Int) {
            // Si el teclado se desconecta con una tecla pulsada, nunca llega la liberacion: detener.
            vm.onInputDeviceRemoved(); updateKeyboard()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        inputManager = getSystemService(INPUT_SERVICE) as InputManager
        vm.permissionsOk.value = vm.bt.hasConnectPermission()
        if (vm.permissionsOk.value) vm.bt.refreshPaired()
        updateKeyboard()

        setContent {
            val s by vm.settings.collectAsState()
            val screen by vm.screen.collectAsState()
            val msg by vm.message.collectAsState()
            // Atras (o Esc mapeado como Atras) vuelve al inicio; el vehiculo se detiene al cambiar de pantalla
            BackHandler(enabled = screen != Screen.HOME) { vm.navigate(Screen.HOME) }
            LaunchedEffect(screen) { setImmersiveBars(screen == Screen.TOUCH || screen == Screen.KEYBOARD) }
            LaunchedEffect(msg) { if (msg != null) { delay(4500); vm.message.value = null } }
            RcTheme(s.theme) {
                Box(Modifier.fillMaxSize().background(LocalRc.current.background)) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        when (screen) {
                            Screen.HOME -> HomeScreen(vm, ::requestBtPermissions, ::requestEnableBt)
                            Screen.TOUCH -> TouchDriveScreen(vm)
                            Screen.KEYBOARD -> KeyboardDriveScreen(vm)
                            Screen.DIAGNOSTICS -> DiagnosticsScreen(vm)
                            Screen.SETTINGS -> SettingsScreen(vm)
                        }
                    }
                    msg?.let { Snackbar(Modifier.align(Alignment.BottomCenter).padding(16.dp)) { Text(it) } }
                }
            }
        }
    }

    private fun requestBtPermissions() = permissionLauncher.launch(vm.bt.requiredPermissions())

    @Suppress("MissingPermission")
    private fun requestEnableBt() {
        if (!vm.bt.hasConnectPermission()) { requestBtPermissions(); return }
        runCatching { enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
    }

    private fun setImmersiveBars(on: Boolean) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        if (on) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } else c.show(WindowInsetsCompat.Type.systemBars())
    }

    private fun updateKeyboard() {
        vm.keyboardConnected.value = InputDevice.getDeviceIds().any { id ->
            val d = InputDevice.getDevice(id) ?: return@any false
            !d.isVirtual && d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
        }
    }

    /** Todas las teclas pasan por aqui: se traducen a acciones (nunca se envian crudas al Arduino). */
    @SuppressLint("RestrictedApi") // falso positivo de lint: Activity.dispatchKeyEvent es API publica
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val down = when (event.action) {
            KeyEvent.ACTION_DOWN -> true
            KeyEvent.ACTION_UP -> false
            else -> return super.dispatchKeyEvent(event)
        }
        if (vm.onKeyEvent(event.keyCode, down, event.repeatCount > 0)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        inputManager.registerInputDeviceListener(inputListener, null)
        vm.permissionsOk.value = vm.bt.hasConnectPermission()
        if (vm.permissionsOk.value) vm.bt.refreshPaired()
        updateKeyboard()
    }

    override fun onPause() {
        // Seguridad: al perder el primer plano el vehiculo se detiene.
        vm.onFocusLost()
        inputManager.unregisterInputDeviceListener(inputListener)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) vm.onFocusLost()
    }
}
