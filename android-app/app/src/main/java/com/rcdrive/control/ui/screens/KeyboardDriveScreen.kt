package com.rcdrive.control.ui.screens

import android.view.KeyEvent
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rcdrive.control.MainViewModel
import com.rcdrive.control.Screen
import com.rcdrive.control.protocol.ProtocolMode
import com.rcdrive.control.settings.KeyAction
import com.rcdrive.control.ui.components.Badge
import com.rcdrive.control.ui.components.CarTopView
import com.rcdrive.control.ui.components.Panel
import com.rcdrive.control.ui.theme.LocalRc
import com.rcdrive.control.ui.theme.Safety

/** Nombre legible de un codigo de tecla. */
fun keyName(code: Int): String = when (code) {
    KeyEvent.KEYCODE_DPAD_UP -> "↑"; KeyEvent.KEYCODE_DPAD_DOWN -> "↓"
    KeyEvent.KEYCODE_DPAD_LEFT -> "←"; KeyEvent.KEYCODE_DPAD_RIGHT -> "→"
    KeyEvent.KEYCODE_SPACE -> "ESPACIO"; KeyEvent.KEYCODE_ESCAPE -> "ESC"
    KeyEvent.KEYCODE_PLUS -> "+"; KeyEvent.KEYCODE_MINUS -> "-"
    else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
}

@Composable
fun KeyboardDriveScreen(vm: MainViewModel) {
    val p = LocalRc.current
    val s by vm.settings.collectAsState()
    val d by vm.controller.state.collectAsState()
    val link by vm.linkState.collectAsState()
    val tel by vm.telemetry.collectAsState()
    val sim by vm.simSnapshot.collectAsState()
    val ev by vm.lastEvent.collectAsState()
    val now by vm.now.collectAsState()
    val kbd by vm.keyboardConnected.collectAsState()
    val view = buildVehicleView(s, link, tel, sim, d, ev, now)
    val compat = s.protocol == ProtocolMode.COMPATIBLE
    val pressed = d.keys.toSet()

    @Composable
    fun Key(action: KeyAction, w: Dp = 56.dp, active: Boolean = action in pressed, color: Color = p.accent) {
        val code = s.keyBindings[action] ?: return
        Box(
            Modifier.width(w).height(52.dp).clip(RoundedCornerShape(8.dp))
                .background(if (active) Brush.verticalGradient(listOf(color, color.copy(alpha = 0.7f))) else p.metal)
                .border(2.dp, if (active) Color.White else Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(keyName(code), color = if (active) Color.Black else Color.White, fontWeight = FontWeight.Black, fontSize = if (keyName(code).length > 3) 11.sp else 18.sp)
        }
    }

    Column(Modifier.fillMaxSize().background(p.background)) {
        TopBar(vm, "Conducción con teclado") { vm.navigate(Screen.HOME) }
        Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Panel(Modifier.weight(1f).fillMaxHeight(), title = "Teclas activas") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Badge(if (kbd) "Teclado físico detectado" else "No se detecta teclado físico", if (kbd) Safety.Ok else Safety.Warn)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Key(KeyAction.FORWARD)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { Key(KeyAction.LEFT); Key(KeyAction.BACKWARD); Key(KeyAction.RIGHT) }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Key(KeyAction.FORWARD_ALT)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { Key(KeyAction.LEFT_ALT); Key(KeyAction.BACKWARD_ALT); Key(KeyAction.RIGHT_ALT) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Key(KeyAction.EMERGENCY, color = Safety.Danger, active = d.emergency)
                    Key(KeyAction.BRAKE, w = 150.dp, color = Safety.Danger)
                    Key(KeyAction.POWER_DOWN, active = false); Key(KeyAction.POWER_UP, active = false)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Misma lógica que la cruceta: W/↑ = F, S/↓ = B, A/← = L, D/→ = R (giro sobre el eje), Espacio = X (frenar, prioridad), Esc = emergencia. " +
                        "Dos direcciones a la vez = parada: soltar todo y volver a pulsar." + if (compat) " Potencia fija en el firmware." else "",
                    color = p.textDim, fontSize = 12.sp,
                )
                Text("Al soltar las teclas de movimiento el vehículo se detiene. Si la app pierde el foco o el teclado se desconecta, se detiene.",
                    color = p.textDim, fontSize = 12.sp)
            }
            Panel(Modifier.weight(1.15f).fillMaxHeight(), padding = 8.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(view.directionText, color = p.text, fontWeight = FontWeight.Black, fontSize = 15.sp)
                    Text(if (compat) "Comando: ${d.legacyChar}" else "Solicitado: acel ${d.command.throttle}% · dir ${d.command.steer}%", color = Safety.Info, fontSize = 12.sp)
                }
                CarTopView(view.motors, view.source, view.braking, view.front, view.rear, Modifier.weight(1f).fillMaxWidth())
                WarningList(view.warnings, max = 3)
            }
            Panel(Modifier.weight(0.75f).fillMaxHeight(), title = "Potencia") {
                if (compat) {
                    Text("Fija (firmware original)", color = p.textDim, fontSize = 14.sp)
                } else {
                    Text("${d.powerPct}%", color = p.text, fontSize = 46.sp, fontWeight = FontWeight.Black)
                    LinearProgressIndicator(progress = { d.powerPct / 100f }, modifier = Modifier.fillMaxWidth().height(10.dp), color = p.accent)
                    Text("${keyName(s.keyBindings[KeyAction.POWER_UP] ?: 0)} / ${keyName(s.keyBindings[KeyAction.POWER_DOWN] ?: 0)}: ±${s.keyboardPowerStep}%", color = p.textDim, fontSize = 12.sp)
                    Text("Máxima en el Arduino: ${s.fwMaxPower}/255", color = p.textDim, fontSize = 12.sp)
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { EmergencyButton(vm, d.emergency, size = 110.dp) }
                Text("La pantalla táctil también puede detener el vehículo con este botón.", color = p.textDim, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.size(4.dp))
            }
        }
    }
}
