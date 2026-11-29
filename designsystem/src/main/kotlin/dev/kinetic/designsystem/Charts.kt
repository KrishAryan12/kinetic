package dev.kinetic.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/** Smooth path through points (horizontal-tangent cubic: no overshoot, no fake peaks). */
private fun smooth(pts: List<Offset>): Path = Path().apply {
    if (pts.isEmpty()) return@apply
    moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size) {
        val a = pts[i - 1]; val b = pts[i]; val mx = (a.x + b.x) / 2
        cubicTo(mx, a.y, mx, b.y, b.x, b.y)
    }
}

/** Splits values into runs of consecutive non-null points (missing data breaks the line). */
private fun <T> runs(values: List<T?>): List<List<Pair<Int, T>>> {
    val out = mutableListOf<MutableList<Pair<Int, T>>>()
    var cur: MutableList<Pair<Int, T>>? = null
    values.forEachIndexed { i, v -> if (v == null) cur = null else (cur ?: mutableListOf<Pair<Int, T>>().also { out += it; cur = it }).add(i to v) }
    return out
}

private fun DrawScope.areaUnder(path: Path, first: Offset, last: Offset, color: Color) {
    val area = Path().apply { addPath(path); lineTo(last.x, size.height); lineTo(first.x, size.height); close() }
    drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0f))))
}

