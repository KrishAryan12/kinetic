package dev.kinetic.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** "just now", "4 min ago", "2 h 5 min ago". */
fun ageText(ms: Long): String {
    val m = (ms / 60_000).toInt()
    return when { m < 1 -> "just now"; m < 60 -> "$m min ago"; else -> "${m / 60} h ${m % 60} min ago" }
}

/** Heart-rate trace with a dotted resting line; gaps over 10 minutes stay gaps. */
@Composable
fun HrTrace(points: List<Pair<Long, Double>>, fromMs: Long, toMs: Long, rest: Double?, modifier: Modifier) {
    val c = Kinetic.colors
    Canvas(modifier) {
        if (points.isEmpty()) {
            drawLine(c.line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 8f)))
            return@Canvas
        }
        val vs = points.map { it.second } + listOfNotNull(rest)
        val lo = vs.min() - 4; val hi = vs.max() + 4
        fun x(t: Long) = ((t - fromMs).toFloat() / (toMs - fromMs)) * size.width
        fun y(v: Double) = (size.height - ((v - lo) / (hi - lo)) * size.height).toFloat()
        rest?.let { r -> drawLine(c.textFaint.copy(alpha = 0.5f), Offset(0f, y(r)), Offset(size.width, y(r)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 6f))) }
        val line = Path(); val fill = Path()
        var open = false; var lastT = 0L; var startX = 0f
        points.forEach { (t, v) ->
            if (!open || t - lastT > 10 * 60_000L) {
                if (open) { fill.lineTo(x(lastT), size.height); fill.lineTo(startX, size.height); fill.close() }
                line.moveTo(x(t), y(v)); fill.moveTo(x(t), y(v)); startX = x(t); open = true
            } else { line.lineTo(x(t), y(v)); fill.lineTo(x(t), y(v)) }
            lastT = t
        }
        fill.lineTo(x(lastT), size.height); fill.lineTo(startX, size.height); fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.18f), Color.Transparent)))
        drawPath(line, c.accent, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val (lt, lv) = points.last()
        drawCircle(c.accentHi, 3.dp.toPx(), Offset(x(lt), y(lv)))
    }
}
