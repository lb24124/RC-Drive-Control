package com.rcdrive.control.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.rcdrive.control.ui.theme.LocalRc
import com.rcdrive.control.ui.theme.RcPalette
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Volante virtual. Se gira arrastrando el dedo alrededor del centro; al soltarlo
 * vuelve al centro con animacion y la direccion pasa a 0 de inmediato.
 * @param onAngle angulo en grados (-maxAngle..maxAngle)
 */
@Composable
fun SteeringWheel(
    maxAngle: Float,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onAngle: (Float) -> Unit,
) {
    val p = LocalRc.current
    val angle = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val cb by rememberUpdatedState(onAngle)
    val max by rememberUpdatedState(maxAngle)
    val tm = rememberTextMeasurer()

    Box(
        modifier
            .aspectRatio(1f)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val c = Offset(size.width / 2f, size.height / 2f)
                    fun ang(o: Offset) = Math.toDegrees(atan2((o.y - c.y).toDouble(), (o.x - c.x).toDouble())).toFloat()
                    var last = ang(down.position)
                    var acc = angle.value
                    scope.launch { angle.stop() }
                    val minR = size.width * 0.12f
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            val pos = ch.position
                            if (hypot(pos.x - c.x, pos.y - c.y) > minR) {
                                val a = ang(pos)
                                var d = a - last
                                if (d > 180f) d -= 360f
                                if (d < -180f) d += 360f
                                last = a
                                acc = (acc + d).coerceIn(-max, max)
                                scope.launch { angle.snapTo(acc) }
                                cb(acc)
                            }
                            ch.consume()
                        }
                    } finally {
                        cb(0f)  // direccion al centro inmediatamente
                        scope.launch { angle.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)) }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawGuide(p, angle.value, maxAngle)
            rotate(angle.value) { drawWheel(p, tm) }
        }
    }
}

private fun DrawScope.drawGuide(p: RcPalette, angle: Float, max: Float) {
    val r = size.minDimension / 2f
    val sw = r * 0.05f
    // Arco de recorrido y posicion actual
    drawArc(p.panelBorder, startAngle = -90f - max, sweepAngle = 2 * max, useCenter = false,
        topLeft = Offset(sw, sw), size = Size(size.width - 2 * sw, size.height - 2 * sw), style = Stroke(sw * 0.4f))
    val col = if (kotlin.math.abs(angle) < 2f) p.textDim else p.accent
    drawArc(col, startAngle = -90f, sweepAngle = angle, useCenter = false,
        topLeft = Offset(sw, sw), size = Size(size.width - 2 * sw, size.height - 2 * sw), style = Stroke(sw, cap = StrokeCap.Round))
}

private fun DrawScope.drawWheel(p: RcPalette, tm: TextMeasurer) {
    val c = center
    val r = size.minDimension / 2f * 0.86f
    val rim = r * 0.17f
    // Sombra
    drawCircle(Color.Black.copy(alpha = 0.45f), r + rim * 0.2f, c + Offset(0f, rim * 0.35f))
    // Aro (cuero con brillo metalico)
    drawCircle(Brush.sweepGradient(listOf(Color(0xFF1A1C1F), Color(0xFF3B4047), Color(0xFF15171A), Color(0xFF34383E), Color(0xFF1A1C1F)), c),
        r - rim / 2, c, style = Stroke(rim))
    drawCircle(p.metalLight.copy(alpha = 0.35f), r, c, style = Stroke(rim * 0.08f))
    drawCircle(p.metalLight.copy(alpha = 0.25f), r - rim, c, style = Stroke(rim * 0.08f))
    // Marca superior de centrado
    drawArc(p.accent, startAngle = -97f, sweepAngle = 14f, useCenter = false,
        topLeft = Offset(c.x - (r - rim / 2), c.y - (r - rim / 2)), size = Size(2 * (r - rim / 2), 2 * (r - rim / 2)), style = Stroke(rim))
    // Radios
    val spokeBrush = Brush.verticalGradient(listOf(p.metalLight, p.metalDark))
    val sw = rim * 0.75f
    drawLine(spokeBrush, Offset(c.x - r + rim, c.y + r * 0.05f), Offset(c.x + r - rim, c.y + r * 0.05f), sw, StrokeCap.Round)
    drawLine(spokeBrush, c, Offset(c.x, c.y + r - rim), sw, StrokeCap.Round)
    // Cubo central
    drawCircle(Brush.radialGradient(listOf(p.metalLight, p.metalDark), c, r * 0.32f), r * 0.3f, c)
    drawCircle(Color.Black.copy(alpha = 0.5f), r * 0.3f, c, style = Stroke(rim * 0.12f))
    drawCircle(p.accent, r * 0.12f, c)
    val t = tm.measure("RC", TextStyle(color = Color.White, fontSize = (r * 0.09f / density).sp, fontWeight = FontWeight.Black))
    drawText(t, topLeft = Offset(c.x - t.size.width / 2f, c.y - t.size.height / 2f))
}
