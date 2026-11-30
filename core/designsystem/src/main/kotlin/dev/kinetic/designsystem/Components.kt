package dev.kinetic.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The one press behaviour for everything tappable: a spring scale-down with a light haptic on click. Uses
 * `clickable`, so a press that turns into a scroll cancels cleanly, and there is no rectangular ripple.
 */
fun Modifier.pressable(onClick: () -> Unit, label: String? = null, scale: Float = 0.97f, enabled: Boolean = true, role: Role = Role.Button): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    val reduced = Kinetic.reducedMotion
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && !reduced) scale else 1f, Motion.press(), label = "press")
    val a by animateFloatAsState(if (pressed) 0.86f else 1f, tween(Motion.FAST), label = "pressDim")
    this
        .graphicsLayer { scaleX = s; scaleY = s; alpha = a }
        .clickable(interactionSource = source, indication = null, enabled = enabled, onClickLabel = label, role = role) {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick); onClick()
        }
}

/**
 * Noir surface: a flat tonal plane with a hairline edge and a 1 px highlight along the top, like light catching a
 * bevel. [tint] adds a faint glow from the top-left corner instead of a colour wash. Pressable when [onClick] is set.
 */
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
    Box(
        modifier
            .then(if (onClick != null) Modifier.pressable(onClick, label, scale = 0.985f) else Modifier)
            .clip(shape)
            .background(c.surface)
            .drawBehind {
                if (tint != null) drawRect(Brush.radialGradient(listOf(tint.copy(alpha = 0.11f), Color.Transparent), center = Offset(0f, 0f), radius = size.maxDimension * 0.9f))
                // Top bevel highlight.
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.10f), Color.Transparent)), Offset(size.width * 0.08f, 0f), Size(size.width * 0.84f, 1.dp.toPx()))
            }
            .border(1.dp, c.line, shape)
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

/** Primary: a champagne pill with a metallic sheen and a soft glow. One per screen. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Kinetic.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduced = Kinetic.reducedMotion
    val haptics = LocalHapticFeedback.current
    val k by animateFloatAsState(if (pressed && !reduced) 1f else 0f, Motion.press(), label = "press")
    Box(
        modifier
            .heightIn(min = 54.dp)
            .graphicsLayer { val s = 1f - 0.03f * k; scaleX = s; scaleY = s; alpha = if (enabled) 1f else 0.35f }
            .then(if (enabled) Modifier.shadow(18.dp, Radius.pill, ambientColor = c.accent.copy(alpha = 0.35f), spotColor = c.accent.copy(alpha = 0.45f)) else Modifier)
            .clickable(source, null, enabled = enabled, role = Role.Button) { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onClick() }
            .clip(Radius.pill)
            .background(c.accentBrush)
            .drawWithContent {
                drawContent()
                // Glassy top sheen, dimmer while pressed.
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f * (1 - k)), Color.Transparent), endY = size.height * 0.55f))
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = KineticType.button, color = Color(0xFF1A1610), textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = Space.xl, vertical = 16.dp))
    }
}

/** Secondary: a ghost pill with a hairline edge. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, accent: Color = Kinetic.colors.text) {
    val c = Kinetic.colors
    Box(
        modifier.heightIn(min = 54.dp).pressable(onClick, text).clip(Radius.pill).background(c.surfaceRaised).border(1.dp, c.lineStrong, Radius.pill),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = KineticType.button, color = accent, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = Space.l, vertical = 16.dp))
    }
}

/** Small round icon button (e.g. ‹ ›). */
@Composable
fun RoundButton(glyph: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Kinetic.colors
    Box(
        modifier.size(44.dp).pressable(onClick, label, scale = 0.9f, enabled = enabled).clip(Radius.pill).background(c.surfaceRaised).border(1.dp, c.line, Radius.pill)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val icon = when (glyph) { "‹" -> KIcons.Back; "›" -> KIcons.Forward; else -> null }
        if (icon != null) Icon(icon, null, tint = if (enabled) c.text else c.textFaint, modifier = Modifier.size(20.dp))
        else Text(glyph, style = KineticType.headline, color = if (enabled) c.text else c.textFaint)
    }
}

/** Round back button with a hairline edge; the only back affordance in the app. */
@Composable
fun BackButton(onBack: () -> Unit, modifier: Modifier = Modifier) = RoundButton("‹", "Back", onBack, modifier)

/**
 * Screen header for detail screens: back button, small-caps [eyebrow] (where you are) and a light title.
 * [trailing] sits at the right of the back row (e.g. a help button).
 */
