package com.rcdrive.control.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.rcdrive.control.ui.theme.LocalRc

/**
 * Pedal tactil. Proporcional: la intensidad depende de la altura del dedo sobre el pedal
 * (arriba = 100 %). En modo binario cualquier pulsacion vale 100 %.
 * Al soltar (o si el pedal desaparece de la pantalla) el valor vuelve a 0.
 */
@Composable
fun Pedal(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    binary: Boolean = false,
    enabled: Boolean = true,
    onValue: (Float) -> Unit,
) {
    val p = LocalRc.current
    var value by remember { mutableStateOf(0f) }
    val cb by rememberUpdatedState(onValue)
    val bin by rememberUpdatedState(binary)
    val tm = rememberTextMeasurer()
    DisposableEffect(Unit) { onDispose { if (value > 0f) cb(0f) } }

    Box(
        modifier.pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                fun v(y: Float) = if (bin) 1f else (1f - y / size.height).coerceIn(0.15f, 1f)
                value = v(down.position.y); cb(value)
                try {
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        val nv = v(ch.position.y)
                        if (nv != value) { value = nv; cb(nv) }
                        ch.consume()
                    }
                } finally { value = 0f; cb(0f) }
            }
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pressed = value > 0f
            val inset = if (pressed) size.width * 0.04f else 0f
            val w = size.width - 2 * inset
            val h = size.height - 2 * inset
            val cr = CornerRadius(w * 0.16f)
            // Sombra
            drawRoundRect(Color.Black.copy(alpha = 0.5f), Offset(inset, inset + h * 0.03f), Size(w, h), cr)
            // Placa metalica
            drawRoundRect(Brush.verticalGradient(listOf(p.metalLight, p.metalDark, Color(0xFF1B1E22))), Offset(inset, inset), Size(w, h * 0.97f), cr)
            // Relleno de intensidad
            if (pressed) {
                val fh = h * 0.97f * value
                drawRoundRect(color.copy(alpha = 0.55f), Offset(inset, inset + h * 0.97f - fh), Size(w, fh), cr)
            }
            // Estrias antideslizantes
            val n = 7
            for (i in 0 until n) {
                val y = inset + h * (0.18f + i * 0.1f)
                drawRoundRect(Color.Black.copy(alpha = 0.45f), Offset(inset + w * 0.16f, y), Size(w * 0.68f, h * 0.035f), CornerRadius(h * 0.02f))
                drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(inset + w * 0.16f, y + h * 0.035f), Size(w * 0.68f, h * 0.008f))
            }
            drawRoundRect(if (pressed) color else color.copy(alpha = 0.6f), Offset(inset, inset), Size(w, h * 0.97f), cr, style = Stroke(w * 0.035f))
            val t = tm.measure(label, TextStyle(color = if (pressed) Color.White else p.text, fontSize = 14.sp, fontWeight = FontWeight.Black))
            drawText(t, topLeft = Offset(center.x - t.size.width / 2f, inset + h * 0.04f))
            if (pressed && !binary) {
                val tv = tm.measure("${(value * 100).toInt()}%", TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                drawText(tv, topLeft = Offset(center.x - tv.size.width / 2f, inset + h * 0.88f - tv.size.height))
            }
        }
    }
}
