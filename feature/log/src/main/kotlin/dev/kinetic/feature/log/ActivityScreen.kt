package dev.kinetic.feature.log

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kinetic.analytics.ActivityLoad
import dev.kinetic.analytics.ActivityTypes
import dev.kinetic.analytics.Category
import dev.kinetic.analytics.Origin
import dev.kinetic.analytics.Stage
import dev.kinetic.analytics.Verdict
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.SelectChip
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.pressable
import dev.kinetic.designsystem.reveal
import dev.kinetic.feature.today.DetailScaffold
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val COURT = setOf("BADMINTON", "SQUASH", "TENNIS", "TABLE_TENNIS", "PADDLE", "RACQUETBALL", "PICKLEBALL", "VOLLEYBALL", "BASKETBALL", "FOOTBALL", "SOCCER", "FUTSAL")
private val dayTime = DateTimeFormatter.ofPattern("EEE d MMM · HH:mm")
private val shortDay = DateTimeFormatter.ofPattern("d MMM")
private val hhmm = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActivityRoute(onBack: () -> Unit, onEdit: (String) -> Unit, vm: ActivityViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val track by vm.track.collectAsStateWithLifecycle()
    val trackHistory by vm.trackHistory.collectAsStateWithLifecycle()
    val weightKg by vm.weightKg.collectAsStateWithLifecycle()
    val trips by vm.trips.collectAsStateWithLifecycle()
    val inTrips by vm.inTrips.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    val u = ui
    DetailScaffold(u?.activity?.label ?: "Activity", onBack, c.strain) {
        if (u == null) { Text("Loading this session…", style = KineticType.label, color = c.textDim); return@DetailScaffold }
        val a = u.activity
        val zone = ZoneId.systemDefault()
        val ride = a.category == Category.RIDE
        Column(Modifier.reveal(1)) {
            Text(Instant.ofEpochMilli(a.startMs).atZone(zone).format(dayTime) + "–" + Instant.ofEpochMilli(a.endMs).atZone(zone).format(hhmm), style = KineticType.label, color = c.textDim)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Text(LogModel.originText(a), style = KineticType.micro, color = c.textFaint, modifier = Modifier.weight(1f))
                StatusChip(u.status)
            }
        }

        if (a.needsConfirm || a.rejected) {
            Spacer(Modifier.height(Space.l))
            Card(Modifier.fillMaxWidth().reveal(2), tint = if (a.rejected) c.textDim else c.strain) {
                Column {
                    Text(if (a.rejected) "Marked as not a ride" else "Your band thinks this was a ride", style = KineticType.bodyStrong, color = c.text)
                    Text(if (a.rejected) "Hidden from your day and from Explore. This only changes Kinetic, not Google Health." else "Confirm it so it counts in your ride history.", style = KineticType.label, color = c.textDim)
                    Spacer(Modifier.height(Space.m))
                    if (a.rejected) SecondaryButton("Undo", { vm.verdict(null) }, Modifier.fillMaxWidth())
                    else Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        PrimaryButton("Yes, a ride", { vm.verdict(Verdict.CONFIRMED) }, Modifier.weight(1f))
                        SecondaryButton("No", { vm.verdict(Verdict.REJECTED); onBack() }, Modifier.weight(1f))
                    }
                }
            }
        }

        // A route recorded in Kinetic leads the page.
        track?.let { t ->
            TrackSection(t, u.hr, u.restHr, u.maxHr, trackHistory, weightKg)
            if (t.analysis.sport == dev.kinetic.analytics.Sport.RIDE || t.analysis.sport == dev.kinetic.analytics.Sport.MOTO) {
                val st = remember(t) { dev.kinetic.analytics.Ride.stats(t.analysis) }
                RiderStats(t.analysis, st)
            }
            RouteActions(t, a.label, trips, inTrips, vm::changeSport, vm::toggleTrip, vm::newTripWith)
        }

        // Court sports: games, breaks and recovery from heart rate.
        if (a.type in COURT && track == null) {
            val court = remember(u.hr.size, a.startMs, a.endMs) { dev.kinetic.analytics.Court.analyze(u.hr, a.startMs, a.endMs, u.restHr, u.maxHr) }
            court?.let { CourtSection(it, a.startMs, a.endMs) }
        }

        // Headline numbers
        Spacer(Modifier.height(Space.l))
        val avg = u.load?.avgHr ?: a.avgHr
        val grid = listOf(
            "Duration" to hm(a.minutes),
            "Avg heart rate" to avg?.let { "${it.toInt()} bpm" },
            "Peak" to u.load?.maxHr?.let { "${it.toInt()} bpm" },
            (if (ride) "Lowest" else "Load (zones)") to (if (ride) u.minHr?.let { "${it.toInt()} bpm" } else u.load?.score?.toString()),
            "TRIMP" to u.trimp?.let { "%.0f".format(it) },
            "Calories" to a.kcal?.let { "${it.toInt()} kcal" },
            "Steps" to u.steps?.let { "%,d".format(it.toLong()) },
            "Distance" to u.distanceM?.takeIf { it > 50 }?.let { if (it >= 1000) "%.2f km".format(it / 1000) else "${it.toInt()} m" },
            "Effort" to a.rpe?.let { "$it / 10" },
            "Session RPE" to a.rpe?.let { "${it * a.minutes}" },
        )
        grid.chunked(3).forEachIndexed { i, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(bottom = Space.s).reveal(2 + i)) {
                row.forEach { (k, v) -> StatCard(k, v, Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (ride) Text("Rides are kept out of training load, as the brief asked.", style = KineticType.micro, color = c.textFaint)

        // Heart rate
        if (u.hr.size >= 2) {
            SectionLabel("Heart rate", trailing = if (u.restHr != null && u.maxHr != null) "zones from your rest ${u.restHr.toInt()} / max ${u.maxHr.toInt()}" else null)
            Card(Modifier.fillMaxWidth().reveal(6)) {
                Column {
                    ZonedHr(u.hr, a.startMs - 5 * 60_000L, a.endMs + 5 * 60_000L, a.startMs, a.endMs, u.restHr, u.maxHr, Modifier.fillMaxWidth().height(150.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text(Instant.ofEpochMilli(a.startMs).atZone(zone).format(hhmm), style = KineticType.micro, color = c.textFaint, modifier = Modifier.weight(1f))
                        Text(Instant.ofEpochMilli(a.endMs).atZone(zone).format(hhmm), style = KineticType.micro, color = c.textFaint)
                    }
                    u.load?.let { ZoneBars(it, Modifier.padding(top = Space.l)) }
                    Spacer(Modifier.height(Space.m))
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        SmallFact("Recovery 1 min", u.hrr1?.let { "−${it.toInt()} bpm" }, Modifier.weight(1f))
                        SmallFact("Recovery 2 min", u.hrr2?.let { "−${it.toInt()} bpm" }, Modifier.weight(1f))
                        SmallFact("Drift", u.drift?.let { "%+.1f%%".format(it) }, Modifier.weight(1f))
                    }
                    Text("Recovery: drop from the last 2 minutes' peak to 1 and 2 minutes after the end. Drift: second half vs first half average. Limited by how often the band samples.",
                        style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
                }
            }
        } else {
            SectionLabel("Heart rate")
            Card(Modifier.fillMaxWidth()) { Text("No heart-rate readings for this session yet. They usually arrive with the next sync.", style = KineticType.body, color = c.textDim) }
        }

        // Compared with usual
        if (u.history.size > 1) {
            SectionLabel("Compared with your usual ${a.label.lowercase()}", trailing = "median of earlier sessions")
            Card(Modifier.fillMaxWidth()) {
                Column {
                    CompareRow("Duration", a.minutes.toDouble(), u.usualMinutes) { hm(it.toInt()) }
                    CompareRow("Avg heart rate", avg, u.usualAvgHr) { "${it.toInt()} bpm" }
                    CompareRow("TRIMP", u.trimp, u.usualTrimp) { "%.0f".format(it) }
                    Spacer(Modifier.height(Space.m))
                    val maxMin = u.history.maxOf { it.minutes }.coerceAtLeast(1)
                    u.history.reversed().forEach { h ->
                        val current = h.key == a.key
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                            Text(Instant.ofEpochMilli(h.startMs).atZone(zone).format(shortDay), style = KineticType.micro, color = if (current) c.text else c.textDim, modifier = Modifier.width(52.dp))
                            Box(Modifier.weight(1f).height(10.dp).clip(Radius.pill).background(c.surfaceHigh)) {
                                Box(Modifier.fillMaxWidth(h.minutes / maxMin.toFloat()).height(10.dp).clip(Radius.pill).background(if (current) c.strain else c.strain.copy(alpha = 0.45f)))
                            }
                            Text(listOfNotNull(hm(h.minutes), h.avgHr?.let { "${it.toInt()} bpm" }, h.rpe?.let { "RPE $it" }).joinToString(" · "),
                                style = KineticType.micro, color = c.textDim, textAlign = TextAlign.End, modifier = Modifier.width(150.dp))
                        }
                    }
                }
            }
        }

        // After
        SectionLabel("Afterwards")
        val aft = u.after
        Card(Modifier.fillMaxWidth()) {
            if (aft == null) Text("That night and the next morning haven't happened yet.", style = KineticType.body, color = c.textDim)
            else Column {
                Text("That night", style = KineticType.label, color = c.textDim)
                val n = aft.night
                if (n == null) Text("No main sleep recorded after this session.", style = KineticType.body, color = c.textFaint)
                else {
                    Text("${hm(n.asleepMin)} asleep" + (aft.nightStartMs?.let { " from " + Instant.ofEpochMilli(it).atZone(zone).format(hhmm) } ?: ""), style = KineticType.headline, color = c.text)
                    Text("Deep ${hm(n.byStage[Stage.DEEP] ?: 0)} · REM ${hm(n.byStage[Stage.REM] ?: 0)} · ${"%.0f".format(n.efficiency * 100)}% efficient · woke ${n.awakenings}×",
                        style = KineticType.label, color = c.textDim)
                }
                Spacer(Modifier.height(Space.m))
                Text("Next morning", style = KineticType.label, color = c.textDim)
                CompareRow("HRV", aft.hrv, aft.hrvUsual, betterHigher = true) { "${it.toInt()} ms" }
                CompareRow("Resting HR", aft.rhr, aft.rhrUsual, betterHigher = false) { "${it.toInt()} bpm" }
                Text("Usual = median of the 60 days before. One session can't show cause; Explore tests this across all your sessions.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
            }
        }

        // Details: type and effort
        SectionLabel("Details")
        Card(Modifier.fillMaxWidth()) {
            Column {
                var relabel by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Type", style = KineticType.label, color = c.textDim, modifier = Modifier.width(72.dp))
                    Text(a.label, style = KineticType.bodyStrong, color = c.text, modifier = Modifier.weight(1f))
                    if (a.localId == null) SelectChip(if (relabel) "Done" else "Change", relabel, { relabel = !relabel })
                }
                if (relabel) {
                    Spacer(Modifier.height(Space.s))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                        ActivityTypes.common.take(12).forEach { d -> SelectChip(d.label, d.type == a.type, { vm.annotate(type = d.type); relabel = false }, color = c.strain) }
                    }
                }
                Spacer(Modifier.height(Space.m))
                Text("Effort · ${LogModel.rpeText(a.rpe)}", style = KineticType.label, color = c.textDim)
                Spacer(Modifier.height(Space.s))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..10).forEach { n ->
                        val sel = a.rpe != null && n <= a.rpe!!
                        Box(
                            Modifier.weight(1f).height(36.dp).pressable({ vm.annotate(rpe = n) }, "Effort $n of 10", scale = 0.9f)
                                .clip(Radius.pill).background(if (sel) c.strain.copy(alpha = 0.8f) else c.surfaceHigh),
                            contentAlignment = Alignment.Center,
                        ) { Text("$n", style = KineticType.micro, color = if (sel) c.base else c.textDim) }
                    }
                }
                a.notes?.let { Spacer(Modifier.height(Space.m)); Text(it, style = KineticType.body, color = c.text) }
                if (a.localId != null) {
                    Spacer(Modifier.height(Space.m))
                    SecondaryButton("Edit this log", { onEdit(a.localId!!) }, Modifier.fillMaxWidth())
                }
            }
        }

        SectionLabel("How these are calculated")
        Card(Modifier.fillMaxWidth()) {
            Text(
                "Load (zones): minutes in each heart-rate-reserve zone (50–60, 60–70, 70–80, 80–90, 90 %+) weighted 1–5 (Edwards, 1993). " +
                    "TRIMP: minutes × reserve fraction × 0.64·e^(1.92 × fraction) from the average heart rate (Banister, 1991). " +
                    "Session RPE: effort × minutes (Foster, 2001). Reserve uses your resting heart rate" + (u.restHr?.let { " (${it.toInt()} bpm, 60-day median)" } ?: " (not known yet)") +
                    " and the highest heart rate in your last 180 days" + (u.maxHr?.let { " (${it.toInt()} bpm)" } ?: " (not known yet)") +
                    ". Activity load v${ActivityLoad.VERSION}. These describe effort; they are not medical measures.",
                style = KineticType.body, color = c.textDim,
            )
        }
        if (a.category == Category.RACKET && a.origin == Origin.AUTO) {
            Text("Tip: log badminton yourself and Kinetic merges it with what the band measured, adding your effort and notes.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.m))
        }
    }
}