@Composable
fun ScreenHeader(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, eyebrow: String? = null, trailing: (@Composable () -> Unit)? = null) {
    val c = Kinetic.colors
    Column(modifier.fillMaxWidth()) {
        Spacer(Modifier.height(Space.l))
        if (onBack != null || trailing != null) Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) BackButton(onBack)
            Spacer(Modifier.weight(1f))
            trailing?.invoke()
        }
        Spacer(Modifier.height(if (onBack != null) Space.l else Space.s))
        eyebrow?.let { Eyebrow(it) ; Spacer(Modifier.height(6.dp)) }
        Text(title, style = KineticType.title, color = c.text, modifier = Modifier.semantics { heading() }.reveal(0))
    }
}

/** Small-caps label. */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = Kinetic.colors.textDim) {
    Text(text.uppercase(), style = KineticType.eyebrow, color = color, modifier = modifier)
}

/** Segmented control with a sliding indicator. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    BoxWithConstraints(modifier.clip(Radius.pill).background(c.surface).border(1.dp, c.line, Radius.pill).padding(4.dp)) {
        val w = maxWidth / options.size.coerceAtLeast(1)
        val x by animateDpAsState(w * selected, Motion.settle(), label = "seg")
        Box(Modifier.offset(x = x).width(w).height(36.dp).clip(Radius.pill).background(c.surfaceHigh).border(1.dp, c.lineStrong, Radius.pill))
        Row(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, o ->
                val on = i == selected
                Box(Modifier.weight(1f).height(36.dp).clip(Radius.pill).pressable({ onSelect(i) }, o, scale = 0.95f, role = Role.Tab), contentAlignment = Alignment.Center) {
                    Text(o, style = KineticType.label, color = if (on) c.text else c.textDim, textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}

/**
 * Section header: small-caps eyebrow with a hairline running to the trailing note. Quiet, so the content leads.
 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    val c = Kinetic.colors
    Row(modifier.fillMaxWidth().padding(top = Space.xxl, bottom = Space.m), verticalAlignment = Alignment.CenterVertically) {
        Eyebrow(text, Modifier.semantics { heading() }, color = c.textDim)
        Box(Modifier.weight(1f).padding(horizontal = Space.m).height(1.dp).background(Brush.horizontalGradient(listOf(c.lineStrong, Color.Transparent))))
        trailing?.let { Text(it, style = KineticType.micro, color = c.textFaint, maxLines = 1) }
    }
}

enum class Tone { OK, WARN, BAD, NEUTRAL }

/** Soft status pill: dot + words (colour never alone). */
@Composable
fun Chip(text: String, tone: Tone = Tone.NEUTRAL, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    val col = when (tone) { Tone.OK -> c.ok; Tone.WARN -> c.warn; Tone.BAD -> c.bad; Tone.NEUTRAL -> c.textDim }
    Row(modifier.clip(Radius.pill).background(col.copy(alpha = 0.10f)).border(1.dp, col.copy(alpha = 0.22f), Radius.pill).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(5.dp).clip(Radius.pill).background(col))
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
 * Ring gauge: fine tick marks around a 270° track, a gradient sweep with a rounded cap, and a soft glow at the tip.
 * Animates in once from 0. Null = not computable (track only).
 */
@Composable
fun ArcGauge(value: Int?, color: Color, modifier: Modifier, stroke: Dp = 10.dp, glow: Boolean = true, colorEnd: Color = color) {
    val c = Kinetic.colors
    val reduced = Kinetic.reducedMotion
    val anim = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(value) { if (!reduced) anim.animateTo(1f, tween(1000, easing = Motion.Emphasized)) }
    Canvas(modifier) {
        val sw = stroke.toPx(); val inset = sw * 2.2f
        val sz = Size(size.width - inset * 2, size.height - inset * 2); val tl = Offset(inset, inset)
        // Ticks outside the track.
        val r0 = size.minDimension / 2 - sw * 0.6f; val r1 = r0 - sw * 0.55f
        for (i in 0..54) {
            val a = Math.toRadians(135.0 + 270.0 * i / 54)
            val major = i % 9 == 0
            val cos = kotlin.math.cos(a).toFloat(); val sin = kotlin.math.sin(a).toFloat()
            val rr = if (major) r1 - sw * 0.25f else r1
            drawLine(c.text.copy(alpha = if (major) 0.22f else 0.09f), Offset(center.x + cos * rr, center.y + sin * rr), Offset(center.x + cos * r0, center.y + sin * r0), strokeWidth = 1.dp.toPx())
        }
        drawArc(c.text.copy(alpha = 0.07f), 135f, 270f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        if (value != null) {
            val sweep = 270f * value.coerceIn(0, 100) / 100f * anim.value
            val brush = Brush.sweepGradient(0f to colorEnd, 0.75f to color, 1f to color, center = center)
            rotate(135f) {
                if (glow) drawArc(color.copy(alpha = 0.08f), 0f, sweep, false, tl, sz, style = Stroke(sw * 3f, cap = StrokeCap.Round))
                drawArc(brush, 0f, sweep, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
            }
            if (glow && sweep > 1f) {
                val a = Math.toRadians(135.0 + sweep)
                val rad = sz.width / 2
                val tip = Offset(center.x + kotlin.math.cos(a).toFloat() * rad, center.y + kotlin.math.sin(a).toFloat() * rad)
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f), Color.Transparent), center = tip, radius = sw * 2.2f), sw * 2.2f, tip)
                drawCircle(c.text, sw * 0.22f, tip)
            }
        }
    }
}

