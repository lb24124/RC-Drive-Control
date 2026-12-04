package com.rcdrive.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rcdrive.control.MainViewModel
import com.rcdrive.control.Screen
import com.rcdrive.control.link.LinkState
import com.rcdrive.control.protocol.ProtocolMode
import com.rcdrive.control.settings.AppSettings
import com.rcdrive.control.settings.DriveMode
import com.rcdrive.control.settings.KeyAction
import com.rcdrive.control.settings.VisualTheme
import com.rcdrive.control.ui.components.Badge
import com.rcdrive.control.ui.components.Banner
import com.rcdrive.control.ui.components.Panel
import com.rcdrive.control.ui.components.RcButton
import com.rcdrive.control.ui.theme.LocalRc
import com.rcdrive.control.ui.theme.Safety

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val p = LocalRc.current
    val s by vm.settings.collectAsState()
    val link by vm.linkState.collectAsState()
    val conf by vm.confirmations.collectAsState()
    val capture by vm.keyCapture.collectAsState()
    val connected = link is LinkState.Connected
    val adv = s.protocol == ProtocolMode.ADVANCED
    val expected = s.firmwareParams().toMap()

    @Composable
    fun FwStatus(key: String) {
        val (txt, col) = when {
            !adv -> "Solo firmware avanzado" to p.textDim
            !connected -> "Se enviará al conectar" to p.textDim
            !s.bidirectional -> "Enviado · sin confirmación (sin telemetría)" to Safety.Warn
            conf[key] == null -> "Esperando confirmación…" to Safety.Warn
            conf[key] == expected[key] -> "✔ Confirmado por el Arduino" to Safety.Ok
            else -> "El Arduino aplicó ${conf[key]}" to Safety.Warn
        }
        Text(txt, color = col, fontSize = 11.sp)
    }

    @Composable
    fun SliderRow(label: String, value: Int, range: IntRange, unit: String, step: Int = 1, fwKey: String? = null, enabled: Boolean = true, onCommit: (Int) -> Unit) {
        var v by remember(value) { mutableFloatStateOf(value.toFloat()) }
        Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = if (enabled) p.text else p.textDim, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("${v.toInt()} $unit", color = p.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Slider(v, { v = (Math.round(it / step) * step).toFloat() }, valueRange = range.first.toFloat()..range.last.toFloat(),
                enabled = enabled, onValueChangeFinished = { onCommit(v.toInt()) })
            if (fwKey != null) FwStatus(fwKey)
        }
    }

    @Composable
    fun SwitchRow(label: String, value: Boolean, sub: String? = null, fwKey: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, color = if (enabled) p.text else p.textDim, fontSize = 14.sp)
                if (sub != null) Text(sub, color = p.textDim, fontSize = 11.sp)
                if (fwKey != null) FwStatus(fwKey)
            }
            Switch(value, onChange, enabled = enabled)
        }
    }

    @Composable
    fun <T> Choice(label: String, options: List<Pair<T, String>>, value: T, onChange: (T) -> Unit) {
        Text(label, color = p.text, fontSize = 14.sp)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (o, txt) ->
                val sel = o == value
                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (sel) p.accent else p.metalDark).clickable { onChange(o) }.padding(8.dp),
                    contentAlignment = Alignment.Center) { Text(txt, color = if (sel) Color.Black else p.text, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }

    fun upd(f: (AppSettings) -> AppSettings) = vm.updateSettings(f)

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(p.background)) {
        TopBar(vm, "Configuración") { vm.navigate(Screen.HOME) }
        Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // ------------------------------------------------ App
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Panel(Modifier.fillMaxWidth(), title = "Aplicación (solo local, no modifica el Arduino)") {
                    Choice("Modalidad de conducción predeterminada", listOf(DriveMode.TOUCH to "Táctil", DriveMode.KEYBOARD to "Teclado"), s.driveMode) { m -> upd { it.copy(driveMode = m) } }
                    Choice("Protocolo de comunicación", listOf(ProtocolMode.COMPATIBLE to "Compatible (original)", ProtocolMode.ADVANCED to "Avanzado"), s.protocol) { m -> upd { it.copy(protocol = m) } }
                    SwitchRow("Comunicación bidireccional", s.bidirectional,
                        "Activar solo si el pin 13 del Arduino está cableado al RXD del HC-05 (con divisor de tensión). Habilita telemetría y confirmaciones.",
                        enabled = adv) { v -> upd { it.copy(bidirectional = v) } }
                    SliderRow("Sensibilidad del volante", s.steeringSensitivity, 50..200, "%", 5) { v -> upd { it.copy(steeringSensitivity = v) } }
                    SliderRow("Zona muerta del volante", s.steeringDeadZone, 0..30, "%") { v -> upd { it.copy(steeringDeadZone = v) } }
                    SliderRow("Giro máximo del volante", s.steeringMaxAngle, 60..270, "°", 15) { v -> upd { it.copy(steeringMaxAngle = v) } }
                    SliderRow("Teclado: paso de potencia (+/-)", s.keyboardPowerStep, 5..25, "%", 5) { v -> upd { it.copy(keyboardPowerStep = v) } }
                    SliderRow("Teclado: dirección en curvas", s.keyboardTurnPct, 20..100, "%", 5) { v -> upd { it.copy(keyboardTurnPct = v) } }
                    SwitchRow("Sonidos", s.sounds) { v -> upd { it.copy(sounds = v) } }
                    SwitchRow("Vibraciones", s.vibration) { v -> upd { it.copy(vibration = v) } }
                    SwitchRow("Reconexión Bluetooth automática", s.autoReconnect, "Reintenta 5 veces. Nunca reanuda el movimiento: hay que soltar y volver a ordenar.") { v -> upd { it.copy(autoReconnect = v) } }
                    Choice("Tema visual", VisualTheme.entries.map { it to it.label }, s.theme) { t -> upd { it.copy(theme = t) } }
                }
                Panel(Modifier.fillMaxWidth(), title = "Asignación de teclas") {
                    KeyAction.entries.forEach { a ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(a.label, color = p.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Badge(keyName(s.keyBindings[a] ?: 0), p.accent)
                            TextButton(onClick = { vm.keyCapture.value = a }) { Text("Reasignar") }
                        }
                    }
                    RcButton("Restaurar teclas predeterminadas", { upd { it.copy(keyBindings = AppSettings().keyBindings) } })
                }
            }
            // ------------------------------------------------ Firmware
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Panel(Modifier.fillMaxWidth(), title = "Firmware avanzado (se envía al Arduino)") {
                    if (!adv) Banner("Con el firmware original estos valores están fijos en el código (.ino) y no se pueden cambiar desde la app.", Safety.Warn)
                    else Banner("Los valores no se guardan en el Arduino: la app los reenvía en cada conexión.", Safety.Info)
                    Spacer(Modifier.height(4.dp))
                    SliderRow("Potencia máxima de marcha (VM)", s.fwMaxPower, 0..255, "/255", fwKey = "VM", enabled = adv) { v -> upd { it.copy(fwMaxPower = v) } }
                    SliderRow("Potencia de prueba de motores (VP)", s.fwTestPower, 0..255, "/255", fwKey = "VP", enabled = adv) { v -> upd { it.copy(fwTestPower = v) } }
                    SwitchRow("Aceleración progresiva (RA)", s.fwProgressive, "Desactivada = arranque directo como el original", fwKey = "RA", enabled = adv) { v -> upd { it.copy(fwProgressive = v) } }
                    if (s.fwProgressive) SliderRow("Tiempo de 0 a máximo", s.fwRampMs, 100..3000, "ms", 100, enabled = adv) { v -> upd { it.copy(fwRampMs = v) } }
                    SliderRow("Distancia de seguridad (DS)", s.fwSafetyDistance, 2..60, "cm", fwKey = "DS", enabled = adv) { v -> upd { it.copy(fwSafetyDistance = v) } }
                    SwitchRow("Arranque escalonado A20/B30/C10/D0 ms (ES)", s.fwStaggered, fwKey = "ES", enabled = adv) { v -> upd { it.copy(fwStaggered = v) } }
                    SwitchRow("Sacudida de arranque del motor D (KI)", s.fwKick, "Verificar primero con ruedas levantadas: aumenta el pico de corriente.", fwKey = "KI", enabled = adv) { v -> upd { it.copy(fwKick = v) } }
                    if (s.fwKick) SliderRow("Duración de la sacudida (KM)", s.fwKickMs, 0..300, "ms", 10, fwKey = "KM", enabled = adv) { v -> upd { it.copy(fwKickMs = v) } }
                    SliderRow("Factor de giro en curvas (GI)", s.fwTurnFactor, 0..200, "%", 10, fwKey = "GI", enabled = adv) { v -> upd { it.copy(fwTurnFactor = v) } }
                    Text("100 % = la rueda interior se detiene con giro máximo; 200 % = gira en sentido contrario.", color = p.textDim, fontSize = 11.sp)
                    SliderRow("Watchdog de comunicación (WD)", s.fwWatchdogMs, 200..3000, "ms", 100, fwKey = "WD", enabled = adv) { v -> upd { it.copy(fwWatchdogMs = v) } }
                    SwitchRow("Sensores ultrasónicos (SE)", s.fwSensors, "Desactivarlos elimina el bloqueo por obstáculos.", fwKey = "SE", enabled = adv) { v -> upd { it.copy(fwSensors = v) } }
                    if (s.bidirectional) SliderRow("Telemetría cada n tramas (TL)", s.fwTelemetryEvery, 1..10, "", fwKey = "TL", enabled = adv) { v -> upd { it.copy(fwTelemetryEvery = v) } }
                }
                RcButton("Restaurar todos los valores", { vm.resetSettings() }, color = Safety.Warn)
            }
        }
    }
    // Superposicion (no un dialogo) para que las teclas lleguen a la actividad
    if (capture != null) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)).clickable { vm.keyCapture.value = null }, contentAlignment = Alignment.Center) {
            Panel(title = "Reasignar: ${capture!!.label}") {
                Text("Pulse ahora la tecla en el teclado físico.", color = p.text, fontSize = 16.sp)
                Text("Si ya estaba asignada a otra acción, se intercambian. Toque fuera para cancelar.", color = p.textDim, fontSize = 13.sp)
            }
        }
    }
    }
}
