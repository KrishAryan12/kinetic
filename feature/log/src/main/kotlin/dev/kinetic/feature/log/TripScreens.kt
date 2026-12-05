package dev.kinetic.feature.log

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.kinetic.analytics.Fix
import dev.kinetic.analytics.Pace
import dev.kinetic.analytics.RouteShape
import dev.kinetic.analytics.TripAnalysis
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.RouteCanvas
import dev.kinetic.designsystem.RouteData
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.SoftField
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.reveal
import dev.kinetic.feature.today.DetailScaffold
import dev.kinetic.local.TripRepository
import dev.kinetic.local.TripSummary
import dev.kinetic.local.TripView
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

private val dShort = DateTimeFormatter.ofPattern("d MMM")
private val dLong = DateTimeFormatter.ofPattern("EEE d MMM")
private fun dayColor(i: Int) = Color(ShareCard.dayColor(i))

@HiltViewModel
class TripsViewModel @Inject constructor(private val repo: TripRepository) : ViewModel() {
    val trips: StateFlow<List<TripSummary>?> = repo.trips.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun create(name: String, start: Boolean, then: (String) -> Unit) = viewModelScope.launch { then(repo.create(name, start)) }
    fun setActive(id: String?) = viewModelScope.launch { repo.setActive(id) }
}

@HiltViewModel
class TripViewModel @Inject constructor(saved: SavedStateHandle, private val repo: TripRepository) : ViewModel() {
    val id: String = saved.get<String>("id").orEmpty()
    /** null while loading; a missing trip shows as deleted. */
    val trip: StateFlow<TripView?> = repo.trip(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun rename(name: String) = viewModelScope.launch { repo.rename(id, name) }
    fun setActive(on: Boolean) = viewModelScope.launch { repo.setActive(if (on) id else null) }
    fun delete(then: () -> Unit) = viewModelScope.launch { repo.delete(id); then() }
}

/** Every road trip, and starting a new one. */
@Composable
fun TripsRoute(onBack: () -> Unit, onOpen: (String) -> Unit, vm: TripsViewModel = hiltViewModel()) {
    val c = Kinetic.colors
    val trips by vm.trips.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    DetailScaffold("Road trips", onBack, c.accent, eyebrow = "Rides across days, as one") {
        Card(Modifier.fillMaxWidth().reveal(0)) {
            Column {
                Text("Start a trip", style = KineticType.bodyStrong, color = c.text)
                Text("While a trip is on, every ride you record joins it, whatever the day. You can add older rides from their page.", style = KineticType.label, color = c.textDim)
                Spacer(Modifier.height(Space.m))
                SoftField(name, { name = it }, "Name, e.g. Manali to Leh", Modifier.fillMaxWidth())
                Spacer(Modifier.height(Space.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    PrimaryButton("Start now", { vm.create(name, true, onOpen); name = "" }, Modifier.weight(1f), enabled = name.isNotBlank())
                    SecondaryButton("Create only", { if (name.isNotBlank()) { vm.create(name, false, onOpen); name = "" } }, Modifier.weight(1f))
                }
            }
        }
        val list = trips
        if (list == null) { Spacer(Modifier.height(Space.l)); Text("Loading…", style = KineticType.label, color = c.textDim); return@DetailScaffold }
        if (list.isEmpty()) {
            Spacer(Modifier.height(Space.l))
            Text("No trips yet. Name one above, then ride.", style = KineticType.label, color = c.textDim)
            return@DetailScaffold
        }
        SectionLabel("Your trips", trailing = "${list.size}")
        list.forEachIndexed { i, t ->
            Card(Modifier.fillMaxWidth().padding(bottom = Space.s).reveal(1 + i.coerceAtMost(6)), onClick = { onOpen(t.id) }, label = "Open ${t.name}", tint = if (t.active) c.accent else null) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t.name, style = KineticType.bodyStrong, color = c.text, modifier = Modifier.weight(1f), maxLines = 1)
                        if (t.active) Text("ON", style = KineticType.micro, color = c.accentHi)
                    }
                    Text(summaryLine(t), style = KineticType.label, color = c.textDim)
                }
            }
        }
    }
}

private fun summaryLine(t: TripSummary): String {
    if (t.legs == 0) return if (t.active) "Waiting for your first ride" else "No rides yet"
    val z = ZoneId.systemDefault()
    val from = t.startMs?.let { Instant.ofEpochMilli(it).atZone(z).toLocalDate() }
    val to = t.endMs?.let { Instant.ofEpochMilli(it).atZone(z).toLocalDate() }
    val dates = if (from == null || to == null) "" else if (from == to) from.format(dShort) else "${from.format(dShort)} – ${to.format(dShort)}"
    return listOf(dates, "${t.legs} ride${if (t.legs == 1) "" else "s"}", t.distanceM?.let { "${Pace.km(it)} km" }, t.gainM?.takeIf { it > 0 }?.let { "${it.toInt()} m climb" })
        .filterNotNull().filter { it.isNotEmpty() }.joinToString(" · ")
}

