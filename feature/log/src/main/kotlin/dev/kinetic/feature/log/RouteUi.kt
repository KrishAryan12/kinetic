package dev.kinetic.feature.log

import androidx.compose.ui.graphics.Color
import dev.kinetic.analytics.Fix
import dev.kinetic.analytics.RouteShape
import dev.kinetic.analytics.TrackAnalysis
import dev.kinetic.designsystem.RouteData
import dev.kinetic.designsystem.RouteMark
import dev.kinetic.designsystem.RouteRamp

/** What colours the route line. */
enum class RouteColor(val label: String) { PACE("Pace"), ELEVATION("Elevation"), HEART("Heart rate") }

data class RouteView(val data: RouteData, val marks: List<RouteMark>)

/** Nearest heart-rate reading within 90 s of [t], from a time-sorted list. */
internal fun hrAt(hr: List<Pair<Long, Double>>, t: Long): Double? {
    if (hr.isEmpty()) return null
    var lo = 0; var hi = hr.size - 1
    while (lo < hi) { val m = (lo + hi) / 2; if (hr[m].first < t) lo = m + 1 else hi = m }
    val cands = listOfNotNull(hr.getOrNull(lo), hr.getOrNull(lo - 1))
    val best = cands.minByOrNull { kotlin.math.abs(it.first - t) } ?: return null
    return best.second.takeIf { kotlin.math.abs(best.first - t) <= 90_000 }
}

/** Heart-rate zone 1–5 by heart-rate reserve (Karvonen): 50/60/70/80/90 %. Defaults if rest/max are unknown. */
internal fun zoneOf(bpm: Double, rest: Double?, max: Double?): Int {
    val r = rest ?: 60.0; val m = max ?: 190.0
    val pct = (bpm - r) / (m - r).coerceAtLeast(20.0)
    return when { pct < 0.6 -> 1; pct < 0.7 -> 2; pct < 0.8 -> 3; pct < 0.9 -> 4; else -> 5 }
}

/**
 * The route coloured by [mode]. Pace is scaled to this activity's own spread (10th–90th percentile), so the colours
 * show where you were faster or slower than your usual for this route, not against some fixed table.
 */
fun routeView(a: TrackAnalysis, mode: RouteColor, hr: List<Pair<Long, Double>> = emptyList(), rest: Double? = null, max: Double? = null): RouteView? {
    val shape = RouteShape.of(a.points) ?: return null
    val pts = a.points
    val faint = Color(0xFF77746E)
    val colors: List<Color> = when (mode) {
        RouteColor.PACE -> {
            val moving = a.speed.filter { it > 0.3 }.sorted()
            val lo = moving.getOrNull((moving.size * 0.1).toInt()) ?: 0.0
            val hi = moving.getOrNull((moving.size * 0.9).toInt())?.coerceAtLeast(lo + 0.1) ?: (lo + 1)
            shape.idx.map { k -> val v = a.speed[k]; if (v <= 0.3) RouteRamp.pace.first() else RouteRamp.at(RouteRamp.pace, ((v - lo) / (hi - lo)).toFloat()) }
        }
        RouteColor.ELEVATION -> {
            val alts = a.alt.filterNotNull()
            if (alts.isEmpty()) shape.idx.map { faint } else {
                val lo = alts.min(); val span = (alts.max() - lo).coerceAtLeast(5.0)
                shape.idx.map { k -> a.alt[k]?.let { RouteRamp.at(RouteRamp.elevation, ((it - lo) / span).toFloat()) } ?: faint }
            }
        }
        RouteColor.HEART -> shape.idx.map { k -> hrAt(hr, pts[k].t)?.let { RouteRamp.heart[zoneOf(it, rest, max) - 1] } ?: faint }
    }
    val marks = ArrayList<RouteMark>()
    var km = 1
    for (i in a.cumDist.indices) {
        if (a.cumDist[i] >= km * 1000.0) {
            val (x, y) = shape.project(pts[i]); marks += RouteMark(x, y, "$km")
            km++
            if (marks.size > 60) break
        }
    }
    // Too many markers clutter a long route: keep every 5th past 15 km, every 10th past 50.
    val step = when { marks.size > 50 -> 10; marks.size > 15 -> 5; else -> 1 }
    return RouteView(RouteData(shape.xs, shape.ys, shape.segStart, colors), marks.filterIndexed { i, _ -> (i + 1) % step == 0 })
}

/** The live route while recording: plain colour by pace if there's enough data. */
fun liveRoute(points: List<Fix>, a: TrackAnalysis?): RouteView? =
    if (a != null && points.size >= 2) routeView(a, RouteColor.PACE) else null
