package dev.kinetic.feature.today

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticColors

fun KineticColors.of(d: Domain): Color = when (d) {
    Domain.RECOVERY -> recovery; Domain.SLEEP -> sleep; Domain.STRAIN -> strain; Domain.FOOD -> food; Domain.NEUTRAL -> textDim
}

/** Line chart where null = missing: the line breaks and a hollow tick marks the gap (never drawn as zero). */
@Composable
fun Sparkline(values: List<Float?>, color: Color, modifier: Modifier, strokeWidth: Dp = 1.5.dp, showLast: Boolean = true) {
    val gapColor = Kinetic.colors.line
    Canvas(modifier) {
        val present = values.filterNotNull()
        if (present.isEmpty()) return@Canvas
        val lo = present.min(); val hi = present.max(); val span = (hi - lo).takeIf { it > 0f } ?: 1f
        val stepX = if (values.size > 1) size.width / (values.size - 1) else 0f
        fun y(v: Float) = size.height - (v - lo) / span * size.height * 0.84f - size.height * 0.08f
        var path: Path? = null
        values.forEachIndexed { i, v ->
            val x = i * stepX
            if (v == null) {
                path?.let { drawPath(it, color, style = Stroke(strokeWidth.toPx(), cap = StrokeCap.Round)) }; path = null
                drawLine(gapColor, Offset(x, size.height * 0.4f), Offset(x, size.height * 0.6f), strokeWidth = 1.dp.toPx())
            } else {
                path = (path ?: Path().also { it.moveTo(x, y(v)) }).apply { lineTo(x, y(v)) }
            }
        }
        path?.let { drawPath(it, color, style = Stroke(strokeWidth.toPx(), cap = StrokeCap.Round)) }
        if (showLast) values.lastOrNull()?.let { drawCircle(color, 2.5.dp.toPx(), Offset((values.size - 1) * stepX, y(it))) }
    }
}

/**
 * NeoPOP-style tactile surface: a slab with visible right and bottom depth edges. Pressing pushes it into the
 * page (edges collapse) with a haptic tick.
 */
@Composable
fun Slab(
    face: Color,
    modifier: Modifier = Modifier,
    depth: Dp = 6.dp,
    edge: Color = face.copy(alpha = 0.45f),
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    val d by animateDpAsState(if (pressed) 0.dp else depth, label = "slab")
    Box(
        modifier
            .padding(end = depth, bottom = depth)
            .then(if (onClick != null) Modifier.semantics { role = Role.Button }.pointerInput(onClick) {
                detectTapGestures(onPress = {
                    pressed = true; haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    tryAwaitRelease(); pressed = false
                }, onTap = { onClick() })
            } else Modifier)
    ) {
        // Depth edge drawn as an offset block behind the face.
        Box(Modifier.matchParentSize().offset(d, d).background(edge))
        Box(Modifier.offset(depth - d, depth - d).background(face).border(1.dp, Color.White.copy(alpha = 0.06f))) { content() }
    }
}

/** Diverging bar for a z-score contribution, clamped to ±2.5. Sign also shown as text. */
@Composable
fun ZBar(z: Double, color: Color, modifier: Modifier) {
    val line = Kinetic.colors.line
    val bad = Kinetic.colors.bad
    Canvas(modifier) {
        val mid = size.width / 2
        drawLine(line, Offset(mid, 0f), Offset(mid, size.height), 1.dp.toPx())
        val w = (z.coerceIn(-2.5, 2.5) / 2.5 * mid).toFloat()
        val c = if (z < 0) bad else color
        drawRect(c, topLeft = Offset(if (w < 0) mid + w else mid, size.height * 0.25f), size = androidx.compose.ui.geometry.Size(kotlin.math.abs(w), size.height * 0.5f))
    }
}

/** Arc gauge 0–100 with a soft glow under the stroke (restrained: one glow per screen). */
@Composable
fun ArcGauge(value: Int, color: Color, modifier: Modifier, track: Color = Kinetic.colors.line) {
    Canvas(modifier) {
        val sw = 10.dp.toPx()
        val inset = sw * 1.5f
        val arcSize = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2)
        val tl = Offset(inset, inset)
        drawArc(track, 135f, 270f, false, tl, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
        val sweep = 270f * value.coerceIn(0, 100) / 100f
        drawArc(color.copy(alpha = 0.18f), 135f, sweep, false, tl, arcSize, style = Stroke(sw * 2.6f, cap = StrokeCap.Round))
        drawArc(color, 135f, sweep, false, tl, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
    }
}

@Composable
fun SampleTag(modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    Box(modifier.border(1.dp, c.warn).padding(horizontal = 6.dp, vertical = 2.dp)) {
        androidx.compose.material3.Text("SAMPLE DATA", color = c.warn, style = dev.kinetic.designsystem.KineticType.label)
    }
}
