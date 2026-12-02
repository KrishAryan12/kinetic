package dev.kinetic.feature.log

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.kinetic.analytics.Pace
import dev.kinetic.analytics.Sport
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.RampLegend
import dev.kinetic.designsystem.RouteCanvas
import dev.kinetic.designsystem.RouteRamp
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Segmented
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.reveal
import dev.kinetic.local.SavedTrack
import dev.kinetic.local.TrackRepository
import dev.kinetic.local.TrackSummary

/** Route, splits, elevation and best efforts for an activity recorded in Kinetic. */
@Composable
fun TrackSection(t: SavedTrack, hr: List<Pair<Long, Double>>, rest: Double?, max: Double?, history: List<TrackSummary>, weightKg: Double? = null) {
    val c = Kinetic.colors
    val a = t.analysis
    val hasAlt = a.alt.any { it != null }
    val hasHr = hr.any { it.first in a.points.first().t..a.points.last().t }
    val modes = buildList { add(RouteColor.PACE); if (hasAlt) add(RouteColor.ELEVATION); if (hasHr) add(RouteColor.HEART) }
    var mode by rememberSaveable { mutableStateOf(RouteColor.PACE) }
    if (mode !in modes) mode = RouteColor.PACE
    val view = remember(t.id, mode, hr.size) { routeView(a, mode, hr, rest, max) }

    Spacer(Modifier.height(Space.l))
    Card(Modifier.fillMaxWidth().height(320.dp).reveal(1), padding = 0.dp) {
        RouteCanvas(view?.data, Modifier.fillMaxSize(), view?.marks.orEmpty(), animate = true, description = "Route map, coloured by ${mode.label.lowercase()}")
    }
    if (modes.size > 1) {
        Spacer(Modifier.height(Space.s))
        Segmented(modes.map { it.label }, modes.indexOf(mode), { mode = modes[it] }, Modifier.fillMaxWidth())
    }
    Spacer(Modifier.height(Space.s))
    when (mode) {
        RouteColor.PACE -> RampLegend(RouteRamp.pace, "slower", "faster", Modifier.fillMaxWidth())
        RouteColor.ELEVATION -> RampLegend(RouteRamp.elevation, "low", "high", Modifier.fillMaxWidth())
        RouteColor.HEART -> RampLegend(RouteRamp.heart, "zone 1", "zone 5", Modifier.fillMaxWidth())
    }

    // Headline route numbers.
    Spacer(Modifier.height(Space.l))
    val pace = a.sport.usesPace
    val stats = listOf(
        "Distance" to "${Pace.km(a.distanceM)} km",
        "Moving time" to Pace.clock(a.movingMs),
        (if (pace) "Avg pace" else "Avg speed") to (if (pace) "${Pace.pace(a.paceSecPerKm)} /km" else "${Pace.speed(a.avgSpeedMps)} km/h"),
        "Elevation gain" to (if (hasAlt) "${a.gainM.toInt()} m" else "–"),
        (if (pace) "Best pace" else "Top speed") to (if (pace) "${Pace.paceOf(a.maxSpeedMps)} /km" else "${Pace.speed(a.maxSpeedMps)} km/h"),
        // With your weight (Profile): ACSM energy estimate from speed and climb; else elapsed time.
        dev.kinetic.analytics.Body.activityKcal(a.sport, weightKg, a.movingMs, a.avgSpeedMps?.takeIf { it > 0 },
            if (hasAlt && a.distanceM > 0) (a.gainM ?: 0.0) / a.distanceM else 0.0)
            ?.let { "Energy" to "~${it.toInt()} kcal" } ?: ("Elapsed" to Pace.clock(a.elapsedMs)),
    )
    stats.chunked(3).forEachIndexed { i, row ->
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(bottom = Space.s).reveal(2 + i)) {
            row.forEach { (k, v) ->
                Card(Modifier.weight(1f), padding = Space.m) {
                    Column { Text(k, style = KineticType.micro, color = c.textFaint, maxLines = 1); Text(v, style = KineticType.headline, color = c.text, maxLines = 1) }
                }
            }
        }
    }

    // Splits.
    if (a.splits.isNotEmpty()) {
        SectionLabel("Splits", trailing = if (pace) "per km" else "per km · speed")
        Card(Modifier.fillMaxWidth().reveal(4)) {
            Column {
                val paces = a.splits.mapNotNull { it.paceSecPerKm }
                val fastest = paces.minOrNull(); val slowest = paces.maxOrNull()
                Row(Modifier.padding(bottom = Space.s)) {
                    Text("Km", style = KineticType.micro, color = c.textFaint, modifier = Modifier.width(34.dp))
                    Text(if (pace) "Pace" else "Speed", style = KineticType.micro, color = c.textFaint, modifier = Modifier.weight(1f))
                    Text("Elev", style = KineticType.micro, color = c.textFaint, modifier = Modifier.width(52.dp))
                    if (hasHr) Text("HR", style = KineticType.micro, color = c.textFaint, modifier = Modifier.width(40.dp))
                }
                a.splits.forEach { sp ->
                    val p = sp.paceSecPerKm
                    // Bar length: faster = longer, against this run's own slowest/fastest.
                    val frac = if (p == null || fastest == null || slowest == null || slowest - fastest < 1) 0.7f else (0.35f + 0.65f * ((slowest - p) / (slowest - fastest)).toFloat())
                    val avgHr = hr.filter { it.first in sp.startT..sp.endT }.map { it.second }.takeIf { it.isNotEmpty() }?.average()
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                        Text(if (sp.distanceM < 999) "%.1f".format(sp.distanceM / 1000) else "${sp.index}", style = KineticType.figure, color = c.textDim, modifier = Modifier.width(34.dp))
                        Box(Modifier.weight(1f).height(22.dp)) {
                            Box(Modifier.fillMaxWidth(frac).fillMaxSize().clip(RoundedCornerShape(6.dp))
                                .background(Brush.horizontalGradient(listOf(c.accent.copy(alpha = 0.18f), if (p == fastest) c.accent.copy(alpha = 0.55f) else c.accent.copy(alpha = 0.32f)))))
                            Text(
                                if (pace) Pace.pace(p) else Pace.speed(sp.distanceM / (sp.movingMs / 1000.0).coerceAtLeast(1.0)),
                                style = KineticType.figure, color = if (p == fastest) c.accentHi else c.text, modifier = Modifier.align(Alignment.CenterStart).padding(start = Space.s),
                            )
                        }
                        Text(sp.elevDeltaM?.let { (if (it >= 0) "+" else "") + it.toInt() } ?: "–", style = KineticType.figure, color = c.textDim, modifier = Modifier.width(52.dp).padding(start = Space.s))
                        if (hasHr) Text(avgHr?.toInt()?.toString() ?: "–", style = KineticType.figure, color = c.heart, modifier = Modifier.width(40.dp))
                    }
                }
            }
        }
    }

    // Elevation profile with heart rate.
    if (hasAlt || hasHr) {
        SectionLabel(if (hasAlt) "Elevation" else "Heart rate along the route", trailing = if (hasAlt) "${a.gainM.toInt()} m up · ${a.lossM.toInt()} m down" else null)
        Card(Modifier.fillMaxWidth().reveal(5)) {
            Profile(t, hr, Modifier.fillMaxWidth().height(140.dp))
        }
    }

    // Best efforts, ranked against every earlier route of the same sport.
    if (a.efforts.isNotEmpty()) {
        SectionLabel("Best efforts", trailing = "moving time")
        Card(Modifier.fillMaxWidth().reveal(6)) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                a.efforts.forEach { e ->
                    val rank = TrackRepository.rank(history, a.sport, e.label, e.movingMs, a.points.first().t)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Medal(rank)
                        Spacer(Modifier.width(Space.m))
                        Text(e.label, style = KineticType.body, color = c.text, modifier = Modifier.weight(1f))
                        Text(Pace.clock(e.movingMs), style = KineticType.figure, color = c.text)
                        if (pace) Text("  ${Pace.pace(e.movingMs / 1000.0 / (e.distanceM / 1000))}/km", style = KineticType.micro, color = c.textFaint)
                    }
                }
            }
        }
    }
    Text("Routes are drawn on your phone without map tiles, so where you went is never sent anywhere.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
}