@Composable
private fun StatCard(label: String, value: String?, modifier: Modifier) {
    val c = Kinetic.colors
    Card(modifier, padding = Space.m, shape = Radius.tile) {
        Column {
            Text(label, style = KineticType.micro, color = c.textDim, maxLines = 1)
            Spacer(Modifier.height(Space.xs))
            Text(value ?: "—", style = KineticType.bodyStrong.copy(fontFeatureSettings = "tnum"), color = if (value == null) c.textFaint else c.text, maxLines = 1)
        }
    }
}

@Composable
private fun SmallFact(label: String, value: String?, modifier: Modifier) {
    val c = Kinetic.colors
    Column(modifier.clip(Radius.tile).background(c.surfaceHigh.copy(alpha = 0.6f)).padding(10.dp)) {
        Text(label, style = KineticType.micro, color = c.textDim, maxLines = 1)
        Text(value ?: "—", style = KineticType.bodyStrong, color = if (value == null) c.textFaint else c.text)
    }
}

@Composable
private fun CompareRow(label: String, value: Double?, usual: Double?, betterHigher: Boolean? = null, fmt: (Double) -> String) {
    val c = Kinetic.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = KineticType.label, color = c.textDim, modifier = Modifier.weight(1f))
        Text(value?.let(fmt) ?: "—", style = KineticType.bodyStrong, color = c.text)
        val d = if (value != null && usual != null) value - usual else null
        val col = when { d == null || betterHigher == null || abs(d) < 1e-9 -> c.textDim; (d > 0) == betterHigher -> c.ok; else -> c.bad }
        Text(d?.let { "  " + (if (it >= 0) "+" else "−") + fmt(abs(it)) } ?: usual?.let { "" } ?: "  no usual yet", style = KineticType.micro, color = col, modifier = Modifier.width(96.dp), textAlign = TextAlign.End)
    }
}

