package com.rcdrive.control.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.rcdrive.control.ui.theme.LocalRc
import com.rcdrive.control.ui.theme.RcPalette
import com.rcdrive.control.ui.theme.Safety
import kotlin.math.abs

/** Origen de los datos mostrados: nunca se mezclan valores reales con solicitados. */
enum class DataSource(val label: String, val color: Color) {
    REAL("REAL (telemetría)", Safety.Ok),
    REQUESTED("SOLICITADO (comando)", Safety.Info),
    SIMULATED("SIMULADO", Color(0xFFBA68C8)),
}

enum class ObstacleLevel { CLEAR, CAUTION, DANGER, NO_ECHO, UNKNOWN, OFF }
data class ObstacleView(val level: ObstacleLevel, val text: String)

fun ObstacleLevel.color(): Color = when (this) {
    ObstacleLevel.CLEAR -> Safety.Ok
    ObstacleLevel.CAUTION -> Safety.Warn
    ObstacleLevel.DANGER -> Safety.Danger
    ObstacleLevel.NO_ECHO -> Safety.Info
    ObstacleLevel.UNKNOWN, ObstacleLevel.OFF -> Safety.Off
}

/**
 * Vehiculo visto desde arriba. Motores A y B: lado derecho; C y D: lado izquierdo.
 * (La posicion delantera/trasera de cada motor dentro de su lado se debe verificar
 * en el vehiculo; se dibuja A y C adelante.)
 * @param motors potencia por motor A,B,C,D en % (+ = adelante) o null si no hay dato
 */
@Composable
fun CarTopView(
    motors: List<Int>?,
    source: DataSource,
    braking: Boolean,
    front: ObstacleView,
    rear: ObstacleView,
    modifier: Modifier = Modifier,
) {
    val p = LocalRc.current
    val tm = rememberTextMeasurer()
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val carW = (w * 0.42f).coerceAtMost(h * 0.36f)
        val carH = carW * 1.75f
        val cx = w / 2f; val cy = h / 2f
        val left = cx - carW / 2; val top = cy - carH / 2

        // Indicadores de obstaculos
        obstacleArc(front, cx, top - carH * 0.04f, carW, true, tm)
        obstacleArc(rear, cx, top + carH + carH * 0.04f, carW, false, tm)

        // Ruedas: A (der. delantera), B (der. trasera), C (izq. delantera), D (izq. trasera)
        val ww = carW * 0.22f; val wh = carH * 0.24f
        val pos = listOf(
            Offset(left + carW - ww * 0.35f, top + carH * 0.12f),
            Offset(left + carW - ww * 0.35f, top + carH * 0.64f),
            Offset(left - ww * 0.65f, top + carH * 0.12f),
            Offset(left - ww * 0.65f, top + carH * 0.64f),
        )
        val names = listOf("A", "B", "C", "D")
        for (i in 0..3) wheel(pos[i], Size(ww, wh), names[i], motors?.getOrNull(i), braking, i < 2, p, tm)

        // Carroceria
        drawRoundRect(Color.Black.copy(alpha = 0.5f), Offset(left + 4f, top + 8f), Size(carW, carH), CornerRadius(carW * 0.3f))
        drawRoundRect(Brush.horizontalGradient(listOf(p.metalDark, p.metalLight.copy(alpha = 0.9f), p.metalDark), left, left + carW),
            Offset(left, top), Size(carW, carH), CornerRadius(carW * 0.3f))
        drawRoundRect(p.accent, Offset(left, top), Size(carW, carH), CornerRadius(carW * 0.3f), style = Stroke(carW * 0.025f))
        // Parabrisas y luneta
        val ws = Path().apply {
            moveTo(left + carW * 0.18f, top + carH * 0.30f); lineTo(left + carW * 0.82f, top + carH * 0.30f)
            lineTo(left + carW * 0.72f, top + carH * 0.42f); lineTo(left + carW * 0.28f, top + carH * 0.42f); close()
        }
        drawPath(ws, Color(0xFF0E1A24))
        drawRect(Color(0xFF0E1A24), Offset(left + carW * 0.26f, top + carH * 0.76f), Size(carW * 0.48f, carH * 0.07f))
        // Franja central
        drawRect(p.accent.copy(alpha = 0.8f), Offset(cx - carW * 0.05f, top + carH * 0.02f), Size(carW * 0.1f, carH * 0.26f))
        // Faros
        drawCircle(Color(0xFFFFF59D), carW * 0.06f, Offset(left + carW * 0.2f, top + carH * 0.05f))
        drawCircle(Color(0xFFFFF59D), carW * 0.06f, Offset(left + carW * 0.8f, top + carH * 0.05f))
        drawCircle(if (braking) Safety.Danger else Color(0xFF5D1A1A), carW * 0.06f, Offset(left + carW * 0.2f, top + carH * 0.96f))
        drawCircle(if (braking) Safety.Danger else Color(0xFF5D1A1A), carW * 0.06f, Offset(left + carW * 0.8f, top + carH * 0.96f))

        val lbl = tm.measure(source.label, TextStyle(color = source.color, fontSize = 10.sp, fontWeight = FontWeight.Bold))
        drawText(lbl, topLeft = Offset(cx - lbl.size.width / 2f, cy - lbl.size.height / 2f + carH * 0.08f))
        val izq = tm.measure("IZQ", TextStyle(color = p.textDim, fontSize = 10.sp))
        drawText(izq, topLeft = Offset(left - ww * 0.65f, top + carH * 0.47f))
        val der = tm.measure("DER", TextStyle(color = p.textDim, fontSize = 10.sp))
        drawText(der, topLeft = Offset(left + carW + ww * 0.65f - der.size.width, top + carH * 0.47f))
    }
}