/** Small smooth line with a soft fill; gaps for missing days. */
@Composable
fun Sparkline(values: List<Double?>, color: Color, modifier: Modifier, stroke: Dp = 2.dp) {
    Canvas(modifier) {
        val present = values.filterNotNull(); if (present.isEmpty()) return@Canvas
        val lo = present.min(); val hi = present.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        val dx = if (values.size > 1) size.width / (values.size - 1) else 0f
        fun y(v: Double) = size.height * 0.88f - ((v - lo) / span).toFloat() * size.height * 0.76f
        runs(values).forEach { run ->
            val pts = run.map { (i, v) -> Offset(i * dx, y(v)) }
            val p = smooth(pts)
            if (pts.size > 1) areaUnder(p, pts.first(), pts.last(), color)
            drawPath(p, color, style = Stroke(stroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        values.lastOrNull()?.let { val pt = Offset((values.size - 1) * dx, y(it)); drawCircle(color.copy(alpha = 0.25f), 5.dp.toPx(), pt); drawCircle(color, 2.5.dp.toPx(), pt) }
    }
}

data class SeriesPoint(val x: Long, val y: Double?)
data class Band(val lo: Double, val hi: Double)

/**
 * Daily series chart. Gestures in ONE handler so nothing fights:
 *  - horizontal drag = scrub (haptic tick per day with data), vertical drag is left to the page scroll;
 *  - two fingers = pinch zoom (1×–6×) and pan.
 * Line draws in on first show. Missing days break the line; bars mode leaves an empty slot.
 */
@Composable
fun TimeSeriesChart(
    points: List<SeriesPoint>,
    color: Color,
    band: Band?,
    label: (SeriesPoint) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 220.dp,
    bars: Boolean = false,
) {
    val c = Kinetic.colors
    val haptics = LocalHapticFeedback.current
    val slop = LocalViewConfiguration.current.touchSlop
    val reduced = Kinetic.reducedMotion
    var scrub by remember(points) { mutableStateOf<Int?>(null) }
    var zoom by remember(points) { mutableFloatStateOf(1f) }
    var pan by remember(points) { mutableFloatStateOf(0f) } // 0 = latest at right, 1 = oldest at left
    val reveal = remember(points.size) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(points.size) { if (!reduced) reveal.animateTo(1f, tween(Motion.SLOW + 200, easing = Motion.Emphasized)) }
    fun visible() = (points.size / zoom).coerceAtLeast(2f)
    fun start() = (points.size - visible()) * (1f - pan)
    val present = points.mapNotNull { it.y }
    val readout = scrub?.let { points.getOrNull(it) }?.let(label) ?: points.lastOrNull { it.y != null }?.let(label) ?: "No data in range"

    Column(modifier) {
        Text(readout, style = KineticType.label, color = if (scrub != null) c.text else c.textDim, modifier = Modifier.padding(bottom = Space.s))
        if (present.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(height)) { Text("No readings in this range. Missing data is never drawn as zero.", style = KineticType.figure, color = c.textFaint) }
            return@Column
        }
        Canvas(
            Modifier.fillMaxWidth().height(height)
                .semantics { contentDescription = "Chart. $readout" }
                .pointerInput(points) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var mode = 0 // 0 undecided, 1 scrub, 2 zoom, -1 let parent scroll
                        fun idx(x: Float) = (start() + x / size.width * (visible() - 1)).roundToInt().coerceIn(0, points.lastIndex)
                        var last = -1
                        while (true) {
                            val ev = awaitPointerEvent()
                            val active = ev.changes.filter { it.pressed }
                            if (active.isEmpty()) break
                            if (active.size >= 2) {
                                mode = 2; scrub = null
                                zoom = (zoom * ev.calculateZoom()).coerceIn(1f, 6f)
                                val hidden = points.size - visible()
                                if (hidden > 0f) pan = (pan + ev.calculatePan().x / size.width * visible() / hidden).coerceIn(0f, 1f)
                                ev.changes.forEach { it.consume() }
                                continue
                            }
                            if (mode == 2 || mode == -1) continue
                            val ch = active.first(); val d = ch.position - down.position
                            if (mode == 0) {
                                if (abs(d.x) > slop && abs(d.x) > abs(d.y)) mode = 1
                                else if (abs(d.y) > slop) { mode = -1; continue }
                            }
                            if (mode == 1) {
                                val i = idx(ch.position.x)
                                if (i != last) { last = i; scrub = i; if (points[i].y != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }
                                ch.consume()
                            }
                        }
                        scrub = null
                    }
                }
        ) {
            val st = start()
            val dx = size.width / (visible() - 1).coerceAtLeast(1f)
            fun x(i: Int) = (i - st) * dx
            var lo = present.min(); var hi = present.max()
            band?.let { lo = minOf(lo, it.lo); hi = maxOf(hi, it.hi) }
            if (bars) lo = minOf(lo, 0.0)
            val pad = (hi - lo).takeIf { it > 0 }?.times(0.14) ?: 1.0; hi += pad; if (!bars) lo -= pad
            fun y(v: Double) = (size.height - (v - lo) / (hi - lo) * size.height).toFloat()
            // Subtle guides
            for (k in 1..3) { val gy = size.height * k / 4f; drawLine(c.line, Offset(0f, gy), Offset(size.width, gy), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 8f))) }
            band?.let {
                drawRoundRect(color.copy(alpha = 0.10f), Offset(0f, y(it.hi)), Size(size.width, y(it.lo) - y(it.hi)), CornerRadius(8.dp.toPx()))
            }
            clipRect(right = size.width * reveal.value) {
                if (bars) {
                    val bw = (dx * 0.58f).coerceIn(3f, 28.dp.toPx())
                    points.forEachIndexed { i, p ->
                        p.y?.let { v ->
                            val sel = scrub == null || scrub == i
                            drawRoundRect(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.55f)), startY = y(v), endY = size.height),
                                Offset(x(i) - bw / 2, y(v)), Size(bw, size.height - y(v)), CornerRadius(bw / 2), alpha = if (sel) 1f else 0.35f)
                        }
                    }
                } else {
                    runs(points.map { it.y }).forEach { run ->
                        val pts = run.map { (i, v) -> Offset(x(i), y(v)) }
                        val path = smooth(pts)
                        if (pts.size > 1) areaUnder(path, pts.first(), pts.last(), color)
                        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        if (pts.size == 1) drawCircle(color, 3.dp.toPx(), pts[0])
                    }
                }
            }
            scrub?.let { i ->
                drawLine(c.text.copy(alpha = 0.5f), Offset(x(i), 0f), Offset(x(i), size.height), 1.dp.toPx())
                points[i].y?.let { val pt = Offset(x(i), y(it)); drawCircle(color.copy(alpha = 0.25f), 9.dp.toPx(), pt); drawCircle(c.text, 4.dp.toPx(), pt) }
            }
        }
    }
}

enum class HypnoStage(val row: Int) { AWAKE(0), REM(1), LIGHT(2), DEEP(3) }
data class HypnoSpan(val startMs: Long, val endMs: Long, val stage: HypnoStage)

