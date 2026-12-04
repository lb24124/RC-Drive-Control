package com.rcdrive.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsMotorsports
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rcdrive.control.MainViewModel
import com.rcdrive.control.Screen
import com.rcdrive.control.link.LinkState
import com.rcdrive.control.protocol.ProtocolMode
import com.rcdrive.control.ui.components.Badge
import com.rcdrive.control.ui.components.Banner
import com.rcdrive.control.ui.components.Led
import com.rcdrive.control.ui.components.Panel
import com.rcdrive.control.ui.components.RcButton
import com.rcdrive.control.ui.theme.LocalRc
import com.rcdrive.control.ui.theme.Safety

@Composable
fun HomeScreen(vm: MainViewModel, onRequestPermissions: () -> Unit, onEnableBluetooth: () -> Unit) {
    val p = LocalRc.current
    val s by vm.settings.collectAsState()
    val link by vm.linkState.collectAsState()
    val devices by vm.bt.devices.collectAsState()
    val discovering by vm.bt.discovering.collectAsState()
    val selected by vm.selectedAddress.collectAsState()
    val perms by vm.permissionsOk.collectAsState()
    val sim by vm.simulation.collectAsState()
    val fw by vm.firmwareInfo.collectAsState()
    val connected = link is LinkState.Connected

    Row(Modifier.fillMaxSize().background(p.background).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // ------------------------------------------------ Conexion
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.SportsMotorsports, null, tint = p.accent, modifier = Modifier.size(40.dp))
                Column(Modifier.padding(start = 8.dp)) {
                    Text("RC Drive Control", style = androidx.compose.material3.MaterialTheme.typography.displaySmall, color = p.text)
                    Text("Control Bluetooth para vehículo de 4 motores · HC-05", color = p.textDim, fontSize = 13.sp)
                }
            }
            Panel(Modifier.fillMaxWidth().weight(1f), title = "Conexión Bluetooth") {
                val (col, txt) = when (val l = link) {
                    is LinkState.Connected -> Safety.Ok to "Conectado: ${l.name}"
                    is LinkState.Connecting -> Safety.Warn to "Conectando con ${l.name}…"
                    is LinkState.Error -> Safety.Danger to l.message
                    LinkState.Disconnected -> Safety.Danger to "Desconectado"
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Led(col, size = 14.dp); Text(txt, color = col, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2)
                    if (link is LinkState.Connecting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                }
                Spacer(Modifier.height(6.dp))
                when {
                    sim -> Banner("Modo simulación activo: la conexión Bluetooth real está deshabilitada", Color(0xFFBA68C8))
                    !vm.bt.isSupported -> Banner("Este dispositivo no tiene Bluetooth", Safety.Danger)
                    !perms -> { Banner("Se necesitan permisos de Bluetooth", Safety.Warn); RcButton("Conceder permisos", onRequestPermissions, Modifier.padding(top = 6.dp)) }
                    !vm.bt.isEnabled -> { Banner("El Bluetooth está apagado", Safety.Warn); RcButton("Activar Bluetooth", onEnableBluetooth, Modifier.padding(top = 6.dp)) }
                    else -> {
                        Text("Dispositivos (emparejados primero, HC-05 destacado):", color = p.textDim, fontSize = 12.sp)
                        LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (devices.isEmpty()) item { Text("No hay dispositivos. Empareje el HC-05 o pulse Buscar.", color = p.textDim, fontSize = 13.sp) }
                            items(devices, key = { it.address }) { dv ->
                                val sel = dv.address == selected
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                        .background(if (sel) p.accent.copy(alpha = 0.18f) else p.panel)
                                        .border(1.dp, if (sel) p.accent else p.panelBorder, RoundedCornerShape(8.dp))
                                        .clickable { vm.selectedAddress.value = dv.address }.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Filled.Bluetooth, null, tint = if (sel) p.accent else p.textDim)
                                    Column(Modifier.weight(1f)) {
                                        Text(dv.name, color = p.text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(dv.address, color = p.textDim, fontSize = 11.sp)
                                    }
                                    if (dv.looksLikeHc05) Badge("HC-05", Safety.Ok)
                                    Badge(if (dv.paired) "Emparejado" else "Nuevo", if (dv.paired) Safety.Info else Safety.Warn)
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            RcButton(if (discovering) "Buscando…" else "Buscar", { vm.bt.refreshPaired(); vm.bt.startDiscovery() }, icon = Icons.Filled.BluetoothSearching, enabled = !discovering)
                            val selDev = devices.firstOrNull { it.address == selected }
                            if (selDev != null && !selDev.paired) RcButton("Emparejar", { vm.pairSelected() })
                            else RcButton("Conectar", { vm.connectSelected() }, icon = Icons.Filled.Bluetooth, color = Safety.Ok,
                                enabled = selected != null && link !is LinkState.Connecting)
                            RcButton("Desconectar", { vm.disconnect() }, icon = Icons.Filled.LinkOff, enabled = connected)
                        }
                    }
                }
            }
        }
        // ------------------------------------------------ Modalidades
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Panel(Modifier.fillMaxWidth(), title = "Protocolo / firmware") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProtocolMode.entries.forEach { m ->
                        val sel = s.protocol == m
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (sel) p.accent else p.metalDark)
                                .clickable { vm.updateSettings { it.copy(protocol = m) } }.padding(10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(if (m == ProtocolMode.COMPATIBLE) "Compatible (original)" else "Avanzado (mejorado)",
                                color = if (sel) Color.Black else p.text, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (s.protocol == ProtocolMode.COMPATIBLE)
                    Banner("Firmware original: sin parada automática por pérdida de conexión, sin curvas ni potencia variable.", Safety.Warn)
                else if (fw != null) Banner("Firmware detectado: ${fw!!.name} ${fw!!.version}", Safety.Ok)
                else if (connected && s.bidirectional) Banner("Esperando identificación del firmware…", Safety.Info)
                else Banner("Requiere cargar firmware_avanzado.ino en el Arduino.", Safety.Info)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeCard("Conducción táctil", "Volante, pedales y freno de emergencia", Icons.Filled.TouchApp, Modifier.weight(1f)) { vm.navigate(Screen.TOUCH) }
                ModeCard("Conducción con teclado", "Teclado físico Bluetooth o USB OTG", Icons.Filled.Keyboard, Modifier.weight(1f)) { vm.navigate(Screen.KEYBOARD) }
            }
            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Modo simulación", color = p.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Probar la app sin Arduino. No se envía nada al vehículo real.", color = p.textDim, fontSize = 12.sp)
                    }
                    Switch(sim, { vm.setSimulation(it) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RcButton("Diagnóstico", { vm.navigate(Screen.DIAGNOSTICS) }, Modifier.weight(1f), icon = Icons.Filled.Build)
                RcButton("Prueba de motores", { vm.navigate(Screen.DIAGNOSTICS) }, Modifier.weight(1f), icon = Icons.Filled.Tune)
                RcButton("Configuración", { vm.navigate(Screen.SETTINGS) }, Modifier.weight(1f), icon = Icons.Filled.Settings)
            }
        }
    }
}

@Composable
private fun ModeCard(title: String, subtitle: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalRc.current
    Column(
        modifier.height(130.dp).clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(p.metalDark, p.panel)))
            .border(2.dp, Brush.verticalGradient(listOf(p.accent, p.panelBorder)), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(icon, null, tint = p.accent, modifier = Modifier.size(38.dp))
        Column {
            Text(title, color = p.text, fontWeight = FontWeight.Black, fontSize = 17.sp)
            Text(subtitle, color = p.textDim, fontSize = 12.sp)
        }
    }
}
