package dev.kinetic.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** A labelled point on the route (kilometre markers), in route metres. */
data class RouteMark(val x: Float, val y: Float, val label: String)

/**
 * The shape of a route, drawn on the phone without map tiles (so where you went never leaves it).
 * [xs]/[ys] are metres east/north; [colors] has one colour per vertex; [segStart] marks vertices after a pause.
 */
class RouteData(val xs: FloatArray, val ys: FloatArray, val segStart: BooleanArray, val colors: List<Color>) {
    val minX = xs.minOrNull() ?: 0f; val maxX = xs.maxOrNull() ?: 0f
    val minY = ys.minOrNull() ?: 0f; val maxY = ys.maxOrNull() ?: 0f
}

object RouteRamp {
    /** Slow → fast: dusk blue through sand to rose. Muted to sit with the rest of Kinetic. */
    val pace = listOf(Color(0xFF5C6383), Color(0xFF9AA0BE), Color(0xFFE6CF9F), Color(0xFFF2D9A6), Color(0xFFD9867B))
    /** Low → high. */
    val elevation = listOf(Color(0xFF4E7468), Color(0xFF8FB39C), Color(0xFFE6CF9F), Color(0xFFC9A27E), Color(0xFFF6F2EA))
    /** Heart-rate zones 1–5. */
    val heart = listOf(Color(0xFF7D86A6), Color(0xFFA9C4AE), Color(0xFFE6CF9F), Color(0xFFD9A46B), Color(0xFFD06A64))

    fun at(ramp: List<Color>, t: Float): Color {
        val x = t.coerceIn(0f, 1f) * (ramp.size - 1)
        val i = min(x.toInt(), ramp.size - 2)
        return lerp(ramp[i], ramp[i + 1], x - i)
    }
}

/**
 * Draws [route] fitted to the canvas. With [animate] the line draws itself on; with [live] the last point pulses.
 * [dim] greys out everything (e.g. while paused).
 */
