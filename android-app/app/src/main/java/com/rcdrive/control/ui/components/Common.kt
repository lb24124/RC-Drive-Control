package com.rcdrive.control.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rcdrive.control.ui.theme.LocalRc

/** Panel con fondo oscuro, borde metalico y esquinas redondeadas. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    title: String? = null,
    padding: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalRc.current
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(p.panelBrush)
            .border(1.dp, Brush.verticalGradient(listOf(p.metalLight.copy(alpha = 0.7f), p.panelBorder)), RoundedCornerShape(14.dp))
            .padding(padding),
    ) {
        if (title != null) {
            Text(title.uppercase(), color = p.textDim, style = MaterialTheme.typography.labelLarge, fontSize = 12.sp)
            Spacer(Modifier.size(6.dp))
        }
        content()
    }
}

/** Indicador luminoso (LED). */
@Composable
fun Led(color: Color, on: Boolean = true, size: Dp = 12.dp) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(if (on) Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), color, color.copy(alpha = 0.6f)))
                        else Brush.radialGradient(listOf(Color(0xFF3A3F45), Color(0xFF1C1F23))))
            .border(1.dp, Color.Black.copy(alpha = 0.6f), CircleShape)
    )
}

/** Etiqueta pequeña de estado. */
@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier, filled: Boolean = false) {
    Box(
        modifier.clip(RoundedCornerShape(6.dp))
            .background(if (filled) color else color.copy(alpha = 0.15f))
            .border(1.dp, color, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text, color = if (filled) Color.Black else color, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Boton principal con acabado metalico. */
@Composable
fun RcButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color? = null,
    enabled: Boolean = true,
) {
    val p = LocalRc.current
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color ?: p.metalDark, contentColor = if (color != null) Color.Black else p.text,
            disabledContainerColor = p.panel, disabledContentColor = p.textDim.copy(alpha = 0.5f),
        ),
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/**
 * Boton de "mantener pulsado": onPress al tocar, onRelease al soltar, al cancelar el gesto
 * o si el boton desaparece de la pantalla (seguridad: nunca queda activo).
 */
@Composable
fun HoldButton(
    text: String,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = LocalRc.current.accent,
    enabled: Boolean = true,
    fontSize: TextUnit = 14.sp,
) {
    val p = LocalRc.current
    var pressed by remember { mutableStateOf(false) }
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    DisposableEffect(Unit) { onDispose { if (pressed) release() } }
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (pressed) color else p.metalDark)
            .border(2.dp, if (enabled) color else p.panelBorder, RoundedCornerShape(10.dp))
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true; press()
                    try { waitForUpOrCancellation() } finally { pressed = false; release() }
                }
            }
            .padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (pressed) Color.Black else if (enabled) p.text else p.textDim, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, fontSize = fontSize, lineHeight = fontSize * 1.1f)
    }
}

/** Aviso destacado. */
@Composable
fun Banner(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.8f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Led(color, size = 10.dp)
        Text(text, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}