/** One trip: the combined map in day colours, totals, records, the elevation of the whole thing and each day. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripRoute(onBack: () -> Unit, onActivity: (String) -> Unit, vm: TripViewModel = hiltViewModel()) {
    val c = Kinetic.colors
    val ctx = LocalContext.current
    val view by vm.trip.collectAsStateWithLifecycle()
    val v = view
    var share by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    DetailScaffold(v?.trip?.name ?: "Road trip", onBack, c.accent, eyebrow = if (v?.trip?.active == true) "On · new rides join" else "Road trip") {
        if (v == null) { Text("Putting your trip together…", style = KineticType.label, color = c.textDim); return@DetailScaffold }
        val a = v.analysis
        if (a.legs.isEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Text(if (v.trip.active) "Record a ride and it lands here, with the map, totals and every day." else "No rides in this trip yet. Open a ride and add it, or start the trip and record.", style = KineticType.label, color = c.textDim)
            }
        } else {
            val map = remember(a) { tripRoute(a) }
            Card(Modifier.fillMaxWidth().height(380.dp).reveal(0), padding = 0.dp) {
                RouteCanvas(map, Modifier.fillMaxSize(), animate = true, description = "Map of the whole trip, one colour per day")
            }
            Spacer(Modifier.height(Space.s))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                a.days.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(dayColor(d.index - 1)))
                        Text(" Day ${d.index}", style = KineticType.micro, color = c.textDim)
                    }
                }
            }

            // Hero.
            Spacer(Modifier.height(Space.l))
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.reveal(1)) {
                Text(Pace.km(a.distanceM), style = KineticType.figureLarge, color = c.text)
                Text(" km", style = KineticType.headline, color = c.textDim, modifier = Modifier.padding(bottom = 6.dp))
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text("${a.days.size} day${if (a.days.size == 1) "" else "s"} · ${a.legs.size} ride${if (a.legs.size == 1) "" else "s"}", style = KineticType.bodyStrong, color = c.text)
                    Text("${Pace.clock(a.movingMs)} in the saddle", style = KineticType.label, color = c.textDim)
                }
            }

            Spacer(Modifier.height(Space.l))
            statGrid(tripStats(a), 2)

            if (a.legs.any { l -> l.analysis.alt.any { it != null } }) {
                SectionLabel("Elevation", trailing = listOfNotNull(a.lowestM?.let { "${it.toInt()}" }, a.highestM?.let { "${it.toInt()} m" }).joinToString(" – "))
                Card(Modifier.fillMaxWidth().height(150.dp).reveal(6)) { TripProfile(a, Modifier.fillMaxSize()) }
            }
            if (a.bands.any { it.ms > 0 }) { SectionLabel("Speed"); SpeedBands(a.bands) }

            SectionLabel("Day by day")
            a.days.forEach { d ->
                Card(Modifier.fillMaxWidth().padding(bottom = Space.s)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(12.dp).clip(CircleShape).background(dayColor(d.index - 1)))
                            Text("  Day ${d.index} · ${d.date.format(dLong)}", style = KineticType.bodyStrong, color = c.text, modifier = Modifier.weight(1f))
                            Text("${Pace.km(d.distanceM)} km", style = KineticType.bodyStrong, color = c.accentHi)
                        }
                        Text(
                            listOfNotNull(Pace.clock(d.movingMs) + " riding", d.gainM.takeIf { it > 0 }?.let { "${it.toInt()} m climb" },
                                d.topSpeedMps?.let { "top ${Pace.speed(it)} km/h" }, d.highestM?.let { "high ${it.toInt()} m" }).joinToString(" · "),
                            style = KineticType.label, color = c.textDim, modifier = Modifier.padding(top = 2.dp),
                        )
                        d.legs.forEach { l ->
                            Row(
                                Modifier.fillMaxWidth().padding(top = Space.s).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                    .background(c.text.copy(alpha = 0.04f))
                                    .then(Modifier.semantics { contentDescription = "Open ${l.title ?: "ride"}" })
                                    .clickable { onActivity("l:${l.logId}") }
                                    .padding(horizontal = Space.m, vertical = Space.s),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(l.title ?: l.analysis.sport.noun, style = KineticType.label, color = c.text, modifier = Modifier.weight(1f), maxLines = 1)
                                Text("${Pace.km(l.analysis.distanceM)} km · ${Pace.clock(l.analysis.movingMs)}", style = KineticType.micro, color = c.textDim)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(Space.m))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                PrimaryButton("Share trip", { share = true }, Modifier.weight(1f))
                SecondaryButton("Export GPX", {
                    Sharing.gpx(ctx, Gpx.of(v.trip.name, a.legs.map { (it.title ?: "Day") to it.analysis.points }), Sharing.fileName(v.trip.name, a.legs.first().analysis.points.first().t))
                }, Modifier.weight(1f))
            }
        }

        // Trip controls.
        SectionLabel("Trip")
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            if (v.trip.active) SecondaryButton("End trip", { vm.setActive(false) }, Modifier.weight(1f))
            else PrimaryButton("Resume trip", { vm.setActive(true) }, Modifier.weight(1f))
            SecondaryButton("Rename", { renaming = !renaming }, Modifier.weight(1f))
        }
        if (renaming) {
            var n by remember { mutableStateOf(v.trip.name) }
            Spacer(Modifier.height(Space.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                SoftField(n, { n = it }, "Trip name", Modifier.weight(1f))
                PrimaryButton("Save", { vm.rename(n); renaming = false }, enabled = n.isNotBlank())
            }
        }
        Spacer(Modifier.height(Space.s))
        if (!confirmDelete) SecondaryButton("Delete trip", { confirmDelete = true }, Modifier.fillMaxWidth(), accent = c.textDim)
        else Card(Modifier.fillMaxWidth(), tint = c.strain) {
            Column {
                Text("Delete \"${v.trip.name}\"?", style = KineticType.bodyStrong, color = c.text)
                Text("Only the trip goes. Its rides stay in your log.", style = KineticType.label, color = c.textDim)
                Spacer(Modifier.height(Space.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    PrimaryButton("Delete", { vm.delete(onBack) }, Modifier.weight(1f))
                    SecondaryButton("Keep", { confirmDelete = false }, Modifier.weight(1f))
                }
            }
        }

        if (share && a.legs.isNotEmpty()) ShareDialog({ share = false }, v.trip.name) { hide -> tripCard(v, hide) }
    }
}

@Composable
private fun statGrid(cells: List<Pair<String, String>>, startReveal: Int) {
    val c = Kinetic.colors
    cells.chunked(3).forEachIndexed { i, row ->
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(bottom = Space.s).reveal(startReveal + i)) {
            row.forEach { (k, v) ->
                Card(Modifier.weight(1f), padding = Space.m) {
                    Column { Text(k, style = KineticType.micro, color = c.textFaint, maxLines = 1); Text(v, style = KineticType.headline, color = c.text, maxLines = 1) }
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private fun tripStats(a: TripAnalysis): List<Pair<String, String>> = buildList {
    add("Total climb" to "${a.gainM.toInt()} m")
    add("Descent" to "${a.lossM.toInt()} m")
    a.highestM?.let { add("Highest" to "${it.toInt()} m") }
    a.topSpeedMps?.let { add("Top speed" to "${Pace.speed(it)} km/h" + (a.topSpeedDay?.let { d -> " · D$d" } ?: "")) }
    add("Moving avg" to "${Pace.speed(a.avgMovingMps)} km/h")
    a.longestDay?.let { add("Longest day" to "${Pace.km(it.distanceM)} km") }
    add("Non-stop best" to "${Pace.km(a.longestNonStopM)} km")
    add("Farthest out" to "${Pace.km(a.farthestM)} km")
    add("Total time" to spanText(a.spanMs))
    a.maxLeanDeg?.let { add("Max lean (est.)" to "${it.toInt()}°") }
    if (a.corners > 0) add("Corners" to "${a.corners}")
    add("Stops" to "${a.stops}")
    a.maxGradePct?.let { add("Steepest" to "%.1f %%".format(it)) }
    a.twistDegPerKm?.let { add("Twistiness" to "${it.toInt()}°/km") }
    a.lowestM?.let { add("Lowest" to "${it.toInt()} m") }
}

private fun spanText(ms: Long): String {
    val h = ms / 3_600_000
    return if (h >= 48) "${h / 24} d ${h % 24} h" else Pace.clock(ms)
}

/** Every leg on one canvas, coloured by its day; breaks between legs so nights aren't drawn as straight lines. */
private fun tripRoute(a: TripAnalysis): RouteData? {
    val pts = ArrayList<Fix>(); val day = ArrayList<Int>()
    a.days.forEach { d -> d.legs.forEach { l ->
        l.analysis.points.forEachIndexed { i, f -> pts += if (i == 0) f.copy(brk = true) else f; day += d.index - 1 }
    } }
    // A long trip has hundreds of thousands of fixes; a coarser line looks the same at this size.
    val shape = RouteShape.of(pts, if (pts.size > 20_000) 12.0 else 4.0) ?: return null
    return RouteData(shape.xs, shape.ys, shape.segStart, shape.idx.map { dayColor(day[it]) })
}