private fun DrawScope.wheel(o: Offset, s: Size, name: String, pct: Int?, braking: Boolean, rightSide: Boolean, p: RcPalette, tm: TextMeasurer) {
    val col = when {
        pct == null -> Safety.Off
        braking && pct == 0 -> Safety.Danger
        pct > 0 -> Safety.Ok
        pct < 0 -> Color(0xFFFF9800)
        else -> p.textDim
    }
    drawRoundRect(Color(0xFF111316), o, s, CornerRadius(s.width * 0.3f))
    for (k in 1..5) drawLine(Color(0xFF2A2E33), Offset(o.x, o.y + s.height * k / 6f), Offset(o.x + s.width, o.y + s.height * k / 6f), 2f)
    drawRoundRect(col, o, s, CornerRadius(s.width * 0.3f), style = Stroke(s.width * 0.12f))
    // Flecha de sentido
    if (pct != null && pct != 0) {
        val cx = o.x + s.width / 2; val cy = o.y + s.height / 2; val a = s.height * 0.22f
        val dir = if (pct > 0) -1 else 1
        val path = Path().apply {
            moveTo(cx, cy + dir * a); lineTo(cx - s.width * 0.3f, cy - dir * a * 0.2f); lineTo(cx + s.width * 0.3f, cy - dir * a * 0.2f); close()
        }
        drawPath(path, col)
    }
    val label = name + "\n" + when { pct == null -> "--"; else -> "${abs(pct)}%" }
    val t = tm.measure(label, TextStyle(color = col, fontSize = 11.sp, fontWeight = FontWeight.Bold))
    val tx = if (rightSide) o.x + s.width * 1.25f else o.x - t.size.width - s.width * 0.25f
    drawText(t, topLeft = Offset(tx, o.y + s.height / 2 - t.size.height / 2))
}

private fun DrawScope.obstacleArc(v: ObstacleView, cx: Float, y: Float, carW: Float, front: Boolean, tm: TextMeasurer) {
    val col = v.level.color()
    val n = when (v.level) { ObstacleLevel.DANGER -> 3; ObstacleLevel.CAUTION -> 2; ObstacleLevel.CLEAR -> 1; else -> 1 }
    for (i in 0 until 3) {
        val r = carW * (0.45f + i * 0.17f)
        val alpha = if (i < n) 0.95f - i * 0.15f else 0.12f
        val c = if (front) Offset(cx, y + r) else Offset(cx, y - r)
        drawArc(col.copy(alpha = alpha), if (front) 235f else 55f, 70f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(carW * 0.05f))
    }
    val t = tm.measure(v.text, TextStyle(color = col, fontSize = 12.sp, fontWeight = FontWeight.Bold))
    val ty = if (front) (y - carW * 0.62f - t.size.height).coerceAtLeast(0f) else (y + carW * 0.62f).coerceAtMost(size.height - t.size.height)
    drawText(t, topLeft = Offset(cx - t.size.width / 2f, ty))
}