@Composable
private fun Medal(rank: Int) {
    val c = Kinetic.colors
    val (txt, col) = when (rank) { 1 -> "PR" to c.accent; 2 -> "2nd" to c.textDim; 3 -> "3rd" to c.strain; else -> "" to Color.Transparent }
    Box(Modifier.width(38.dp).height(22.dp).clip(RoundedCornerShape(11.dp)).background(if (txt.isEmpty()) c.surfaceHigh else col.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Text(txt.ifEmpty { "·" }, style = KineticType.micro, color = if (txt.isEmpty()) c.textFaint else col)
    }
}

/** Elevation as a filled area against distance, with heart rate as a line on its own scale. */
@Composable
private fun Profile(t: SavedTrack, hr: List<Pair<Long, Double>>, modifier: Modifier) {
    val c = Kinetic.colors
    val a = t.analysis
    Canvas(modifier.semantics { contentDescription = "Elevation and heart rate along the route" }) {
        val n = a.points.size
        if (n < 2) return@Canvas
        val total = a.cumDist.last().coerceAtLeast(1.0)
        fun x(d: Double) = (d / total * size.width).toFloat()
        val alts = a.alt.mapIndexedNotNull { i, v -> v?.let { i to it } }
        if (alts.size >= 2) {
            val lo = alts.minOf { it.second }; val span = (alts.maxOf { it.second } - lo).coerceAtLeast(10.0)
            fun y(v: Double) = (size.height - 8 - (v - lo) / span * (size.height * 0.75)).toFloat()
            val area = Path().apply {
                moveTo(x(a.cumDist[alts.first().first]), size.height)
                alts.forEach { (i, v) -> lineTo(x(a.cumDist[i]), y(v)) }
                lineTo(x(a.cumDist[alts.last().first]), size.height); close()
            }
            drawPath(area, Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.35f), c.accent.copy(alpha = 0.02f))))
            val line = Path().apply { alts.forEachIndexed { k, (i, v) -> if (k == 0) moveTo(x(a.cumDist[i]), y(v)) else lineTo(x(a.cumDist[i]), y(v)) } }
            drawPath(line, c.accent, style = Stroke(1.5.dp.toPx()))
        }
        val inRoute = hr.filter { it.first in a.points.first().t..a.points.last().t }
        if (inRoute.size >= 2) {
            val lo = inRoute.minOf { it.second } - 5; val span = (inRoute.maxOf { it.second } - lo).coerceAtLeast(20.0)
            var j = 0
            val path = Path(); var started = false
            inRoute.forEach { (time, bpm) ->
                while (j + 1 < n && a.points[j + 1].t <= time) j++
                val px = x(a.cumDist[j]); val py = (size.height - 8 - (bpm - lo) / span * (size.height * 0.8)).toFloat()
                if (!started) { path.moveTo(px, py); started = true } else path.lineTo(px, py)
            }
            drawPath(path, c.heart.copy(alpha = 0.85f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
        }
        // Kilometre ticks.
        var km = 1
        while (km * 1000.0 < total) { val px = x(km * 1000.0); drawLine(c.line, Offset(px, 0f), Offset(px, size.height), 1f); km += if (total > 20_000) 5 else 1 }
    }
}

/** Short line for lists: "5.23 km · 28:14 · 5:24 /km". */
fun trackLine(sport: Sport?, distanceM: Double, movingMs: Long): String {
    val sp = sport ?: Sport.RUN
    val speed = if (movingMs > 0) distanceM / (movingMs / 1000.0) else null
    return "${Pace.km(distanceM)} km · ${Pace.clock(movingMs)} · " + if (sp.usesPace) "${Pace.paceOf(speed)} /km" else "${Pace.speed(speed)} km/h"
}
