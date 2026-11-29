package dev.kinetic.designsystem

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Tactile slab (from direction A): a face with a visible depth edge to the bottom-right. Press pushes the face
 * into the edge with a haptic tick; release springs back. Only pressable things get depth.
 */
@Composable
fun Tactile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    face: Color = Kinetic.colors.press,
    edge: Color = Kinetic.colors.pressEdge,
    depth: Dp = Depth.button,
    label: String? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val reduced = Kinetic.reducedMotion
    var pressed by remember { mutableStateOf(false) }
    val d by animateDpAsState(if (pressed || !enabled) 0.dp else depth, tween(if (reduced) 0 else Motion.FAST), label = "press")
    Box(
        modifier
            .padding(end = depth, bottom = depth)
            .heightIn(min = 44.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                label?.let { contentDescription = it }
                onClick { if (enabled) onClick(); enabled }
            }
            .pointerInput(enabled, onClick) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        pressed = true; haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        tryAwaitRelease(); pressed = false
                    },
                    onTap = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onClick() },
                )
            },
    ) {
        Box(Modifier.matchParentSize().offset(depth, depth).background(edge))
        Box(Modifier.matchParentSize().offset(depth - d, depth - d).background(if (enabled) face else face.copy(alpha = 0.4f)))
        Box(Modifier.offset(depth - d, depth - d)) { content() }
    }
}

/** Primary tactile button with a text label. */
@Composable
fun TactileButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, face: Color = Kinetic.colors.press, ink: Color = Kinetic.colors.base, enabled: Boolean = true) {
    Tactile(onClick, modifier, face = face, edge = face.copy(alpha = 0.45f).compositeOver(Kinetic.colors.base), label = text, enabled = enabled) {
        Text(text.uppercase(), style = KineticType.button, color = ink, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = 14.dp))
    }
}

/** Secondary: outlined tactile with dark face. */
@Composable
fun TactileGhost(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, accent: Color = Kinetic.colors.text) {
    val c = Kinetic.colors
    Tactile(onClick, modifier, face = c.surfaceRaised, edge = accent.copy(alpha = 0.5f).compositeOver(c.base), label = text) {
        Text(text.uppercase(), style = KineticType.button, color = accent, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().border(1.dp, accent.copy(alpha = 0.35f)).padding(horizontal = Space.l, vertical = 14.dp))
    }
}

fun Color.compositeOver(bg: Color): Color {
    val a = alpha
    return Color(red * a + bg.red * (1 - a), green * a + bg.green * (1 - a), blue * a + bg.blue * (1 - a), 1f)
}

/** Flat panel: hairline structure, no depth (it is not pressable). */
@Composable
fun Panel(modifier: Modifier = Modifier, padding: Dp = Space.m, content: @Composable () -> Unit) {
    val c = Kinetic.colors
    Box(modifier.fillMaxWidth().background(c.surface).border(1.dp, c.line).padding(padding)) { content() }
}

/** Section label with a hairline running to the edge. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    val c = Kinetic.colors
    Row(modifier.fillMaxWidth().padding(top = Space.s), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = KineticType.label, color = c.textDim)
        Box(Modifier.weight(1f).padding(horizontal = Space.s).height(1.dp).background(c.line))
        trailing?.let { Text(it, style = KineticType.micro, color = c.textFaint) }
    }
}

enum class Tone { OK, WARN, BAD, NEUTRAL }

/** Status chip: word + glyph + colour (never colour alone). */
@Composable
fun Chip(text: String, tone: Tone = Tone.NEUTRAL, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    val (col, glyph) = when (tone) { Tone.OK -> c.ok to "●"; Tone.WARN -> c.warn to "▲"; Tone.BAD -> c.bad to "■"; Tone.NEUTRAL -> c.textDim to "○" }
    Text("$glyph ${text.uppercase()}", style = KineticType.label, color = col,
        modifier = modifier.border(1.dp, col.copy(alpha = 0.5f)).padding(horizontal = 6.dp, vertical = 3.dp))
}

/** A figure that may be missing. Missing renders as an em dash plus the reason, never as 0. */
@Composable
fun Figure(value: String?, unit: String = "", missingReason: String = "no data", style: androidx.compose.ui.text.TextStyle = KineticType.figureLarge, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    if (value == null) {
        Column(modifier.semantics(mergeDescendants = true) { contentDescription = "missing: $missingReason" }) {
            Text("—", style = style, color = c.textFaint)
            Text(missingReason, style = KineticType.micro, color = c.textFaint)
        }
    } else Row(modifier, verticalAlignment = Alignment.Bottom) {
        Text(value, style = style, color = c.text)
        if (unit.isNotEmpty()) Text(" $unit", style = KineticType.figure, color = c.textDim, modifier = Modifier.padding(bottom = 2.dp))
    }
}

/** Arc gauge 0–100; null = not computable (dashed track only). One soft glow under the value arc. */
@Composable
fun ArcGauge(value: Int?, color: Color, modifier: Modifier, stroke: Dp = 10.dp, glow: Boolean = true) {
    val track = Kinetic.colors.line
    Canvas(modifier) {
        val sw = stroke.toPx(); val inset = sw * 1.6f
        val sz = Size(size.width - inset * 2, size.height - inset * 2); val tl = Offset(inset, inset)
        drawArc(track, 135f, 270f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round,
            pathEffect = if (value == null) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 10f)) else null))
        if (value != null) {
            val sweep = 270f * value.coerceIn(0, 100) / 100f
            if (glow) drawArc(color.copy(alpha = 0.16f), 135f, sweep, false, tl, sz, style = Stroke(sw * 2.8f, cap = StrokeCap.Round))
            drawArc(color, 135f, sweep, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        }
    }
}

/** Diverging bar for a signed z contribution (clamped ±3). Positive = better (domain colour), negative = bad. */
@Composable
fun ZBar(z: Double, color: Color, modifier: Modifier) {
    val c = Kinetic.colors
    Canvas(modifier) {
        val mid = size.width / 2
        drawLine(c.lineStrong, Offset(mid, 0f), Offset(mid, size.height), 1.dp.toPx())
        val w = (z.coerceIn(-3.0, 3.0) / 3.0 * mid).toFloat()
        drawRect(if (z < 0) c.bad else color, Offset(if (w < 0) mid + w else mid, size.height * 0.3f), Size(kotlin.math.abs(w), size.height * 0.4f))
    }
}
