package dev.kinetic.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The one press behaviour for everything tappable: a spring scale-down (and optional dim) with a light haptic on
 * click. Uses `clickable`, so a press that turns into a scroll cancels cleanly (no stuck or jumping states), and
 * there is no rectangular ripple.
 */
fun Modifier.pressable(onClick: () -> Unit, label: String? = null, scale: Float = 0.97f, enabled: Boolean = true, role: Role = Role.Button): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    val reduced = Kinetic.reducedMotion
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && !reduced) scale else 1f, Motion.press(), label = "press")
    this
        .graphicsLayer { scaleX = s; scaleY = s }
        .clickable(interactionSource = source, indication = null, enabled = enabled, onClickLabel = label, role = role) {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick); onClick()
        }
}

/** Soft card: tonal surface, 24 dp radius, faint top highlight. Pressable when [onClick] is set. */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    label: String? = null,
    tint: Color? = null,
    shape: Shape = Radius.card,
    padding: Dp = Space.l,
    content: @Composable () -> Unit,
) {
    val c = Kinetic.colors
    val bg = if (tint != null) Brush.verticalGradient(listOf(tint.copy(alpha = 0.16f).over(c.surface), c.surface))
             else Brush.verticalGradient(listOf(c.surfaceRaised, c.surface))
    Box(
        modifier
            .then(if (onClick != null) Modifier.pressable(onClick, label, scale = 0.985f) else Modifier)
            .clip(shape)
            .background(bg)
            .border(1.dp, Brush.verticalGradient(listOf(c.lineStrong, c.line.copy(alpha = 0.02f))), shape)
            .padding(padding)
    ) { content() }
}

/** Kept for existing call sites: a non-pressable card. */
@Composable
fun Panel(modifier: Modifier = Modifier, padding: Dp = Space.l, content: @Composable () -> Unit) = Card(modifier, padding = padding, content = content)

fun Color.over(bg: Color): Color {
    val a = alpha
    return Color(red * a + bg.red * (1 - a), green * a + bg.green * (1 - a), blue * a + bg.blue * (1 - a), 1f)
}
fun Color.compositeOver(bg: Color) = over(bg)

/**
 * Primary button: a light pill with a soft lower lip that compresses on press (the "tactile" idea from A,
 * done with springs instead of offsets).
 */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Kinetic.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduced = Kinetic.reducedMotion
    val haptics = LocalHapticFeedback.current
    val k by animateFloatAsState(if (pressed && !reduced) 1f else 0f, Motion.press(), label = "lip")
    Box(
        modifier
            .heightIn(min = 52.dp)
            .graphicsLayer { val s = 1f - 0.03f * k; scaleX = s; scaleY = s; translationY = 2.dp.toPx() * k; alpha = if (enabled) 1f else 0.4f }
            .clickable(source, null, enabled = enabled, role = Role.Button) { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onClick() }
            // Lip drawn behind the face (no layout change while animating, so nothing jumps).
            .drawBehind {
                val r = size.height / 2
                drawRoundRect(c.pressEdge, Offset(0f, 3.dp.toPx() * (1 - k)), size, androidx.compose.ui.geometry.CornerRadius(r))
            }
            .clip(Radius.pill)
            .background(Brush.verticalGradient(listOf(Color.White, c.press))),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = KineticType.button, color = c.base, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = Space.xl, vertical = 15.dp))
    }
}

/** Secondary: tonal pill, same spring press. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, accent: Color = Kinetic.colors.text) {
    val c = Kinetic.colors
    Box(
        modifier.heightIn(min = 52.dp).pressable(onClick, text).clip(Radius.pill).background(c.surfaceHigh).border(1.dp, c.line, Radius.pill),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = KineticType.button, color = accent, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = Space.l, vertical = 15.dp))
    }
}

/** Small round icon button (e.g. ‹ ›). */
@Composable
fun RoundButton(glyph: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Kinetic.colors
    Box(
        modifier.size(44.dp).pressable(onClick, label, scale = 0.9f, enabled = enabled).clip(Radius.pill).background(c.surfaceHigh)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Text(glyph, style = KineticType.headline, color = if (enabled) c.text else c.textFaint) }
}

/** Segmented control (pill). */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    Row(modifier.clip(Radius.pill).background(c.surface).border(1.dp, c.line, Radius.pill).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            val bg by androidx.compose.animation.animateColorAsState(if (on) c.surfaceHigh else Color.Transparent, tween(Motion.FAST), label = "seg")
            Text(o, style = KineticType.label, color = if (on) c.text else c.textDim, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).clip(Radius.pill).background(bg).pressable({ onSelect(i) }, o, scale = 0.95f, role = Role.Tab).padding(vertical = 9.dp))
        }
    }
}

