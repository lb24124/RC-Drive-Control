package com.rcdrive.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.rcdrive.control.link.LinkState
import com.rcdrive.control.protocol.ProtocolMode
import com.rcdrive.control.ui.components.Badge
import com.rcdrive.control.ui.components.Banner
import com.rcdrive.control.ui.components.Led
import com.rcdrive.control.ui.components.RcButton
import com.rcdrive.control.ui.theme.LocalRc
import com.rcdrive.control.ui.theme.Safety

/** Barra superior comun de las pantallas de conduccion y tecnicas. */
@Composable
fun TopBar(vm: MainViewModel, title: String, onBack: () -> Unit) {
    val p = LocalRc.current
    val link by vm.linkState.collectAsState()
    val s by vm.settings.collectAsState()
    val sim by vm.simulation.collectAsState()
    var showSim by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(44.dp).background(Brush.verticalGradient(listOf(p.panel, p.background))).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver al inicio", tint = p.text) }
        Text(title.uppercase(), color = p.text, fontWeight = FontWeight.Black, fontSize = 16.sp, letterSpacing = 1.sp)
        Spacer(Modifier.weight(1f))
        if (sim) {
            Badge("MODO SIMULACIÓN", Color(0xFFBA68C8), filled = true)
            Row(Modifier.clip(RoundedCornerShape(6.dp)).clickable { showSim = true }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Science, null, tint = Color(0xFFBA68C8)); Text(" Panel sim.", color = Color(0xFFBA68C8), fontSize = 13.sp)
            }
        }
        Badge(if (s.protocol == ProtocolMode.ADVANCED) "AVANZADO" else "COMPATIBLE", if (s.protocol == ProtocolMode.ADVANCED) Safety.Ok else Safety.Warn)
        val (col, txt) = when (val l = link) {
            is LinkState.Connected -> Safety.Ok to l.name
            is LinkState.Connecting -> Safety.Warn to "Conectando…"
            is LinkState.Error -> Safety.Danger to "Desconectado"
            LinkState.Disconnected -> Safety.Danger to "Sin conexión"
        }
        Led(col); Text(txt, color = col, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
    if (showSim) SimPanelDialog(vm) { showSim = false }
}

/** Boton grande de parada de emergencia; enclavado muestra REARMAR. */
@Composable
fun EmergencyButton(vm: MainViewModel, emergency: Boolean, modifier: Modifier = Modifier, size: Dp = 96.dp) {
    if (!emergency) {
        Box(
            modifier.size(size).clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFFFF6659), Safety.Danger, Color(0xFF8E0000))))
                .border(4.dp, Brush.verticalGradient(listOf(Color(0xFFFFEB3B), Color(0xFFB28704))), CircleShape)
                .clickable { vm.emergencyStop() },
            contentAlignment = Alignment.Center,
        ) {
            Text("PARADA\nEMERGENCIA", color = Color.White, fontWeight = FontWeight.Black, fontSize = (size.value / 9).sp, textAlign = TextAlign.Center, lineHeight = (size.value / 8).sp)
        }
    } else {
        Box(
            modifier.size(size).clip(CircleShape).background(Safety.Warn).border(4.dp, Safety.Danger, CircleShape).clickable { vm.rearm() },
            contentAlignment = Alignment.Center,
        ) {
            Text("REARMAR", color = Color.Black, fontWeight = FontWeight.Black, fontSize = (size.value / 8).sp)
        }
    }
}

@Composable
fun WarningList(warnings: List<Warning>, modifier: Modifier = Modifier, max: Int = 3) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        warnings.take(max).forEach { Banner(it.text, it.color, Modifier.fillMaxWidth()) }
    }
}

/** Controles del modo simulacion: obstaculos, ausencia de eco y desconexion. */
@Composable
fun SimPanelDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val p = LocalRc.current
    val snap by vm.simSnapshot.collectAsState()
    val link by vm.linkState.collectAsState()
    var front by remember { mutableStateOf((snap?.envFront ?: 60).toFloat()) }
    var rear by remember { mutableStateOf((snap?.envRear ?: 60).toFloat()) }
    var frontEcho by remember { mutableStateOf(snap?.envFront != null) }
    var rearEcho by remember { mutableStateOf(snap?.envRear != null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
        title = { Text("Panel de simulación") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Los datos son SIMULADOS. No se envía nada al vehículo real. La distancia simulada disminuye al avanzar hacia el obstáculo.", color = p.textDim, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Obstáculo delantero: ${if (frontEcho) "${front.toInt()} cm" else "sin eco"}", Modifier.weight(1f))
                    Text("Eco", fontSize = 12.sp); Switch(frontEcho, { frontEcho = it; vm.simSetObstacle(true, if (it) front.toInt() else null) })
                }
                Slider(front, { front = it; if (frontEcho) vm.simSetObstacle(true, it.toInt()) }, valueRange = 1f..100f, enabled = frontEcho)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Obstáculo trasero: ${if (rearEcho) "${rear.toInt()} cm" else "sin eco"}", Modifier.weight(1f))
                    Text("Eco", fontSize = 12.sp); Switch(rearEcho, { rearEcho = it; vm.simSetObstacle(false, if (it) rear.toInt() else null) })
                }
                Slider(rear, { rear = it; if (rearEcho) vm.simSetObstacle(false, it.toInt()) }, valueRange = 1f..100f, enabled = rearEcho)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (link is LinkState.Connected) RcButton("Simular desconexión", { vm.simDisconnect() }, color = Safety.Danger)
                    else RcButton("Reconectar simulación", { vm.simReconnect() }, color = Safety.Ok)
                }
                Spacer(Modifier.width(4.dp))
            }
        },
    )
}