/** HR line over soft zone bands (50/60/70/80/90 % of heart-rate reserve); session span highlighted. */
@Composable
private fun ZonedHr(hr: List<Pair<Long, Double>>, fromMs: Long, toMs: Long, startMs: Long, endMs: Long, rest: Double?, max: Double?, modifier: Modifier) {
    val c = Kinetic.colors
    val zoneCols = listOf(c.recovery, c.food, c.strain, c.strainDeep, c.heart)
    Canvas(modifier.semantics { contentDescription = "Heart rate during the session with zones" }) {
        val lo = minOf(hr.minOf { it.second }, rest?.plus(0.45 * ((max ?: 190.0) - rest)) ?: Double.MAX_VALUE) - 5
        val hi = maxOf(hr.maxOf { it.second }, 0.0) + 5
        fun x(t: Long) = ((t - fromMs).toDouble() / (toMs - fromMs) * size.width).toFloat()
        fun y(v: Double) = (size.height - (v - lo) / (hi - lo) * size.height).toFloat().coerceIn(0f, size.height)
        if (rest != null && max != null && max > rest + 20) {
            val edges = listOf(0.5, 0.6, 0.7, 0.8, 0.9, 1.2).map { rest + it * (max - rest) }
            for (i in 0 until 5) {
                val top = y(edges[i + 1]); val bottom = y(edges[i])
                if (bottom > top) drawRect(zoneCols[i].copy(alpha = 0.07f), Offset(0f, top), Size(size.width, bottom - top))
            }
        }
        drawRoundRect(c.text.copy(alpha = 0.04f), Offset(x(startMs), 0f), Size(x(endMs) - x(startMs), size.height), CornerRadius(8.dp.toPx()))
        val pts = hr.sortedBy { it.first }
        val path = Path(); var started = false; var prev = 0L
        pts.forEach { (t, v) ->
            if (!started || t - prev > 5 * 60_000L) { path.moveTo(x(t), y(v)); started = true } else path.lineTo(x(t), y(v))
            prev = t
        }
        drawPath(path, Brush.verticalGradient(listOf(c.heart, c.strain)), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun ZoneBars(r: ActivityLoad.Result, modifier: Modifier) {
    val c = Kinetic.colors
    val cols = listOf(c.recovery, c.food, c.strain, c.strainDeep, c.heart)
    val names = listOf("50–60%", "60–70%", "70–80%", "80–90%", "90%+")
    val max = r.zoneMinutes.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Column(modifier) {
        Text("Time in zones (% of heart-rate reserve)", style = KineticType.micro, color = c.textDim)
        Spacer(Modifier.height(Space.s))
        r.zoneMinutes.forEachIndexed { i, m ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Text(names[i], style = KineticType.micro, color = c.textDim, modifier = Modifier.width(64.dp))
                Canvas(Modifier.weight(1f).height(10.dp)) {
                    drawRoundRect(c.surfaceHigh, size = size, cornerRadius = CornerRadius(size.height / 2))
                    val w = (size.width * (m / max)).toFloat()
                    if (w > 0) drawRoundRect(cols[i], Offset.Zero, Size(w.coerceAtLeast(size.height), size.height), CornerRadius(size.height / 2))
                }
                Text("${m.toInt()} min", style = KineticType.micro, color = c.text, textAlign = TextAlign.End, modifier = Modifier.width(56.dp))
            }
        }
        Text("Covered ${"%.0f".format(r.coverage * 100)}% of the session with readings.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = 4.dp))
    }
}
