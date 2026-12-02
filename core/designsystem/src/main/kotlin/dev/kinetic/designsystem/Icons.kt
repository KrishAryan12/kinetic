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
    val Forward = icon("forward") { moveTo(9.5f, 6f); lineTo(15.5f, 12f); lineTo(9.5f, 18f) }
    val Chevron = icon("chevron") { moveTo(10f, 7f); lineTo(15f, 12f); lineTo(10f, 17f) }

    /** Heart with a pulse through it (live heart rate). */
    val Heart = icon("heart") {
        moveTo(12f, 19.5f); curveTo(6f, 15.5f, 3.5f, 12.5f, 3.5f, 9.2f); curveTo(3.5f, 6.6f, 5.5f, 4.8f, 7.8f, 4.8f)
        curveTo(9.6f, 4.8f, 11f, 5.8f, 12f, 7.3f); curveTo(13f, 5.8f, 14.4f, 4.8f, 16.2f, 4.8f); curveTo(18.5f, 4.8f, 20.5f, 6.6f, 20.5f, 9.2f)
        curveTo(20.5f, 12.5f, 18f, 15.5f, 12f, 19.5f)
        moveTo(6.5f, 11.5f); lineTo(9.5f, 11.5f); lineTo(11f, 9f); lineTo(13f, 14f); lineTo(14.5f, 11.5f); lineTo(17.5f, 11.5f)
    }

    /** Question mark in a circle. */
    val Help = icon("help") {
        moveTo(12f, 3.75f); arcTo(8.25f, 8.25f, 0f, true, true, 11.99f, 3.75f)
        moveTo(9.6f, 9.6f); curveTo(9.6f, 8.2f, 10.7f, 7.3f, 12f, 7.3f); curveTo(13.4f, 7.3f, 14.4f, 8.2f, 14.4f, 9.4f)
        curveTo(14.4f, 11.2f, 12f, 11.4f, 12f, 13.3f)
        moveTo(12f, 16.4f); lineTo(12f, 16.5f)
    }

    /** Fork and knife (meal). */
    val Meal = icon("meal") {
        moveTo(7f, 4f); lineTo(7f, 20f); moveTo(4.5f, 4f); lineTo(4.5f, 8.5f); curveTo(4.5f, 10f, 5.6f, 11f, 7f, 11f); curveTo(8.4f, 11f, 9.5f, 10f, 9.5f, 8.5f); lineTo(9.5f, 4f)
        moveTo(17f, 20f); lineTo(17f, 4f); curveTo(15f, 5f, 14f, 7.5f, 14f, 10.5f); lineTo(14f, 13f); lineTo(17f, 13f)
    }

    /** Shuttlecock-ish racket (activity). */
    val Activity = icon("activity") {
        moveTo(13f, 4f); arcTo(1.6f, 1.6f, 0f, true, true, 12.99f, 4f)
        moveTo(11f, 8f); lineTo(8f, 13f); lineTo(11f, 15f); lineTo(9f, 20f)
        moveTo(11f, 8f); lineTo(14.5f, 10.5f); lineTo(17.5f, 9.5f)
        moveTo(11f, 15f); lineTo(15f, 16.5f); lineTo(16f, 20f)
    }

    /** Flask (experiments). */
    val Flask = icon("flask") {
        moveTo(9.5f, 3.75f); lineTo(14.5f, 3.75f); moveTo(10.5f, 3.75f); lineTo(10.5f, 9.5f); lineTo(5.5f, 18f)
        curveTo(5f, 19f, 5.7f, 20.25f, 6.8f, 20.25f); lineTo(17.2f, 20.25f); curveTo(18.3f, 20.25f, 19f, 19f, 18.5f, 18f); lineTo(13.5f, 9.5f); lineTo(13.5f, 3.75f)
        moveTo(7.8f, 14.5f); lineTo(16.2f, 14.5f)
    }

    /** Calendar. */
    val Calendar = icon("calendar") {
        moveTo(6.5f, 5.5f); lineTo(17.5f, 5.5f); arcTo(2f, 2f, 0f, false, true, 19.5f, 7.5f); lineTo(19.5f, 18f); arcTo(2f, 2f, 0f, false, true, 17.5f, 20f)
        lineTo(6.5f, 20f); arcTo(2f, 2f, 0f, false, true, 4.5f, 18f); lineTo(4.5f, 7.5f); arcTo(2f, 2f, 0f, false, true, 6.5f, 5.5f)
        moveTo(4.5f, 10f); lineTo(19.5f, 10f); moveTo(8.5f, 3.5f); lineTo(8.5f, 7f); moveTo(15.5f, 3.5f); lineTo(15.5f, 7f)
    }

    /** Document with lines (reports). */
    val Report = icon("report") {
        moveTo(7f, 3.75f); lineTo(14f, 3.75f); lineTo(18.5f, 8.25f); lineTo(18.5f, 18.5f); arcTo(1.75f, 1.75f, 0f, false, true, 16.75f, 20.25f)
        lineTo(7f, 20.25f); arcTo(1.75f, 1.75f, 0f, false, true, 5.25f, 18.5f); lineTo(5.25f, 5.5f); arcTo(1.75f, 1.75f, 0f, false, true, 7f, 3.75f)
        moveTo(8.5f, 12f); lineTo(15f, 12f); moveTo(8.5f, 15.5f); lineTo(13f, 15.5f)
    }

    /** Four squares (widget). */
    val Widget = icon("widget") {
        moveTo(5f, 5f); lineTo(10.5f, 5f); lineTo(10.5f, 10.5f); lineTo(5f, 10.5f); close()
        moveTo(13.5f, 5f); lineTo(19f, 5f); lineTo(19f, 10.5f); lineTo(13.5f, 10.5f); close()
        moveTo(5f, 13.5f); lineTo(10.5f, 13.5f); lineTo(10.5f, 19f); lineTo(5f, 19f); close()
        moveTo(13.5f, 13.5f); lineTo(19f, 13.5f); lineTo(19f, 19f); lineTo(13.5f, 19f); close()
    }

    /** Moon (sleep). */
    val Moon = icon("moon") {
        moveTo(19.5f, 14.5f); arcTo(8f, 8f, 0f, true, true, 9.5f, 4.5f); arcTo(6.5f, 6.5f, 0f, false, false, 19.5f, 14.5f)
    }

    /** Shield with a check (backup). */
    val Shield = icon("shield") {
        moveTo(12f, 3.5f); lineTo(19f, 6.2f); lineTo(19f, 11.5f); curveTo(19f, 15.8f, 16f, 19f, 12f, 20.5f); curveTo(8f, 19f, 5f, 15.8f, 5f, 11.5f); lineTo(5f, 6.2f); close()
        moveTo(9f, 12f); lineTo(11.2f, 14.2f); lineTo(15.2f, 10f)
    }

    /** Sparkle (insights). */
    val Sparkle = icon("sparkle") {
        moveTo(12f, 3.5f); curveTo(12.6f, 8.6f, 15.4f, 11.4f, 20.5f, 12f); curveTo(15.4f, 12.6f, 12.6f, 15.4f, 12f, 20.5f); curveTo(11.4f, 15.4f, 8.6f, 12.6f, 3.5f, 12f); curveTo(8.6f, 11.4f, 11.4f, 8.6f, 12f, 3.5f)
    }

    /** A route: start ring, winding line, end dot (recording). */
    val Route = icon("route") {
        moveTo(7.5f, 18f); arcTo(2f, 2f, 0f, true, true, 7.49f, 18f)
        moveTo(9.5f, 18f); curveTo(13f, 18f, 13f, 13f, 10f, 12f); curveTo(7f, 11f, 8f, 6f, 12f, 6f); lineTo(15f, 6f)
        moveTo(17.5f, 6f); arcTo(1.5f, 1.5f, 0f, true, true, 17.49f, 6f)
    }

    /** A person (profile). */
    val Person = icon("person") {
        moveTo(15.5f, 8f); arcTo(3.5f, 3.5f, 0f, true, true, 15.49f, 8f)
        moveTo(5f, 20f); curveTo(5f, 15.5f, 8.2f, 13.5f, 12f, 13.5f); curveTo(15.8f, 13.5f, 19f, 15.5f, 19f, 20f)
    }
}
