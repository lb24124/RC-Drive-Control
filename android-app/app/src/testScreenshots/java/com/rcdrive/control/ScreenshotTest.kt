package com.rcdrive.control

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.rcdrive.control.control.TouchInput
import com.rcdrive.control.protocol.ProtocolMode
import com.rcdrive.control.settings.KeyAction
import com.rcdrive.control.ui.screens.DiagnosticsScreen
import com.rcdrive.control.ui.screens.HomeScreen
import com.rcdrive.control.ui.screens.KeyboardDriveScreen
import com.rcdrive.control.ui.screens.SettingsScreen
import com.rcdrive.control.ui.screens.TouchDriveScreen
import com.rcdrive.control.ui.theme.RcTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Genera capturas de las pantallas (telefono horizontal 915x412 dp) en
 * app/build/screenshots/ para revision visual. Usa el modo simulacion.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w915dp-h412dp-land-xhdpi")
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private fun shot(name: String) {
        rule.mainClock.advanceTimeBy(500)
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun vm(advanced: Boolean = true): MainViewModel {
        val vm = MainViewModel(ApplicationProvider.getApplicationContext())
        vm.updateSettings { it.copy(protocol = if (advanced) ProtocolMode.ADVANCED else ProtocolMode.COMPATIBLE, bidirectional = true) }
        return vm
    }

    @Test fun home() {
        val vm = vm()
        rule.mainClock.autoAdvance = false
        rule.setContent { RcTheme(vm.settings.value.theme) { HomeScreen(vm, {}, {}) } }
        shot("01_inicio")
    }

    @Test fun touch() {
        val vm = vm()
        vm.setSimulation(true)
        vm.navigate(Screen.TOUCH)
        vm.controller.updateTouch(TouchInput())
        vm.controller.updateTouch(TouchInput(accel = 0.7f, steer = 0.4f))
        rule.mainClock.autoAdvance = false
        rule.setContent { RcTheme(vm.settings.value.theme) { TouchDriveScreen(vm) } }
        shot("02_conduccion_tactil")
    }

    @Test fun touchCompat() {
        val vm = vm(advanced = false)
        vm.navigate(Screen.TOUCH)
        rule.mainClock.autoAdvance = false
        rule.setContent { RcTheme(vm.settings.value.theme) { TouchDriveScreen(vm) } }
        shot("03_conduccion_tactil_compatible_sin_conexion")
    }

    @Test fun keyboard() {
        val vm = vm()
        vm.setSimulation(true)
        vm.navigate(Screen.KEYBOARD)
        vm.controller.tick()
        vm.controller.onKey(KeyAction.FORWARD, true, false)
        vm.controller.onKey(KeyAction.LEFT, true, false)
        rule.mainClock.autoAdvance = false
        rule.setContent { RcTheme(vm.settings.value.theme) { KeyboardDriveScreen(vm) } }
        shot("04_conduccion_teclado")
    }

    @Test fun diagnostics() {
        val vm = vm()
        vm.setSimulation(true)
        vm.navigate(Screen.DIAGNOSTICS)
        rule.mainClock.autoAdvance = false
        rule.setContent { RcTheme(vm.settings.value.theme) { DiagnosticsScreen(vm) } }
        shot("05_diagnostico")
    }

    @Test fun settings() {
        val vm = vm()
        rule.mainClock.autoAdvance = false
        rule.setContent { RcTheme(vm.settings.value.theme) { SettingsScreen(vm) } }
        shot("06_configuracion")
    }
}
