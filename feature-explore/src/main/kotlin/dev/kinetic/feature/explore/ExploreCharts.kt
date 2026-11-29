package dev.kinetic.feature.explore

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kinetic.designsystem.Kinetic
import kotlin.math.abs

/** Diverging colour for a correlation: rose for negative, mint for positive, faded by strength. */
@Composable
fun rhoColor(rho: Double, clear: Boolean): Color {
    val c = Kinetic.colors
    val base = if (rho >= 0) c.recovery else c.heart
    val a = (0.15f + 0.85f * abs(rho).toFloat().coerceAtMost(1f)) * if (clear) 1f else 0.45f
    return base.copy(alpha = a)
}

/** Scatter of (x, y) with tercile means drawn as soft bands. Points are dimmed to keep the trend readable. */
@Composable
fun Scatter(points: List<Pair<Double, Double>>, color: Color, lowMean: Double?, highMean: Double?, modifier: Modifier = Modifier, height: Dp = 220.dp, desc: String) {
    val c = Kinetic.colors
    Canvas(modifier.fillMaxWidth().height(height).semantics { contentDescription = desc }) {
        if (points.size < 2) return@Canvas
        val xs = points.map { it.first }; val ys = points.map { it.second } + listOfNotNull(lowMean, highMean)
        val x0 = xs.min(); val x1 = xs.max().let { if (it == x0) x0 + 1 else it }
        val y0 = ys.min(); val y1 = ys.max().let { if (it == y0) y0 + 1 else it }
        val pad = 10.dp.toPx()
        fun px(x: Double) = (pad + (x - x0) / (x1 - x0) * (size.width - 2 * pad)).toFloat()
        fun py(y: Double) = (size.height - pad - (y - y0) / (y1 - y0) * (size.height - 2 * pad)).toFloat()
        for (k in 0..3) { val gy = size.height * k / 3f; drawLine(c.line, Offset(0f, gy), Offset(size.width, gy), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 8f))) }
        val sorted = xs.sorted(); val t1 = sorted[sorted.size / 3]; val t2 = sorted[sorted.size * 2 / 3]
        lowMean?.let { drawLine(c.textDim, Offset(px(x0), py(it)), Offset(px(t1), py(it)), 3.dp.toPx(), cap = StrokeCap.Round) }
        highMean?.let { drawLine(color, Offset(px(t2), py(it)), Offset(px(x1), py(it)), 3.dp.toPx(), cap = StrokeCap.Round) }
        points.forEach { (x, y) -> drawCircle(color.copy(alpha = 0.55f), 4.dp.toPx(), Offset(px(x), py(y))) }
    }
}

/** Bars for a lag profile (ρ at lag 0…7), centred on zero. */
@Composable
fun LagBars(rhos: List<Double?>, selected: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    val c = Kinetic.colors
    val pos = c.recovery; val neg = c.heart
    Canvas(modifier.fillMaxWidth().height(110.dp).pointerInput(rhos) {
        detectTapGestures { o -> onPick((o.x / size.width * rhos.size).toInt().coerceIn(0, rhos.lastIndex)) }
    }.semantics { contentDescription = "Correlation by lag in days" }) {
        val w = size.width / rhos.size; val mid = size.height / 2
        drawLine(c.lineStrong, Offset(0f, mid), Offset(size.width, mid), 1f)
        rhos.forEachIndexed { i, r ->
            val bw = w * 0.56f; val x = i * w + (w - bw) / 2
            if (r == null) { drawCircle(c.textFaint, 2.dp.toPx(), Offset(x + bw / 2, mid)); return@forEachIndexed }
            val h = (abs(r) * mid * 0.95).toFloat().coerceAtLeast(2f)
            val col = (if (r >= 0) pos else neg).copy(alpha = if (i == selected) 1f else 0.45f)
            drawRoundRect(col, Offset(x, if (r >= 0) mid - h else mid), Size(bw, h), CornerRadius(bw / 3))
        }
    }
}

/** Seven weekday bars (Mon–Sun); null = not enough data. */
@Composable
fun WeekdayBars(values: List<Double?>, color: Color, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    Canvas(modifier.fillMaxWidth().height(96.dp).semantics { contentDescription = "Average by weekday" }) {
        val present = values.filterNotNull(); if (present.isEmpty()) return@Canvas
        val lo = present.min(); val hi = present.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        val w = size.width / 7
        values.forEachIndexed { i, v ->
            val bw = w * 0.5f; val x = i * w + (w - bw) / 2
            drawRoundRect(c.surfaceHigh, Offset(x, 0f), Size(bw, size.height), CornerRadius(bw / 2))
            v?.let { val h = (size.height * (0.25 + 0.75 * (it - lo) / span)).toFloat(); drawRoundRect(color, Offset(x, size.height - h), Size(bw, h), CornerRadius(bw / 2)) }
        }
    }
}

/** Daily load bars with the 7-day (bright) and 28-day (dim) rolling means. */
@Composable
fun LoadChart(load: List<Double?>, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    Canvas(modifier.fillMaxWidth().height(130.dp).semantics { contentDescription = "Daily training load with 7 and 28 day averages" }) {
        val v = load.takeLast(56); if (v.none { it != null }) return@Canvas
        val hi = (v.filterNotNull().maxOrNull() ?: 1.0).coerceAtLeast(1.0)
        val w = size.width / v.size
        v.forEachIndexed { i, x -> x?.takeIf { it > 0 }?.let { val h = (it / hi * size.height * 0.92).toFloat(); drawRoundRect(c.strain.copy(alpha = 0.45f), Offset(i * w + w * 0.2f, size.height - h), Size(w * 0.6f, h), CornerRadius(w * 0.3f)) } }
        fun roll(n: Int) = v.indices.map { i -> load.subList(0, load.size - v.size + i + 1).takeLast(n).filterNotNull().takeIf { it.size >= n / 2 }?.average() }
        listOf(roll(28) to c.textDim, roll(7) to c.strain).forEach { (line, col) ->
            var prev: Offset? = null
            line.forEachIndexed { i, y -> if (y == null) { prev = null; return@forEachIndexed }; val p = Offset(i * w + w / 2, (size.height - y / hi * size.height * 0.92).toFloat()); prev?.let { drawLine(col, it, p, 2.dp.toPx(), cap = StrokeCap.Round) }; prev = p }
        }
    }
}
