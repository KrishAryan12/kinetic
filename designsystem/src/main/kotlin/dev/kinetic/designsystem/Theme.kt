package dev.kinetic.designsystem

import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * KINETIC DESIGN TOKENS v1 — direction "Trace" (C) with "Slab" (A) tactile controls.
 *
 * Principles: near-black canvas, off-white ink, one signal colour per domain, monospace tabular figures,
 * hairline structure, crisp 2–4 dp corners, one restrained glow per screen, physical depth only on things you
 * can press. Colour is never the only signal: every state also has a word or a glyph.
 */

@Immutable
data class KineticColors(
    // Canvas and structure
    val base: Color = Color(0xFF09090A),
    val surface: Color = Color(0xFF121214),
    val surfaceRaised: Color = Color(0xFF1A1A1D),
    val line: Color = Color(0xFF26262B),
    val lineStrong: Color = Color(0xFF3A3A41),
    // Ink (contrast on base: text 16.9:1, textDim 7.5:1, textFaint 4.6:1 — all ≥ WCAG AA)
    val text: Color = Color(0xFFEDEBE6),
    val textDim: Color = Color(0xFFA19F99),
    val textFaint: Color = Color(0xFF7C7A75),
    // Domain signals
    val recovery: Color = Color(0xFF5EE6B0),
    val sleep: Color = Color(0xFF8C97FF),
    val strain: Color = Color(0xFFFF8A4C),
    val food: Color = Color(0xFFF2C94C),
    // Sleep stages (hypnogram): related hues of the sleep signal
    val stageAwake: Color = Color(0xFFFF8A80),
    val stageRem: Color = Color(0xFF6FD3FF),
    val stageLight: Color = Color(0xFF8C97FF),
    val stageDeep: Color = Color(0xFF4A4FC4),
    // States
    val ok: Color = Color(0xFF5EE6B0),
    val warn: Color = Color(0xFFF2C94C),
    val bad: Color = Color(0xFFFF5F57),
    // Tactile: the pressable "slab" face and its depth edge
    val press: Color = Color(0xFFEDEBE6),
    val pressEdge: Color = Color(0xFF8A8883),
)

object Space {
    val xxs = 2.dp; val xs = 4.dp; val s = 8.dp; val m = 12.dp; val l = 16.dp; val xl = 24.dp; val xxl = 32.dp; val xxxl = 48.dp
    /** Screen side gutter. */
    val gutter = 16.dp
}

object Radius { val hair = 2.dp; val s = 4.dp; val m = 8.dp }

object Depth {
    /** Offset of a tactile slab's edge; collapses to 0 when pressed. */
    val button = 5.dp
    val card = 7.dp
}

object Motion {
    const val FAST = 120
    const val BASE = 220
    const val SLOW = 360
}

object KineticType {
    val mono = FontFamily.Monospace
    val sans = FontFamily.SansSerif

    val display = TextStyle(fontFamily = mono, fontSize = 56.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold, letterSpacing = (-2).sp)
    val hero = TextStyle(fontFamily = mono, fontSize = 40.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
    val figureLarge = TextStyle(fontFamily = mono, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)
    val figure = TextStyle(fontFamily = mono, fontSize = 13.sp, lineHeight = 18.sp)
    val micro = TextStyle(fontFamily = mono, fontSize = 10.sp, lineHeight = 12.sp)
    val title = TextStyle(fontFamily = sans, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)
    val body = TextStyle(fontFamily = sans, fontSize = 15.sp, lineHeight = 22.sp)
    val bodyStrong = body.copy(fontWeight = FontWeight.SemiBold)
    val label = TextStyle(fontFamily = sans, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.1.sp, fontWeight = FontWeight.SemiBold)
    val button = TextStyle(fontFamily = sans, fontSize = 13.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Black)
}

val LocalKineticColors = staticCompositionLocalOf { KineticColors() }

/** True when the user switched animations off (Settings › Accessibility › Remove animations). */
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun KineticTheme(content: @Composable () -> Unit) {
    val c = KineticColors()
    val ctx = LocalContext.current
    val reduced = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = c.base, surface = c.surface, surfaceVariant = c.surfaceRaised,
            onBackground = c.text, onSurface = c.text, onSurfaceVariant = c.textDim,
            primary = c.text, onPrimary = c.base, secondary = c.recovery, outline = c.line, error = c.bad,
        ),
        typography = Typography(bodyLarge = KineticType.body, bodyMedium = KineticType.body, labelMedium = KineticType.label),
    ) {
        CompositionLocalProvider(LocalKineticColors provides c, LocalReducedMotion provides reduced, content = content)
    }
}

object Kinetic {
    val colors: KineticColors @Composable get() = LocalKineticColors.current
    val reducedMotion: Boolean @Composable get() = LocalReducedMotion.current
}
