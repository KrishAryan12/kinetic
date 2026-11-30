package dev.kinetic.designsystem

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * KINETIC DESIGN SYSTEM v4 — "Noir", quieter.
 *
 * Quiet luxury. A near-black canvas with hairline-edged surfaces instead of gradients. Champagne is the one signature
 * accent: primary actions, selection, the brand, and the recovery figure. v4 pulls every domain colour into one
 * desaturated family around it, so no screen shows a burst of unrelated colours.
 * Typography: light, tightly tracked display figures; small-caps eyebrow labels with wide tracking; sentence-case
 * body. Motion is short and springy, and nothing bounces twice. Colour is never the only signal.
 */

@Immutable
data class KineticColors(
    val base: Color = Color(0xFF060607),
    val surface: Color = Color(0xFF0E0E10),
    val surfaceRaised: Color = Color(0xFF141417),
    val surfaceHigh: Color = Color(0xFF1C1C20),
    val line: Color = Color(0x12FFFFFF),
    val lineStrong: Color = Color(0x22FFFFFF),
    // Ink: warm ivory. Contrast on base: text 18:1, textDim 8:1, textFaint 4.6:1.
    val text: Color = Color(0xFFF6F2EA),
    val textDim: Color = Color(0xFFA8A49C),
    val textFaint: Color = Color(0xFF77746E),
    // Signature accent: champagne.
    val accent: Color = Color(0xFFE6CF9F),
    val accentHi: Color = Color(0xFFF7EBCF),
    val accentDeep: Color = Color(0xFFB8955A),
    // Domain signals (v4): one tonal family. Recovery is the champagne itself; the others are desaturated
    // neighbours (cool pewter for sleep, warm bronze for effort, clay for the heart), so data reads as one calm
    // palette instead of bursts of colour. Shape, labels and position carry meaning; colour only supports it.
    val recovery: Color = Color(0xFFE6CF9F),
    val recoveryDeep: Color = Color(0xFFB8955A),
    val sleep: Color = Color(0xFFAEB3CC),
    val sleepDeep: Color = Color(0xFF6F7592),
    val strain: Color = Color(0xFFC9A27E),
    val strainDeep: Color = Color(0xFF94704F),
    val food: Color = Color(0xFFD9C8A2),
    val heart: Color = Color(0xFFCF9590),
    // Sleep stages: four steps of one cool hue, light to dark as sleep deepens.
    val stageAwake: Color = Color(0xFFDCD6CB),
    val stageRem: Color = Color(0xFFAEB7D3),
    val stageLight: Color = Color(0xFF7D86A6),
    val stageDeep: Color = Color(0xFF4C5372),
    // States: muted, never neon. Direction is also given by sign and words.
    val ok: Color = Color(0xFFA9C4AE),
    val warn: Color = Color(0xFFD9BC82),
    val bad: Color = Color(0xFFD49186),
    // Primary action (champagne face, dark ink)
    val press: Color = Color(0xFFE6CF9F),
    val pressEdge: Color = Color(0xFFB8955A),
) {
    /** Metallic champagne: light sheen at the top-left, deeper toward the lower edge. */
    val accentBrush: Brush get() = Brush.linearGradient(listOf(accentHi, accent, accentDeep))
}

object Space {
    val xxs = 2.dp; val xs = 4.dp; val s = 8.dp; val m = 12.dp; val l = 16.dp; val xl = 24.dp; val xxl = 32.dp; val xxxl = 48.dp
    val gutter = 20.dp
}

object Radius {
    val s = 12.dp; val m = 20.dp; val l = 26.dp; val xl = 34.dp
    val card = RoundedCornerShape(l)
    val tile = RoundedCornerShape(m)
    val pill = RoundedCornerShape(percent = 50)
}

object Depth { val button = 4.dp; val card = 6.dp }

object Motion {
    const val FAST = 150
    const val BASE = 260
    const val SLOW = 480
    /** Material "emphasized decelerate": quick start, long soft landing. */
    val Emphasized = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    fun <T> press() = spring<T>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)
    fun <T> settle() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
}

/** Google Sans Flex from the device (Pixel); falls back to the platform sans elsewhere. */
private val gsf = DeviceFontFamilyName("google-sans-flex")
val KineticFont = FontFamily(
    Font(gsf, FontWeight.ExtraLight), Font(gsf, FontWeight.Light), Font(gsf, FontWeight.Normal), Font(gsf, FontWeight.Medium),
    Font(gsf, FontWeight.SemiBold), Font(gsf, FontWeight.Bold),
)

object KineticType {
    private const val TNUM = "tnum"
    val sans = KineticFont
    val mono = KineticFont // figures use tabular numerals instead of a monospace face

    val display = TextStyle(fontFamily = sans, fontSize = 72.sp, lineHeight = 72.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = (-3).sp, fontFeatureSettings = TNUM)
    val hero = TextStyle(fontFamily = sans, fontSize = 46.sp, lineHeight = 48.sp, fontWeight = FontWeight.Light, letterSpacing = (-1.6).sp, fontFeatureSettings = TNUM)
    val figureLarge = TextStyle(fontFamily = sans, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Light, letterSpacing = (-0.8).sp, fontFeatureSettings = TNUM)
    val figure = TextStyle(fontFamily = sans, fontSize = 14.sp, lineHeight = 20.sp, fontFeatureSettings = TNUM)
    val micro = TextStyle(fontFamily = sans, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.1.sp, fontFeatureSettings = TNUM)
    /** Small-caps label above sections and figures: the quiet signal of a considered layout. */
    val eyebrow = TextStyle(fontFamily = sans, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.8.sp)
    val title = TextStyle(fontFamily = sans, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Normal, letterSpacing = (-1.1).sp)
    val headline = TextStyle(fontFamily = sans, fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp)
    val body = TextStyle(fontFamily = sans, fontSize = 15.sp, lineHeight = 23.sp, letterSpacing = 0.05.sp)
    val bodyStrong = body.copy(fontWeight = FontWeight.Medium)
    val label = TextStyle(fontFamily = sans, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.15.sp)
    val button = TextStyle(fontFamily = sans, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp)
}

val LocalKineticColors = staticCompositionLocalOf { KineticColors() }
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun KineticTheme(content: @Composable () -> Unit) {
    val c = KineticColors()
    val ctx = LocalContext.current
    val reduced = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = c.base, surface = c.surface, surfaceVariant = c.surfaceRaised, surfaceContainer = c.surface,
            onBackground = c.text, onSurface = c.text, onSurfaceVariant = c.textDim,
            primary = c.accent, onPrimary = c.base, secondary = c.textDim, outline = c.lineStrong, error = c.bad,
        ),
        typography = Typography(
            bodyLarge = KineticType.body, bodyMedium = KineticType.body, labelLarge = KineticType.button,
            labelMedium = KineticType.label, titleLarge = KineticType.headline,
        ),
    ) {
        CompositionLocalProvider(LocalKineticColors provides c, LocalReducedMotion provides reduced, content = content)
    }
}

object Kinetic {
    val colors: KineticColors @Composable get() = LocalKineticColors.current
    val reducedMotion: Boolean @Composable get() = LocalReducedMotion.current
}