/** Section header: calm sentence-case title with optional trailing note. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    val c = Kinetic.colors
    Row(modifier.fillMaxWidth().padding(top = Space.xl, bottom = Space.s), verticalAlignment = Alignment.Bottom) {
        Text(text, style = KineticType.headline, color = c.text, modifier = Modifier.weight(1f))
        trailing?.let { Text(it, style = KineticType.micro, color = c.textDim) }
    }
}

enum class Tone { OK, WARN, BAD, NEUTRAL }

/** Soft status pill: dot + words (colour never alone). */
@Composable
fun Chip(text: String, tone: Tone = Tone.NEUTRAL, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    val col = when (tone) { Tone.OK -> c.ok; Tone.WARN -> c.warn; Tone.BAD -> c.bad; Tone.NEUTRAL -> c.textDim }
    Row(modifier.clip(Radius.pill).background(col.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(Radius.pill).background(col))
        Text("  $text", style = KineticType.micro, color = col)
    }
}

/** A value that may be missing: missing shows "—" and the reason, never 0. */
@Composable
fun Figure(value: String?, unit: String = "", missingReason: String = "no data", style: TextStyle = KineticType.figureLarge, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    if (value == null) {
        Column(modifier.semantics(mergeDescendants = true) { contentDescription = "missing: $missingReason" }) {
            Text("—", style = style, color = c.textFaint)
            Text(missingReason, style = KineticType.micro, color = c.textFaint)
        }
    } else Row(modifier, verticalAlignment = Alignment.Bottom) {
        Text(value, style = style, color = c.text)
        if (unit.isNotEmpty()) Text(" $unit", style = KineticType.label, color = c.textDim, modifier = Modifier.padding(bottom = 4.dp))
    }
}

/**
 * Recovery ring: gradient sweep with rounded caps and a soft halo, animating in once from 0. Null = not computable
 * (faint track only).
 */
@Composable
fun ArcGauge(value: Int?, color: Color, modifier: Modifier, stroke: Dp = 12.dp, glow: Boolean = true, colorEnd: Color = color) {
    val c = Kinetic.colors
    val reduced = Kinetic.reducedMotion
    val anim = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(value) { if (!reduced) anim.animateTo(1f, tween(1100, easing = Motion.Emphasized)) }
    Canvas(modifier) {
        val sw = stroke.toPx(); val inset = sw * 1.8f
        val sz = Size(size.width - inset * 2, size.height - inset * 2); val tl = Offset(inset, inset)
        drawArc(c.line.copy(alpha = 0.10f), 135f, 270f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        if (value != null) {
            val sweep = 270f * value.coerceIn(0, 100) / 100f * anim.value
            // Rotate so the gradient starts where the arc starts (no seam at 3 o'clock).
            val brush = Brush.sweepGradient(0f to colorEnd, 0.75f to color, 1f to color, center = center)
            rotate(135f) {
                if (glow) drawArc(color.copy(alpha = 0.10f), 0f, sweep, false, tl, sz, style = Stroke(sw * 3.2f, cap = StrokeCap.Round))
                drawArc(brush, 0f, sweep, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
    }
}

/** Diverging contribution bar with rounded ends; positive = better (signal colour), negative = soft red. */
@Composable
fun ZBar(z: Double, color: Color, modifier: Modifier) {
    val c = Kinetic.colors
    Canvas(modifier) {
        val mid = size.width / 2; val h = size.height * 0.42f; val top = (size.height - h) / 2
        drawRoundRect(c.line.copy(alpha = 0.08f), Offset(0f, top), Size(size.width, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
        val w = (z.coerceIn(-3.0, 3.0) / 3.0 * mid).toFloat()
        if (kotlin.math.abs(w) > 0.5f) drawRoundRect(if (z < 0) c.bad else color, Offset(if (w < 0) mid + w else mid, top), Size(kotlin.math.abs(w), h), androidx.compose.ui.geometry.CornerRadius(h / 2))
        drawCircle(c.textDim, 2.dp.toPx(), Offset(mid, size.height / 2))
    }
}

/** Number that counts up smoothly when it first appears or changes. */
@Composable
fun AnimatedNumber(value: Int, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val reduced = Kinetic.reducedMotion
    val anim = remember { Animatable(if (reduced) value.toFloat() else 0f) }
    LaunchedEffect(value) { if (reduced) anim.snapTo(value.toFloat()) else anim.animateTo(value.toFloat(), tween(900, easing = Motion.Emphasized)) }
    Text(anim.value.toInt().toString(), style = style, color = color, modifier = modifier)
}

/**
 * Staggered entrance: fades and floats a section up 12 dp, [index] × 60 ms after first composition.
 * Runs once per screen visit; skipped when animations are off.
 */
fun Modifier.reveal(index: Int): Modifier = composed {
    val reduced = Kinetic.reducedMotion
    // Saved across tab switches / back navigation so a revisit shows content at once instead of replaying.
    var shown by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(reduced) }
    val a = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!shown) {
            kotlinx.coroutines.delay(35L * index.coerceAtMost(6)) // whole cascade ≤ ~210 ms
            a.animateTo(1f, tween(320, easing = Motion.Emphasized))
            shown = true
        }
    }
    graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 10.dp.toPx() }
}