@Composable
fun RouteCanvas(
    route: RouteData?,
    modifier: Modifier,
    marks: List<RouteMark> = emptyList(),
    animate: Boolean = true,
    live: Boolean = false,
    dim: Boolean = false,
    showScale: Boolean = true,
    description: String = "Route",
) {
    val c = Kinetic.colors
    val reduced = Kinetic.reducedMotion
    val progress = remember(route?.xs?.size?.takeIf { !live }) { Animatable(if (animate && !reduced && !live) 0f else 1f) }
    LaunchedEffect(progress) { if (progress.value < 1f) progress.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
    // Only a live route ticks every frame; a finished one is drawn once.
    val pulse = if (!live) null else rememberInfiniteTransition(label = "pulse").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "p")
    val text = rememberTextMeasurer()

    Canvas(modifier.semantics { contentDescription = description }) {
        drawGrid(c.line)
        if (route == null || route.xs.size < 2) return@Canvas
        val pad = 28.dp.toPx()
        val w = max(route.maxX - route.minX, 30f); val h = max(route.maxY - route.minY, 30f)
        val scale = min((size.width - 2 * pad) / w, (size.height - 2 * pad) / h)
        val cx = (route.minX + route.maxX) / 2; val cy = (route.minY + route.maxY) / 2
        fun px(i: Int) = Offset(size.width / 2 + (route.xs[i] - cx) * scale, size.height / 2 - (route.ys[i] - cy) * scale)
        fun px(x: Float, y: Float) = Offset(size.width / 2 + (x - cx) * scale, size.height / 2 - (y - cy) * scale)

        val n = route.xs.size
        val upto = (progress.value * (n - 1)).toInt().coerceIn(1, n - 1)
        val alpha = if (dim) 0.45f else 1f

        // Glow underneath: one soft wide path.
        val glow = Path()
        for (i in 0..upto) { val p = px(i); if (i == 0 || route.segStart[i]) glow.moveTo(p.x, p.y) else glow.lineTo(p.x, p.y) }
        drawPath(glow, c.accent.copy(alpha = 0.10f * alpha), style = Stroke(12.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(glow, Color.Black.copy(alpha = 0.55f), style = Stroke(5.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Coloured line, segment by segment so colour follows pace/elevation/heart.
        val sw = 3.2.dp.toPx()
        for (i in 1..upto) {
            if (route.segStart[i]) continue
            drawLine(route.colors[i].copy(alpha = alpha), px(i - 1), px(i), sw, StrokeCap.Round)
        }
        // Pauses: a faint dotted hop between segments.
        for (i in 1..upto) if (route.segStart[i]) drawLine(c.textFaint.copy(alpha = 0.5f), px(i - 1), px(i), 1.dp.toPx(), StrokeCap.Round, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))

        // Kilometre markers.
        if (progress.value >= 1f) marks.forEach { m ->
            val p = px(m.x, m.y)
            drawCircle(c.base, 7.dp.toPx(), p); drawCircle(c.text.copy(alpha = 0.85f), 7.dp.toPx(), p, style = Stroke(1.dp.toPx()))
            val t = text.measure(m.label, KineticType.micro.copy(color = c.text, fontSize = androidx.compose.ui.unit.TextUnit(8f, androidx.compose.ui.unit.TextUnitType.Sp)))
            drawText(t, topLeft = Offset(p.x - t.size.width / 2f, p.y - t.size.height / 2f))
        }
        // Start (ring) and end / current position.
        val s = px(0)
        drawCircle(c.base, 6.dp.toPx(), s); drawCircle(c.ok, 6.dp.toPx(), s, style = Stroke(2.5.dp.toPx()))
        val e = px(upto)
        if (live) {
            val k = pulse?.value ?: 0f
            drawCircle(c.accent.copy(alpha = (1 - k) * 0.45f), (8 + 18 * k).dp.toPx(), e)
            drawCircle(c.base, 7.dp.toPx(), e); drawCircle(c.accentHi, 5.dp.toPx(), e)
        } else if (progress.value >= 1f) {
            drawCircle(c.base, 7.dp.toPx(), e); drawCircle(c.text, 5.dp.toPx(), e)
            drawCircle(c.base, 2.dp.toPx(), e)
        }
        if (showScale) drawScale(scale, text, c)
    }
}

private fun DrawScope.drawGrid(line: Color) {
    val step = 28.dp.toPx()
    var x = step / 2
    while (x < size.width) { var y = step / 2; while (y < size.height) { drawCircle(line, 0.9.dp.toPx(), Offset(x, y)); y += step }; x += step }
}

/** A scale bar about a quarter of the width, rounded to 1/2/5 × 10ⁿ metres, and a north tick. */
private fun DrawScope.drawScale(pxPerM: Float, text: TextMeasurer, c: KineticColors) {
    val target = size.width * 0.22f / pxPerM
    val mag = 10.0.pow(kotlin.math.floor(kotlin.math.log10(target.toDouble())))
    val nice = listOf(1.0, 2.0, 5.0, 10.0).map { it * mag }.last { it <= target * 1.0001 }.toFloat()
    val len = nice * pxPerM
    val y = size.height - 14.dp.toPx(); val x0 = 14.dp.toPx()
    drawLine(c.textDim, Offset(x0, y), Offset(x0 + len, y), 1.5.dp.toPx())
    drawLine(c.textDim, Offset(x0, y - 4.dp.toPx()), Offset(x0, y), 1.5.dp.toPx())
    drawLine(c.textDim, Offset(x0 + len, y - 4.dp.toPx()), Offset(x0 + len, y), 1.5.dp.toPx())
    val label = if (nice >= 1000) "${(nice / 1000).let { if (it % 1f == 0f) it.toInt().toString() else it.toString() }} km" else "${nice.toInt()} m"
    val t = text.measure(label, KineticType.micro.copy(color = c.textDim))
    drawText(t, topLeft = Offset(x0 + len + 6.dp.toPx(), y - t.size.height / 2f - 1.dp.toPx()))
    // North.
    val nx = size.width - 18.dp.toPx(); val ny = 22.dp.toPx()
    val arrow = Path().apply { moveTo(nx, ny - 8.dp.toPx()); lineTo(nx - 4.dp.toPx(), ny + 4.dp.toPx()); lineTo(nx, ny + 1.dp.toPx()); lineTo(nx + 4.dp.toPx(), ny + 4.dp.toPx()); close() }
    drawPath(arrow, c.textDim)
    val nt = text.measure("N", KineticType.micro.copy(color = c.textFaint))
    drawText(nt, topLeft = Offset(nx - nt.size.width / 2f, ny + 6.dp.toPx()))
}

/** A gradient legend for a ramp, e.g. slow → fast. */
@Composable
fun RampLegend(ramp: List<Color>, low: String, high: String, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    androidx.compose.foundation.layout.Row(modifier, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        androidx.compose.material3.Text(low, style = KineticType.micro, color = c.textFaint)
        Canvas(Modifier.padding(horizontal = 8.dp).weight(1f).height(4.dp)) {
            drawRoundRect(Brush.horizontalGradient(ramp), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
        }
        androidx.compose.material3.Text(high, style = KineticType.micro, color = c.textFaint)
    }
}
