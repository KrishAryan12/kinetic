package dev.kinetic.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Small line; null = missing: the line breaks and a faint tick marks the gap. */
@Composable
fun Sparkline(values: List<Double?>, color: Color, modifier: Modifier, stroke: Dp = 1.5.dp) {
    val gap = Kinetic.colors.lineStrong
    Canvas(modifier) {
        val present = values.filterNotNull(); if (present.isEmpty()) return@Canvas
        val lo = present.min(); val hi = present.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        val dx = if (values.size > 1) size.width / (values.size - 1) else 0f
        fun y(v: Double) = (size.height * 0.9f - ((v - lo) / span).toFloat() * size.height * 0.8f)
        var path: Path? = null
        fun flush() { path?.let { drawPath(it, color, style = Stroke(stroke.toPx(), cap = StrokeCap.Round)) }; path = null }
        values.forEachIndexed { i, v ->
            val x = i * dx
            if (v == null) { flush(); drawLine(gap, Offset(x, size.height * 0.45f), Offset(x, size.height * 0.55f), 1.dp.toPx()) }
            else path = (path ?: Path().also { it.moveTo(x, y(v)) }).apply { lineTo(x, y(v)) }
        }
        flush()
        values.lastOrNull()?.let { drawCircle(color, 2.5.dp.toPx(), Offset((values.size - 1) * dx, y(it))) }
    }
}

data class SeriesPoint(val x: Long, val y: Double?)
data class Band(val lo: Double, val hi: Double)

/**
 * Daily time series: baseline band, gaps for missing days, scrub with a haptic tick per point, pinch to zoom
 * (1×–6×) and pan. [label] formats the scrubbed point for the readout and for TalkBack.
 */
@Composable
fun TimeSeriesChart(
    points: List<SeriesPoint>,
    color: Color,
    band: Band?,
    label: (SeriesPoint) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    bars: Boolean = false,
) {
    val c = Kinetic.colors
    val haptics = LocalHapticFeedback.current
    var scrub by remember(points) { mutableStateOf<Int?>(null) }
    var zoom by remember(points) { mutableFloatStateOf(1f) }
    var pan by remember(points) { mutableFloatStateOf(0f) } // 0 = latest at right edge, 1 = oldest at left edge
    fun visible() = (points.size / zoom).coerceAtLeast(2f)
    fun start() = (points.size - visible()) * (1f - pan)
    val present = points.mapNotNull { it.y }
    val readout = scrub?.let { points.getOrNull(it) }?.let(label) ?: points.lastOrNull { it.y != null }?.let(label) ?: "no data in range"
    Column(modifier) {
        Text(readout, style = KineticType.figure, color = if (scrub != null) c.text else c.textDim)
        if (present.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(height)) { Text("No readings in this range. Missing data is not drawn as zero.", style = KineticType.figure, color = c.textFaint) }
            return@Column
        }
        Canvas(
            Modifier.fillMaxWidth().height(height)
                .semantics { contentDescription = "Chart. Latest: $readout" }
                .pointerInput(points) {
                    detectTransformGestures { _, panChange, z, _ ->
                        zoom = (zoom * z).coerceIn(1f, 6f)
                        val hidden = points.size - visible()
                        if (hidden > 0f) pan = (pan + panChange.x / size.width * visible() / hidden).coerceIn(0f, 1f)
                    }
                }
                .pointerInput(points) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        fun idx(x: Float) = (start() + x / size.width * (visible() - 1)).roundToInt().coerceIn(0, points.lastIndex)
                        var last = idx(down.position.x); scrub = last; haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.size > 1 || ev.calculateZoom() != 1f) { scrub = null; break }
                            val ch = ev.changes.first()
                            if (!ch.pressed) break
                            val i = idx(ch.position.x)
                            if (i != last) { last = i; scrub = i; if (points[i].y != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }
                            if (ch.positionChange() != Offset.Zero) ch.consume()
                        }
                    }
                }
        ) {
            val start = start()
            val dx = size.width / (visible() - 1).coerceAtLeast(1f)
            fun x(i: Int) = (i - start) * dx
            var lo = present.min(); var hi = present.max()
            band?.let { lo = minOf(lo, it.lo); hi = maxOf(hi, it.hi) }
            val pad = (hi - lo).takeIf { it > 0 }?.times(0.12) ?: 1.0; lo -= pad; hi += pad
            fun y(v: Double) = (size.height - (v - lo) / (hi - lo) * size.height).toFloat()
            // Gridlines
            for (k in 0..3) { val gy = size.height * k / 3f; drawLine(c.line, Offset(0f, gy), Offset(size.width, gy), 0.5.dp.toPx()) }
            // Baseline band
            band?.let { drawRect(color.copy(alpha = 0.09f), Offset(0f, y(it.hi)), Size(size.width, y(it.lo) - y(it.hi))) }
            band?.let { val m = (it.lo + it.hi) / 2; drawLine(color.copy(alpha = 0.35f), Offset(0f, y(m)), Offset(size.width, y(m)), 1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 8f))) }
            if (bars) {
                val bw = (dx * 0.62f).coerceAtLeast(2f)
                points.forEachIndexed { i, p -> p.y?.let { v -> drawRoundRect(if (scrub == i) c.text else color, Offset(x(i) - bw / 2, y(v)), Size(bw, size.height - y(v)), CornerRadius(1.dp.toPx())) } }
            } else {
                var path: Path? = null
                points.forEachIndexed { i, p ->
                    val v = p.y
                    if (v == null) { path?.let { drawPath(it, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)) }; path = null }
                    else path = (path ?: Path().also { it.moveTo(x(i), y(v)) }).apply { lineTo(x(i), y(v)) }
                }
                path?.let { drawPath(it, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)) }
                points.forEachIndexed { i, p -> p.y?.let { drawCircle(color, 2.dp.toPx(), Offset(x(i), y(it))) } }
            }
            scrub?.let { i ->
                drawLine(c.text, Offset(x(i), 0f), Offset(x(i), size.height), 1.dp.toPx())
                points[i].y?.let { drawCircle(c.text, 4.dp.toPx(), Offset(x(i), y(it))) }
            }
        }
    }
}

