package dev.kinetic.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.sp

/**
 * The Kinetic mark, the same drawing as the launcher icon: an open champagne ring (the recovery gauge) with a single
 * heartbeat crossing it.
 */
@Composable
fun BrandMark(modifier: Modifier, progress: Float = 1f) {
    val c = Kinetic.colors
    Canvas(modifier) {
        val s = size.minDimension
        val sw = s * 0.075f
        val inset = sw / 2 + s * 0.06f
        val ring = Brush.sweepGradient(listOf(c.accentDeep, c.accentHi, c.accent, c.accentDeep), center)
        // The ring draws first (0..0.6 of progress), then the heartbeat traces across it (0.45..1).
        val ringP = (progress / 0.6f).coerceIn(0f, 1f)
        val beatP = ((progress - 0.45f) / 0.55f).coerceIn(0f, 1f)
        drawArc(Color.White.copy(alpha = 0.06f * ringP), 0f, 360f, false, Offset(inset, inset), Size(s - inset * 2, s - inset * 2), style = Stroke(sw))
        if (ringP > 0f) drawArc(ring, 140f, 260f * ringP, false, Offset(inset, inset), Size(s - inset * 2, s - inset * 2), style = Stroke(sw, cap = StrokeCap.Round))
        if (beatP > 0f) {
            val p = Path().apply {
                moveTo(s * 0.20f, s * 0.54f); lineTo(s * 0.38f, s * 0.54f); lineTo(s * 0.45f, s * 0.36f)
                lineTo(s * 0.55f, s * 0.70f); lineTo(s * 0.62f, s * 0.50f); lineTo(s * 0.80f, s * 0.50f)
            }
            val drawn = if (beatP >= 1f) p else Path().also { out ->
                val m = PathMeasure(); m.setPath(p, false); m.getSegment(0f, m.length * beatP, out, true)
            }
            drawPath(drawn, c.text, style = Stroke(sw * 0.62f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Wide-tracked wordmark. */
@Composable
fun Wordmark(modifier: Modifier = Modifier, color: Color = Kinetic.colors.text) {
    Text("KINETIC", style = KineticType.eyebrow.copy(fontSize = 15.sp, letterSpacing = 7.sp), color = color, modifier = modifier)
}
