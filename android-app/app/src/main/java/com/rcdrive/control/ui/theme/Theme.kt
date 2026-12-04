package com.rcdrive.control.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.rcdrive.control.settings.VisualTheme

/** Colores de estado de seguridad (rojo / amarillo / verde). */
object Safety {
    val Ok = Color(0xFF2ECC71)
    val Warn = Color(0xFFFFC107)
    val Danger = Color(0xFFE53935)
    val Off = Color(0xFF5B636E)
    val Info = Color(0xFF4FC3F7)
}

@Immutable
data class RcPalette(
    val background: Color,
    val panel: Color,
    val panelBorder: Color,
    val accent: Color,
    val text: Color,
    val textDim: Color,
    val metalLight: Color,
    val metalDark: Color,
) {
    val metal: Brush get() = Brush.verticalGradient(listOf(metalLight, metalDark))
    val panelBrush: Brush get() = Brush.verticalGradient(listOf(panel.copy(alpha = 0.98f), background))
}

fun paletteFor(t: VisualTheme) = when (t) {
    VisualTheme.RACING -> RcPalette(Color(0xFF0B0D10), Color(0xFF161A20), Color(0xFF2C333C), Color(0xFFE53935),
        Color(0xFFECEFF1), Color(0xFF9AA4AF), Color(0xFF6E7781), Color(0xFF262B31))
    VisualTheme.NEON -> RcPalette(Color(0xFF070B10), Color(0xFF111820), Color(0xFF1F3240), Color(0xFF00E5FF),
        Color(0xFFE0F7FA), Color(0xFF8FA9B5), Color(0xFF5E7380), Color(0xFF1B252D))
    VisualTheme.HIGH_CONTRAST -> RcPalette(Color.Black, Color(0xFF111111), Color.White, Color(0xFFFFEB3B),
        Color.White, Color(0xFFDDDDDD), Color(0xFFBDBDBD), Color(0xFF303030))
}

val LocalRc = staticCompositionLocalOf { paletteFor(VisualTheme.RACING) }

private val RcTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black, fontSize = 34.sp, letterSpacing = 1.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 17.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
)

@Composable
fun RcTheme(theme: VisualTheme, content: @Composable () -> Unit) {
    val p = paletteFor(theme)
    val scheme = darkColorScheme(
        primary = p.accent, onPrimary = Color.Black, secondary = Safety.Warn,
        background = p.background, onBackground = p.text, surface = p.panel, onSurface = p.text,
        surfaceVariant = p.panelBorder, onSurfaceVariant = p.textDim, error = Safety.Danger,
        outline = p.panelBorder,
    )
    CompositionLocalProvider(LocalRc provides p) {
        MaterialTheme(colorScheme = scheme, typography = RcTypography, content = content)
    }
}