/** Hypnogram with rounded stage blocks and soft connectors. */
@Composable
fun Hypnogram(spans: List<HypnoSpan>, modifier: Modifier) {
    val c = Kinetic.colors
    if (spans.isEmpty()) return
    val t0 = spans.minOf { it.startMs }; val t1 = spans.maxOf { it.endMs }
    Canvas(modifier.semantics { contentDescription = "Sleep stages chart" }) {
        val rowH = size.height / 4
        fun x(t: Long) = ((t - t0).toDouble() / (t1 - t0) * size.width).toFloat()
        var prev: HypnoSpan? = null
        spans.sortedBy { it.startMs }.forEach { s ->
            val col = when (s.stage) { HypnoStage.AWAKE -> c.stageAwake; HypnoStage.REM -> c.stageRem; HypnoStage.LIGHT -> c.stageLight; HypnoStage.DEEP -> c.stageDeep }
            val h = rowH * 0.62f; val top = rowH * s.stage.row + (rowH - h) / 2
            prev?.let { p ->
                drawLine(c.lineStrong, Offset(x(s.startMs), rowH * p.stage.row + rowH / 2), Offset(x(s.startMs), rowH * s.stage.row + rowH / 2), 1.5.dp.toPx(), cap = StrokeCap.Round)
            }
            drawRoundRect(col, Offset(x(s.startMs), top), Size((x(s.endMs) - x(s.startMs)).coerceAtLeast(2f), h), CornerRadius(h / 2))
            prev = s
        }
    }
}

data class LaneSpan(val startMs: Long, val endMs: Long, val color: Color, val hollow: Boolean = false)

/** One trace lane: rounded pills on a shared axis, soft track, "now" as a dot on a faint line. */
@Composable
fun TraceLane(spans: List<LaneSpan>, fromMs: Long, toMs: Long, nowMs: Long?, modifier: Modifier) {
    val c = Kinetic.colors
    Canvas(modifier) {
        val h = size.height * 0.64f; val top = (size.height - h) / 2
        fun x(t: Long) = ((t - fromMs).toDouble() / (toMs - fromMs) * size.width).toFloat().coerceIn(0f, size.width)
        drawRoundRect(c.line.copy(alpha = 0.05f), Offset(0f, top), Size(size.width, h), CornerRadius(h / 2))
        spans.forEach { s ->
            val a = x(s.startMs); val w = (x(s.endMs) - a).coerceAtLeast(h)
            if (s.hollow) drawRoundRect(s.color, Offset(a, top), Size(w, h), CornerRadius(h / 2), style = Stroke(1.5.dp.toPx()))
            else drawRoundRect(Brush.horizontalGradient(listOf(s.color.copy(alpha = 0.75f), s.color), startX = a, endX = a + w), Offset(a, top), Size(w, h), CornerRadius(h / 2))
        }
        nowMs?.takeIf { it in fromMs..toMs }?.let { drawLine(c.text.copy(alpha = 0.35f), Offset(x(it), 0f), Offset(x(it), size.height), 1.dp.toPx()) }
    }
}

/** Heart rate over a time axis: smooth line with soft fill; gaps > [gapMs] break it (band not worn). */
@Composable
fun HrStrip(points: List<Pair<Long, Double>>, fromMs: Long, toMs: Long, color: Color, modifier: Modifier, gapMs: Long = 15 * 60_000L, nowMs: Long? = null) {
    val c = Kinetic.colors
    // Downsample to ~1 point per 5 minutes for a calm line.
    val pts = remember(points) {
        points.groupBy { it.first / 300_000L }.map { (k, v) -> k * 300_000L + 150_000L to v.sumOf { it.second } / v.size }.sortedBy { it.first }
    }
    Canvas(modifier.semantics { contentDescription = "Heart rate across the day" }) {
        if (pts.size < 2) return@Canvas
        val lo = pts.minOf { it.second } - 6; val hi = pts.maxOf { it.second } + 6
        fun x(t: Long) = ((t - fromMs).toDouble() / (toMs - fromMs) * size.width).toFloat()
        fun y(v: Double) = (size.height - (v - lo) / (hi - lo) * size.height).toFloat()
        val segments = mutableListOf(mutableListOf(pts[0]))
        for (i in 1 until pts.size) if (pts[i].first - pts[i - 1].first > gapMs) segments += mutableListOf(pts[i]) else segments.last() += pts[i]
        segments.forEach { seg ->
            val o = seg.map { Offset(x(it.first), y(it.second)) }
            val path = smooth(o)
            if (o.size > 1) areaUnder(path, o.first(), o.last(), color)
            drawPath(path, color, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        nowMs?.takeIf { it in fromMs..toMs }?.let { drawLine(c.text.copy(alpha = 0.35f), Offset(x(it), 0f), Offset(x(it), size.height), 1.dp.toPx()) }
    }
}
