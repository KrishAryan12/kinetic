package dev.kinetic.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Kinetic's own line icons (24 dp grid, 1.8 stroke, round caps). Drawn here: no icon library needed. */
object KIcons {
    private fun icon(name: String, block: PathBuilder.() -> Unit) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.White), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block)
    }.build()

    /** Today: a sun-ring (half-filled day). */
    val Today = icon("today") {
        moveTo(12f, 4.5f); arcTo(7.5f, 7.5f, 0f, true, true, 11.99f, 4.5f)
        moveTo(12f, 8f); arcTo(4f, 4f, 0f, false, true, 12f, 16f)
    }

    /** Timeline: three staggered spans. */
    val Timeline = icon("timeline") {
        moveTo(4f, 7f); lineTo(13f, 7f)
        moveTo(8f, 12f); lineTo(20f, 12f)
        moveTo(5f, 17f); lineTo(11f, 17f)
    }

    /** Explore: two linked nodes (relations). */
    val Explore = icon("explore") {
        moveTo(7f, 7f); moveTo(9.5f, 7f); arcTo(2.5f, 2.5f, 0f, true, true, 9.49f, 7f)
        moveTo(19.5f, 17f); arcTo(2.5f, 2.5f, 0f, true, true, 19.49f, 17f)
        moveTo(8.8f, 8.8f); lineTo(15.2f, 15.2f)
    }

    /** Log: plus in a soft square. */
    val Log = icon("log") {
        moveTo(12f, 8f); lineTo(12f, 16f); moveTo(8f, 12f); lineTo(16f, 12f)
        moveTo(8f, 4.5f); lineTo(16f, 4.5f); arcTo(3.5f, 3.5f, 0f, false, true, 19.5f, 8f); lineTo(19.5f, 16f)
        arcTo(3.5f, 3.5f, 0f, false, true, 16f, 19.5f); lineTo(8f, 19.5f); arcTo(3.5f, 3.5f, 0f, false, true, 4.5f, 16f)
        lineTo(4.5f, 8f); arcTo(3.5f, 3.5f, 0f, false, true, 8f, 4.5f)
    }

    /** System: a pulse line. */
    val System = icon("system") {
        moveTo(3.5f, 12f); lineTo(8f, 12f); lineTo(10f, 7f); lineTo(14f, 17f); lineTo(16f, 12f); lineTo(20.5f, 12f)
    }

    val Back = icon("back") { moveTo(14.5f, 6f); lineTo(8.5f, 12f); lineTo(14.5f, 18f) }
}