/** The whole trip's altitude against distance, each day in its colour. */
@Composable
private fun TripProfile(a: TripAnalysis, modifier: Modifier) {
    val c = Kinetic.colors
    val series = remember(a) {
        var off = 0.0
        a.days.flatMap { d -> d.legs.map { l ->
            val s = l.analysis
            val step = (s.alt.size / 400).coerceAtLeast(1)
            val pts = s.alt.indices.step(step).mapNotNull { i -> s.alt[i]?.let { (off + s.cumDist[i]) to it } }
            off += s.distanceM
            (d.index - 1) to pts
        } }
    }
    val total = a.distanceM.coerceAtLeast(1.0)
    val all = series.flatMap { it.second }.map { it.second }
    if (all.isEmpty()) return
    val lo = all.min(); val span = (all.max() - lo).coerceAtLeast(10.0)
    Canvas(modifier.semantics { contentDescription = "Elevation across the trip" }) {
        series.forEach { (di, pts) ->
            if (pts.size < 2) return@forEach
            val col = dayColor(di)
            val line = Path(); val fill = Path()
            pts.forEachIndexed { i, (x, y) ->
                val px = (x / total * size.width).toFloat(); val py = size.height - ((y - lo) / span * size.height * 0.9).toFloat()
                if (i == 0) { line.moveTo(px, py); fill.moveTo(px, size.height); fill.lineTo(px, py) } else { line.lineTo(px, py); fill.lineTo(px, py) }
            }
            fill.lineTo((pts.last().first / total * size.width).toFloat(), size.height); fill.close()
            drawPath(fill, Brush.verticalGradient(listOf(col.copy(alpha = 0.35f), col.copy(alpha = 0.02f))))
            drawPath(line, col, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
        drawLine(c.line, Offset(0f, size.height), Offset(size.width, size.height), 1f)
    }
}

/** The trip as a share card: all days in their colours, trimmed at every start and end. */
private fun tripCard(v: TripView, hideM: Double): Pair<ShareCardData, String> {
    val a = v.analysis
    val legs = ArrayList<List<Fix>>(); val days = ArrayList<Int>()
    a.days.forEach { d -> d.legs.forEach { l ->
        val (t, _) = ShareCard.trimEnds(listOf(l.analysis.points), listOf(null), hideM)
        t.firstOrNull()?.let { legs += it; days += d.index - 1 }
    } }
    var off = 0.0
    val profile = a.legs.flatMap { l ->
        val s = l.analysis; val step = (s.alt.size / 300).coerceAtLeast(1)
        s.alt.indices.step(step).mapNotNull { i -> s.alt[i]?.let { (off + s.cumDist[i]) to it } }.also { off += s.distanceM }
    }
    val from = a.days.first().date; val to = a.days.last().date
    val dates = if (from == to) from.format(DateTimeFormatter.ofPattern("d MMM yyyy")) else "${from.format(dShort)} – ${to.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}"
    val stats = listOfNotNull(
        "Days" to "${a.days.size}",
        "Riding" to Pace.clock(a.movingMs),
        "Climb" to "${a.gainM.toInt()} m",
        a.highestM?.let { "Highest" to "${it.toInt()} m" },
        a.topSpeedMps?.let { "Top" to "${Pace.speed(it)} km/h" },
        "Farthest" to "${Pace.km(a.farthestM)} km",
    ).take(6)
    val data = ShareCardData("ROAD TRIP · ${a.days.size} DAY${if (a.days.size == 1) "" else "S"}", v.trip.name, dates, Pace.km(a.distanceM) to "km", stats, legs, legs.map { null }, true, profile, days)
    val text = buildString {
        append(v.trip.name).append(" · ").append(dates).append('\n')
        append(Pace.km(a.distanceM)).append(" km over ").append(a.days.size).append(" day").append(if (a.days.size == 1) "" else "s")
        append(" · ").append(Pace.clock(a.movingMs)).append(" riding · ").append(a.gainM.toInt()).append(" m climbed")
        a.highestM?.let { append(" · highest ").append(it.toInt()).append(" m") }
        a.days.forEach { d -> append("\nDay ").append(d.index).append(": ").append(Pace.km(d.distanceM)).append(" km") }
        append("\nRecorded with Kinetic")
    }
    return data to text
}