/** Diverging contribution bar with rounded ends; positive = better (signal colour), negative = soft red. */
@Composable
fun ZBar(z: Double, color: Color, modifier: Modifier) {
    val c = Kinetic.colors
    Canvas(modifier) {
        val mid = size.width / 2; val h = size.height * 0.34f; val top = (size.height - h) / 2
        drawRoundRect(c.text.copy(alpha = 0.06f), Offset(0f, top), Size(size.width, h), CornerRadius(h / 2))
        val w = (z.coerceIn(-3.0, 3.0) / 3.0 * mid).toFloat()
        if (kotlin.math.abs(w) > 0.5f) drawRoundRect(if (z < 0) c.bad else color, Offset(if (w < 0) mid + w else mid, top), Size(kotlin.math.abs(w), h), CornerRadius(h / 2))
        drawRect(c.textDim, Offset(mid - 0.5.dp.toPx(), top - 3.dp.toPx()), Size(1.dp.toPx(), h + 6.dp.toPx()))
    }
}

/** Number that counts up smoothly when it first appears or changes. */
@Composable
fun AnimatedNumber(value: Int, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val reduced = Kinetic.reducedMotion
    val anim = remember { Animatable(if (reduced) value.toFloat() else 0f) }
    LaunchedEffect(value) { if (reduced) anim.snapTo(value.toFloat()) else anim.animateTo(value.toFloat(), tween(850, easing = Motion.Emphasized)) }
    Text(anim.value.toInt().toString(), style = style, color = color, modifier = modifier)
}

/**
 * Staggered entrance: fades and floats a section up 10 dp, [index] × 35 ms after first composition.
 * Runs once per screen visit; skipped when animations are off.
 */
fun Modifier.reveal(index: Int): Modifier = composed {
    val reduced = Kinetic.reducedMotion
    // Saved across tab switches / back navigation so a revisit shows content at once instead of replaying.
    var shown by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(reduced) }
    val a = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!shown) {
            delay(35L * index.coerceAtMost(6)) // whole cascade ≤ ~210 ms
            a.animateTo(1f, tween(320, easing = Motion.Emphasized))
            shown = true
        }
    }
    graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 10.dp.toPx() }
}

/**
 * Floating confirmation with an undo action. Shows while [message] is non-null and calls [onTimeout] after
 * [millis]. Place it inside a Box, aligned to the bottom.
 */
@Composable
fun UndoBar(message: String?, onUndo: () -> Unit, onTimeout: () -> Unit, modifier: Modifier = Modifier, millis: Long = 6_000) {
    val c = Kinetic.colors
    var last by remember { mutableStateOf(message ?: "") }
    if (message != null) last = message
    LaunchedEffect(message) { if (message != null) { delay(millis); onTimeout() } }
    AnimatedVisibility(message != null, modifier, enter = fadeIn(tween(Motion.FAST)) + slideInVertically(tween(Motion.BASE, easing = Motion.Emphasized)) { it / 2 },
        exit = fadeOut(tween(Motion.FAST)) + slideOutVertically(tween(Motion.FAST)) { it / 2 }) {
        Row(
            Modifier.padding(horizontal = Space.gutter).shadow(24.dp, Radius.pill).clip(Radius.pill).background(c.surfaceHigh).border(1.dp, c.lineStrong, Radius.pill)
                .padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(last, style = KineticType.label, color = c.text)
            Spacer(Modifier.width(Space.l))
            Text("Undo", style = KineticType.label, color = c.accent, modifier = Modifier.clip(Radius.pill).pressable(onUndo, "Undo").padding(horizontal = 14.dp, vertical = 10.dp))
        }
    }
}

/** Thin divider. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Kinetic.colors.line))
}

/** Round icon badge used in lists and the guide. */
@Composable
fun IconBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(modifier.size(size).clip(Radius.pill).background(color.copy(alpha = 0.12f)).border(1.dp, color.copy(alpha = 0.25f), Radius.pill), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = color, modifier = Modifier.size(size * 0.5f))
    }
}

