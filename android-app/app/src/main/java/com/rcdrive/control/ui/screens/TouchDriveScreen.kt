package com.rcdrive.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rcdrive.control.MainViewModel
import com.rcdrive.control.Screen
import com.rcdrive.control.protocol.ProtocolMode
import com.rcdrive.control.settings.KeyAction
import com.rcdrive.control.ui.components.CarTopView
import com.rcdrive.control.ui.components.HoldButton
import com.rcdrive.control.ui.components.Panel
import com.rcdrive.control.ui.theme.LocalRc
import com.rcdrive.control.ui.theme.Safety

@Composable
fun TouchDriveScreen(vm: MainViewModel) {
    val p = LocalRc.current
    val s by vm.settings.collectAsState()
    val d by vm.controller.state.collectAsState()
    val link by vm.linkState.collectAsState()
    val tel by vm.telemetry.collectAsState()
    val sim by vm.simSnapshot.collectAsState()
    val ev by vm.lastEvent.collectAsState()
    val now by vm.now.collectAsState()
    val view = buildVehicleView(s, link, tel, sim, d, ev, now)
    val compat = s.protocol == ProtocolMode.COMPATIBLE
    val c = vm.controller

    Column(Modifier.fillMaxSize().background(p.background)) {
        TopBar(vm, "Conducción táctil") { vm.navigate(Screen.HOME) }
        Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // ---------------- Sector izquierdo: cruceta direccional (mantener pulsado)
            Panel(Modifier.weight(1.2f).fillMaxHeight(), title = "Dirección") {
                val en = !d.emergency
                Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Spacer(Modifier.weight(1f))
                        HoldButton("▲\nADELANTE", { c.onPad(KeyAction.FORWARD, true) }, { c.onPad(KeyAction.FORWARD, false) },
                            Modifier.weight(1f).fillMaxHeight(), Safety.Ok, enabled = en, fontSize = 18.sp)
                        Spacer(Modifier.weight(1f))
                    }
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HoldButton("◀\nIZQUIERDA", { c.onPad(KeyAction.LEFT, true) }, { c.onPad(KeyAction.LEFT, false) },
                            Modifier.weight(1f).fillMaxHeight(), Safety.Info, enabled = en, fontSize = 16.sp)
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            Text(d.legacyChar.toString(), color = p.textDim, fontWeight = FontWeight.Black, fontSize = 30.sp)
                        }
                        HoldButton("▶\nDERECHA", { c.onPad(KeyAction.RIGHT, true) }, { c.onPad(KeyAction.RIGHT, false) },
                            Modifier.weight(1f).fillMaxHeight(), Safety.Info, enabled = en, fontSize = 16.sp)
                    }
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Spacer(Modifier.weight(1f))
                        HoldButton("▼\nATRÁS", { c.onPad(KeyAction.BACKWARD, true) }, { c.onPad(KeyAction.BACKWARD, false) },
                            Modifier.weight(1f).fillMaxHeight(), Safety.Warn, enabled = en, fontSize = 18.sp)
                        Spacer(Modifier.weight(1f))
                    }
                }
                Text("Mantener pulsado para mover · soltar = parar (S) · izquierda/derecha = giro sobre el eje · dos a la vez = parada",
                    color = p.textDim, fontSize = 11.sp)
            }
            // ---------------- Sector central: vehiculo e indicadores
            Panel(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(view.directionText, color = p.text, fontWeight = FontWeight.Black, fontSize = 15.sp)
                    Text(
                        if (compat) "Comando: ${d.legacyChar}" else "Solicitado: acel ${d.command.throttle}% · dir ${d.command.steer}%",
                        color = Safety.Info, fontSize = 12.sp,
                    )
                }
                CarTopView(view.motors, view.source, view.braking, view.front, view.rear, Modifier.weight(1f).fillMaxWidth())
                WarningList(view.warnings, max = 3)
            }
            // ---------------- Sector derecho: frenar, potencia, emergencia
            Panel(Modifier.weight(0.9f).fillMaxHeight(), title = "Freno y potencia") {
                if (compat) {
                    Text("Potencia: fija en el firmware", color = p.textDim, fontSize = 12.sp)
                } else {
                    Text("Potencia: ${d.powerPct}% de la máxima (${s.fwMaxPower}/255)", color = p.text, fontSize = 12.sp)
                    Slider(d.powerPct.toFloat(), { c.setPower(it.toInt()) }, valueRange = 10f..100f, steps = 8)
                }
                HoldButton("FRENAR\nX", { c.onPad(KeyAction.BRAKE, true) }, { c.onPad(KeyAction.BRAKE, false) },
                    Modifier.weight(1f).fillMaxWidth(), Safety.Danger, enabled = !d.emergency, fontSize = 26.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    EmergencyButton(vm, d.emergency, size = 72.dp)
                    Text("Frenar tiene prioridad. Tras frenar, soltar y volver a pulsar para mover.\nEsc = emergencia",
                        color = p.textDim, fontSize = 10.sp, textAlign = TextAlign.Start)
                }
            }
        }
    }
}