enum class HypnoStage(val row: Int) { AWAKE(0), REM(1), LIGHT(2), DEEP(3) }
data class HypnoSpan(val startMs: Long, val endMs: Long, val stage: HypnoStage)

/** Hypnogram: four rows (awake/REM/light/deep), stage blocks with connecting steps. */
@Composable
fun Hypnogram(spans: List<HypnoSpan>, modifier: Modifier) {
    val c = Kinetic.colors
    if (spans.isEmpty()) return
    val t0 = spans.minOf { it.startMs }; val t1 = spans.maxOf { it.endMs }
    Canvas(modifier.semantics { contentDescription = "Sleep stages chart" }) {
        val rowH = size.height / 4
        fun x(t: Long) = ((t - t0).toDouble() / (t1 - t0) * size.width).toFloat()
        for (r in 0..3) drawLine(c.line, Offset(0f, rowH * r + rowH / 2), Offset(size.width, rowH * r + rowH / 2), 0.5.dp.toPx())
        var prev: HypnoSpan? = null
        spans.sortedBy { it.startMs }.forEach { s ->
            val col = when (s.stage) { HypnoStage.AWAKE -> c.stageAwake; HypnoStage.REM -> c.stageRem; HypnoStage.LIGHT -> c.stageLight; HypnoStage.DEEP -> c.stageDeep }
            val top = rowH * s.stage.row + rowH * 0.15f
            drawRoundRect(col, Offset(x(s.startMs), top), Size((x(s.endMs) - x(s.startMs)).coerceAtLeast(1.5f), rowH * 0.7f), CornerRadius(1.5.dp.toPx()))
            prev?.let { p ->
                drawLine(c.lineStrong, Offset(x(s.startMs), rowH * p.stage.row + rowH / 2), Offset(x(s.startMs), rowH * s.stage.row + rowH / 2), 1.dp.toPx())
            }
            prev = s
        }
    }
}

data class LaneSpan(val startMs: Long, val endMs: Long, val color: Color, val hollow: Boolean = false)

/** One trace lane on a shared time axis, with optional "now" cursor. */
@Composable
fun TraceLane(spans: List<LaneSpan>, fromMs: Long, toMs: Long, nowMs: Long?, modifier: Modifier) {
    val c = Kinetic.colors
    Canvas(modifier) {
        fun x(t: Long) = ((t - fromMs).toDouble() / (toMs - fromMs) * size.width).toFloat().coerceIn(0f, size.width)
        for (h in 0..4) drawLine(c.line, Offset(size.width * h / 4f, 0f), Offset(size.width * h / 4f, size.height), 0.5.dp.toPx())
        spans.forEach { s ->
            val a = x(s.startMs); val w = (x(s.endMs) - a).coerceAtLeast(3f)
            if (s.hollow) drawRoundRect(s.color, Offset(a, size.height * 0.2f), Size(w, size.height * 0.6f), CornerRadius(2.dp.toPx()), style = Stroke(1.dp.toPx()))
            else drawRoundRect(s.color, Offset(a, size.height * 0.2f), Size(w, size.height * 0.6f), CornerRadius(2.dp.toPx()))
        }
        nowMs?.takeIf { it in fromMs..toMs }?.let { drawLine(c.text, Offset(x(it), 0f), Offset(x(it), size.height), 1.dp.toPx()) }
    }
}

/** Heart-rate strip over a time axis; gaps longer than [gapMs] break the line (band not worn). */
@Composable
fun HrStrip(points: List<Pair<Long, Double>>, fromMs: Long, toMs: Long, color: Color, modifier: Modifier, gapMs: Long = 15 * 60_000L) {
    val c = Kinetic.colors
    Canvas(modifier.semantics { contentDescription = "Heart rate across the day" }) {
        for (h in 0..4) drawLine(c.line, Offset(size.width * h / 4f, 0f), Offset(size.width * h / 4f, size.height), 0.5.dp.toPx())
        if (points.size < 2) return@Canvas
        val lo = points.minOf { it.second } - 5; val hi = points.maxOf { it.second } + 5
        fun x(t: Long) = ((t - fromMs).toDouble() / (toMs - fromMs) * size.width).toFloat()
        fun y(v: Double) = (size.height - (v - lo) / (hi - lo) * size.height).toFloat()
        var path = Path().also { it.moveTo(x(points[0].first), y(points[0].second)) }
        for (i in 1 until points.size) {
            val (t, v) = points[i]
            if (t - points[i - 1].first > gapMs) { drawPath(path, color, style = Stroke(1.2.dp.toPx())); path = Path().also { it.moveTo(x(t), y(v)) } }
            else path.lineTo(x(t), y(v))
        }
        drawPath(path, color, style = Stroke(1.2.dp.toPx()))
    }
}
