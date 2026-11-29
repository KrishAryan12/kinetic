package dev.kinetic.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * PROVISIONAL tokens for Phase 1 (data health only). Phase 2 replaces these after you pick one of three visual
 * directions. Constraints already fixed by the brief: near-black base, off-white text, one signal colour per domain,
 * tabular monospace figures, colour never the only signal.
 */
@Immutable
data class KineticColors(
    val base: Color = Color(0xFF0A0A0B),
    val surface: Color = Color(0xFF141416),
    val surfaceRaised: Color = Color(0xFF1C1C1F),
    val line: Color = Color(0xFF2A2A2E),
    val text: Color = Color(0xFFEDEBE6),
    val textDim: Color = Color(0xFF9C9A94),
    val recovery: Color = Color(0xFF6FE3B4),
    val sleep: Color = Color(0xFF8E9BFF),
    val strain: Color = Color(0xFFFF8A4C),
    val food: Color = Color(0xFFF2C94C),
    val ok: Color = Color(0xFF6FE3B4),
    val warn: Color = Color(0xFFF2C94C),
    val bad: Color = Color(0xFFFF5F57),
)

val LocalKineticColors = staticCompositionLocalOf { KineticColors() }

object KineticType {
    val mono = FontFamily.Monospace
    /** Figures: monospace gives tabular alignment without font features. */
    val figure = TextStyle(fontFamily = mono, fontSize = 13.sp)
    val figureLarge = TextStyle(fontFamily = mono, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
    val label = TextStyle(fontSize = 12.sp, letterSpacing = 0.6.sp, fontWeight = FontWeight.Medium)
    val title = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun KineticTheme(content: @Composable () -> Unit) {
    val c = KineticColors()
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = c.base, surface = c.surface, surfaceVariant = c.surfaceRaised,
            onBackground = c.text, onSurface = c.text, onSurfaceVariant = c.textDim,
            primary = c.recovery, onPrimary = c.base, outline = c.line, error = c.bad,
        ),
        typography = Typography(),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalKineticColors provides c, content = content)
    }
}

object Kinetic {
    val colors: KineticColors @Composable get() = LocalKineticColors.current
}
