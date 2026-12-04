package com.rcdrive.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rcdrive.control.MainViewModel
import com.rcdrive.control.Screen
import com.rcdrive.control.link.LinkState
import com.rcdrive.control.link.LogDir
import com.rcdrive.control.protocol.ProtocolMode
import com.rcdrive.control.ui.components.Banner
import com.rcdrive.control.ui.components.HoldButton
import com.rcdrive.control.ui.components.Led
import com.rcdrive.control.ui.components.Panel
import com.rcdrive.control.ui.components.RcButton
import com.rcdrive.control.ui.theme.LocalRc
import com.rcdrive.control.ui.theme.Safety
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosticsScreen(vm: MainViewModel) {
    val p = LocalRc.current
    val s by vm.settings.collectAsState()
    val d by vm.controller.state.collectAsState()
    val link by vm.linkState.collectAsState()
    val tel by vm.telemetry.collectAsState()
    val fw by vm.firmwareInfo.collectAsState()
    val now by vm.now.collectAsState()
    val sim by vm.simSnapshot.collectAsState()
    val compat = s.protocol == ProtocolMode.COMPATIBLE
    val connected = link is LinkState.Connected

    Column(Modifier.fillMaxSize().background(p.background)) {
        TopBar(vm, "Diagnóstico del vehículo") { vm.navigate(Screen.HOME) }
        Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // ------------------------------------------- Prueba de motores
            Panel(Modifier.weight(1.1f).fillMaxHeight(), title = "Prueba individual de motores") {
                Banner("Realice las pruebas con las RUEDAS LEVANTADAS del suelo", Safety.Danger, Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Lado izquierdo: C y D
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("LADO IZQUIERDO", color = p.textDim, fontSize = 11.sp)
                        MotorTestBox(vm, 2, "C", Modifier.weight(1f), d.emergency)
                        MotorTestBox(vm, 3, "D", Modifier.weight(1f), d.emergency)
                    }
                    // Chasis
                    Box(Modifier.width(54.dp).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(p.metalDark).border(2.dp, p.accent, RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center) { Text("▲\nFRENTE", color = p.textDim, fontSize = 10.sp) }
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("LADO DERECHO", color = p.textDim, fontSize = 11.sp)
                        MotorTestBox(vm, 0, "A", Modifier.weight(1f), d.emergency)
                        MotorTestBox(vm, 1, "B", Modifier.weight(1f), d.emergency)
                    }
                }
                if (compat) Text("Firmware original: potencia de prueba fija (VEL_PRUEBA = 255). El motor se detiene al soltar (se envía S).", color = p.textDim, fontSize = 11.sp)
                else {
                    Text("Potencia de prueba: ${d.testPowerPct}% de ${s.fwTestPower}/255 · el watchdog corta la prueba si se pierde la conexión", color = p.textDim, fontSize = 11.sp)
                    Slider(d.testPowerPct.toFloat(), { vm.controller.setTestPower(it.toInt()) }, valueRange = 10f..100f, steps = 8)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!d.emergency) RcButton("Probar emergencia", { vm.emergencyStop() }, color = Safety.Danger)
                    else RcButton("Rearmar", { vm.rearm() }, color = Safety.Warn)
                    RcButton("S parar", { vm.controller.sendRaw("S") }, enabled = connected)
                    RcButton("X freno", { vm.controller.sendRaw("X") }, enabled = connected)
                    RcButton("D distancias", { vm.controller.sendRaw("D") }, enabled = connected)
                }
            }
            // ------------------------------------------- Estado
            Panel(Modifier.weight(0.9f).fillMaxHeight(), title = "Estado") {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Line("Conexión", when (val l = link) { is LinkState.Connected -> "Conectado (${l.name})"; is LinkState.Connecting -> "Conectando"; is LinkState.Error -> l.message; else -> "Desconectado" },
                        if (connected) Safety.Ok else Safety.Danger)
                    Line("Modo", if (sim != null) "SIMULACIÓN" else "Vehículo real", if (sim != null) Color(0xFFBA68C8) else p.text)
                    Line("Protocolo", if (compat) "Compatible (comandos originales)" else "Avanzado (tramas con checksum)", p.text)
                    Line("Firmware", fw?.let { "${it.name} ${it.version} · PWM ${if (it.timerPwm) "Timer2" else "loop"}" } ?: if (compat) "Original (no informa)" else "Sin identificar", if (fw != null) Safety.Ok else p.textDim)
                    Line("Telemetría", when {
                        compat -> "No disponible con el firmware original"
                        !s.bidirectional -> "Desactivada (TX del Arduino sin cablear)"
                        tel == null -> "Sin datos recibidos"
                        else -> "Última hace ${now - tel!!.receivedAtMs} ms"
                    }, if (tel != null && now - tel!!.receivedAtMs < TELEMETRY_FRESH_MS) Safety.Ok else Safety.Warn)
                    Line("Tramas TX / RX", "${vm.log.txCount} / ${vm.log.rxCount}", p.text)
                    Line("Tramas dañadas", "${vm.log.corruptCount}", if (vm.log.corruptCount > 0) Safety.Warn else p.text)
                    Line("Último envío", d.lastSent.ifEmpty { "-" }, Safety.Info)
                    Spacer(Modifier.height(6.dp))
                    Text("SENSORES Y BLOQUEOS", color = p.textDim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    val t = tel
                    if (sim != null) {
                        Line("Delantero (sim)", sim!!.envFront?.let { "$it cm" } ?: "sin eco", p.text)
                        Line("Trasero (sim)", sim!!.envRear?.let { "$it cm" } ?: "sin eco", p.text)
                        Flag("Bloqueo delantero", sim!!.blockFront); Flag("Bloqueo trasero", sim!!.blockRear)
                        Flag("Enclavamiento avance", sim!!.latchFront); Flag("Enclavamiento retroceso", sim!!.latchRear)
                        Flag("Emergencia", sim!!.estop); Flag("Requiere neutro", sim!!.requireNeutral, Safety.Warn)
                    } else if (t != null && now - t.receivedAtMs < TELEMETRY_FRESH_MS) {
                        Line("Delantero (real)", if (t.sensorsDisabled) "desactivado" else t.distFront?.let { "$it cm" } ?: "sin eco", p.text)
                        Line("Trasero (real)", if (t.sensorsDisabled) "desactivado" else t.distRear?.let { "$it cm" } ?: "sin eco", p.text)
                        Flag("Bloqueo delantero", t.blockFront); Flag("Bloqueo trasero", t.blockRear)
                        Flag("Enclavamiento avance", t.latchFront); Flag("Enclavamiento retroceso", t.latchRear)
                        Flag("Emergencia", t.emergency); Flag("Requiere neutro", t.requiresNeutral, Safety.Warn)
                        Flag("Frenado activo", t.braking, Safety.Warn); Flag("Sin eco persistente (del./tras.)", t.noEchoFront || t.noEchoRear, Safety.Info)
                        Line("Motores A/B/C/D", t.motorPct.joinToString(" / ") { "$it%" }, p.text)
                    } else {
                        Text("Sin telemetría: los sensores siguen funcionando de forma autónoma en el Arduino, pero la app no recibe distancias.", color = p.textDim, fontSize = 12.sp)
                    }
                    Flag("Emergencia (app)", d.emergency)
                }
            }
            // ------------------------------------------- Registro
            Panel(Modifier.weight(1f).fillMaxHeight(), title = "Comandos enviados y recibidos") {
                val entries by vm.log.entries.collectAsState()
                var paused by remember { mutableStateOf(vm.log.paused) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RcButton(if (paused) "Reanudar" else "Pausar", { vm.log.paused = !vm.log.paused; paused = vm.log.paused })
                    RcButton("Limpiar", { vm.log.clear() })
                }
                val state = rememberLazyListState()
                LaunchedEffect(entries.size) { if (entries.isNotEmpty()) state.scrollToItem(entries.size - 1) }
                val fmt = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }
                LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp), state = state) {
                    items(entries) { e ->
                        val col = when (e.dir) { LogDir.TX -> Safety.Info; LogDir.RX -> Safety.Ok; LogDir.INFO -> p.textDim; LogDir.ERROR -> Safety.Danger }
                        Text("${fmt.format(Date(e.timeMs))} ${e.dir.name.padEnd(5)} ${e.text}", color = col, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

@Composable
private fun MotorTestBox(vm: MainViewModel, motor: Int, name: String, modifier: Modifier, emergency: Boolean) {
    val p = LocalRc.current
    val d by vm.controller.state.collectAsState()
    val active = d.motorTest?.motor == motor
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.panel)
            .border(2.dp, if (active) Safety.Ok else p.panelBorder, RoundedCornerShape(10.dp)).padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Led(if (active) Safety.Ok else Safety.Off); Text("  Motor $name", color = p.text, fontWeight = FontWeight.Black)
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HoldButton("▲ Adelante", { vm.controller.startMotorTest(motor, 1) }, { vm.controller.stopMotorTest() }, Modifier.weight(1f).fillMaxHeight(), Safety.Ok, enabled = !emergency)
            HoldButton("▼ Atrás", { vm.controller.startMotorTest(motor, -1) }, { vm.controller.stopMotorTest() }, Modifier.weight(1f).fillMaxHeight(), Color(0xFFFF9800), enabled = !emergency)
        }
    }
}

@Composable
private fun Line(label: String, value: String, color: Color) {
    val p = LocalRc.current
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = p.textDim, fontSize = 12.sp, modifier = Modifier.weight(0.45f))
        Text(value, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.55f))
    }
}

@Composable
private fun Flag(label: String, on: Boolean, color: Color = Safety.Danger) {
    val p = LocalRc.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Led(if (on) color else Safety.Off, on, 10.dp)
        Text("  $label", color = if (on) color else p.textDim, fontSize = 12.sp)
    }
}
