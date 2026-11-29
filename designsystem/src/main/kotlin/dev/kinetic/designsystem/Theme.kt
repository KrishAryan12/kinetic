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
 * KINETIC DESIGN SYSTEM v2 — "Soft".
 *
 * Premium and calm: deep warm-black canvas, soft tonal cards with generous radii, one gentle signal colour per
 * domain, Google Sans Flex (the Pixel's own system font, no download) with tabular figures, spring physics on
 * every press. Restraint over decoration. Colour is never the only signal.
 */

@Immutable
data class KineticColors(
    val base: Color = Color(0xFF0A0A0D),
    val surface: Color = Color(0xFF15151A),
    val surfaceRaised: Color = Color(0xFF1D1D24),
    val surfaceHigh: Color = Color(0xFF26262F),
    val line: Color = Color(0x14FFFFFF),
    val lineStrong: Color = Color(0x24FFFFFF),
    // Ink — contrast on base: text 17:1, textDim 7.7:1, textFaint 4.6:1
    val text: Color = Color(0xFFF4F2EE),
    val textDim: Color = Color(0xFFA9A7B0),
    val textFaint: Color = Color(0xFF7A7882),
    // Domain signals (softened)
    val recovery: Color = Color(0xFF7BE0B5),
    val recoveryDeep: Color = Color(0xFF2FB8A0),
    val sleep: Color = Color(0xFF9AA3FF),
    val sleepDeep: Color = Color(0xFF6C63F0),
    val strain: Color = Color(0xFFFF9E6E),
    val strainDeep: Color = Color(0xFFFF6A5C),
    val food: Color = Color(0xFFF5CF6A),
    val heart: Color = Color(0xFFFF7A8A),
    // Sleep stages
    val stageAwake: Color = Color(0xFFFFB199),
    val stageRem: Color = Color(0xFF7FD6FF),
    val stageLight: Color = Color(0xFF9AA3FF),
    val stageDeep: Color = Color(0xFF5B55D6),
    // States
    val ok: Color = Color(0xFF7BE0B5),
    val warn: Color = Color(0xFFF5CF6A),
    val bad: Color = Color(0xFFFF7A7A),
    // Primary action
    val press: Color = Color(0xFFF4F2EE),
    val pressEdge: Color = Color(0xFFB9B6AF),
)

object Space {
    val xxs = 2.dp; val xs = 4.dp; val s = 8.dp; val m = 12.dp; val l = 16.dp; val xl = 24.dp; val xxl = 32.dp; val xxxl = 48.dp
    val gutter = 20.dp
}

object Radius {
    val s = 12.dp; val m = 18.dp; val l = 24.dp; val xl = 32.dp
    val card = RoundedCornerShape(l)
    val tile = RoundedCornerShape(m)
    val pill = RoundedCornerShape(percent = 50)
}

object Depth { val button = 4.dp; val card = 6.dp }

object Motion {
    const val FAST = 160
    const val BASE = 280
    const val SLOW = 520
    /** Material "emphasized decelerate": quick start, long soft landing. */
    val Emphasized = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    fun <T> press() = spring<T>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
    fun <T> settle() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow)
}

/** Google Sans Flex from the device (Pixel); falls back to the platform sans elsewhere. */
private val gsf = DeviceFontFamilyName("google-sans-flex")
val KineticFont = FontFamily(
    Font(gsf, FontWeight.Light), Font(gsf, FontWeight.Normal), Font(gsf, FontWeight.Medium),
    Font(gsf, FontWeight.SemiBold), Font(gsf, FontWeight.Bold),
)

object KineticType {
    private const val TNUM = "tnum"
    val sans = KineticFont
    val mono = KineticFont // figures use tabular numerals instead of a monospace face

    val display = TextStyle(fontFamily = sans, fontSize = 64.sp, lineHeight = 64.sp, fontWeight = FontWeight.Light, letterSpacing = (-2).sp, fontFeatureSettings = TNUM)
    val hero = TextStyle(fontFamily = sans, fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.Normal, letterSpacing = (-1.2).sp, fontFeatureSettings = TNUM)
    val figureLarge = TextStyle(fontFamily = sans, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.4).sp, fontFeatureSettings = TNUM)
    val figure = TextStyle(fontFamily = sans, fontSize = 14.sp, lineHeight = 20.sp, fontFeatureSettings = TNUM)
    val micro = TextStyle(fontFamily = sans, fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = TNUM)
    val title = TextStyle(fontFamily = sans, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)
    val headline = TextStyle(fontFamily = sans, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
    val body = TextStyle(fontFamily = sans, fontSize = 16.sp, lineHeight = 24.sp)
    val bodyStrong = body.copy(fontWeight = FontWeight.Medium)
    val label = TextStyle(fontFamily = sans, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp)
    val button = TextStyle(fontFamily = sans, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp)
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
            primary = c.text, onPrimary = c.base, secondary = c.recovery, outline = c.lineStrong, error = c.bad,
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
