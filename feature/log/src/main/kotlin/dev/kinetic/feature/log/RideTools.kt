package dev.kinetic.feature.log

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.kinetic.analytics.Pace
import dev.kinetic.analytics.Ride
import dev.kinetic.analytics.RideStats
import dev.kinetic.analytics.Sport
import dev.kinetic.analytics.TrackAnalysis
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Segmented
import dev.kinetic.designsystem.SelectChip
import dev.kinetic.designsystem.SoftField
import dev.kinetic.designsystem.SoftSwitch
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.reveal
import dev.kinetic.local.SavedTrack
import dev.kinetic.local.TripSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val cardDate = DateTimeFormatter.ofPattern("EEE d MMM yyyy")

/** The rider's numbers: lean, corners, twistiness, stops, climbs and time at speed. GPS-only; lean is an estimate. */
@Composable
fun RiderStats(a: TrackAnalysis, st: RideStats) {
    val c = Kinetic.colors
    SectionLabel("Rider stats", trailing = st.twistLabel)
    val cells = buildList {
        add("Top speed" to "${Pace.speed(st.topSpeedMps)} km/h")
        add("Moving avg" to "${Pace.speed(st.avgMovingMps)} km/h")
        add("Stops" to (if (st.stops.isEmpty()) "None" else "${st.stops.size} · ${Pace.clock(st.stops.sumOf { it.ms })}"))
        add("Longest non-stop" to "${Pace.km(st.longestNonStopM)} km")
        if (st.maxLeanDeg != null) {
            add("Max lean (est.)" to "${st.maxLeanDeg!!.toInt()}°")
            add("Left · right" to "${st.maxLeanLeftDeg?.toInt() ?: "–"}° · ${st.maxLeanRightDeg?.toInt() ?: "–"}°")
            add("Corners" to "${st.corners}")
        }
        st.twistDegPerKm?.let { add("Twistiness" to "${it.toInt()}°/km") }
        st.highestM?.let { add("Highest" to "${it.toInt()} m") }
        st.lowestM?.let { add("Lowest" to "${it.toInt()} m") }
        st.maxGradePct?.let { add("Steepest climb" to "%.1f %%".format(it)) }
        add("Descent" to (if (a.alt.any { it != null }) "${a.lossM.toInt()} m" else "–"))
    }
    cells.chunked(3).forEachIndexed { i, row ->
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(bottom = Space.s).reveal(5 + i)) {
            row.forEach { (k, v) ->
                Card(Modifier.weight(1f), padding = Space.m) {
                    Column { Text(k, style = KineticType.micro, color = c.textFaint, maxLines = 1); Text(v, style = KineticType.headline, color = c.text, maxLines = 1) }
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    if (st.maxLeanDeg != null) Text(
        "Lean is estimated from speed and how fast you turned (GPS), good to a few degrees on smooth corners. It is not measured.",
        style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(bottom = Space.s),
    )
    SpeedBands(st.bands)
}

/** Moving time per speed band, as horizontal bars. */
@Composable
fun SpeedBands(bands: List<dev.kinetic.analytics.SpeedBand>) {
    val c = Kinetic.colors
    val total = bands.sumOf { it.ms }.takeIf { it > 0 } ?: return
    Card(Modifier.fillMaxWidth().padding(bottom = Space.s)) {
        Column {
            Text("Time at speed", style = KineticType.bodyStrong, color = c.text)
            Spacer(Modifier.height(Space.s))
            bands.forEach { b ->
                val f = b.ms.toFloat() / total
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text("${b.label} km/h", style = KineticType.micro, color = c.textDim, modifier = Modifier.width(84.dp))
                    Box(Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(5.dp)).background(c.text.copy(alpha = 0.05f))) {
                        Box(Modifier.fillMaxWidth(f.coerceAtLeast(0.01f)).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(c.accent.copy(alpha = 0.25f + 0.5f * f)))
                    }
                    Text(Pace.clock(b.ms), style = KineticType.figure, color = c.text, modifier = Modifier.width(64.dp).padding(start = Space.s))
                }
            }
        }
    }
}

/** Sport switch, trips and sharing for a recorded route. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RouteActions(
    t: SavedTrack, title: String, trips: List<TripSummary>, inTrips: List<String>,
    onSport: (Sport) -> Unit, onToggleTrip: (String) -> Unit, onNewTrip: (String) -> Unit,
) {
    val c = Kinetic.colors
    var share by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    val ctx = LocalContext.current

    Spacer(Modifier.height(Space.m))
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        PrimaryButton("Share", { share = true }, Modifier.weight(1f))
        SecondaryButton("Export GPX", { exportGpx(t, title, ctx) }, Modifier.weight(1f))
    }

    SectionLabel("Recorded as", trailing = "tap to change")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Sport.entries.forEach { s -> SelectChip(s.label, t.analysis.sport == s, { if (t.analysis.sport != s) onSport(s) }) }
    }
    Text("Changing it recomputes speeds, efforts and records for this ride.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = 4.dp))

    if (t.analysis.sport == Sport.RIDE || t.analysis.sport == Sport.MOTO || trips.isNotEmpty()) {
        SectionLabel("Road trips", trailing = if (inTrips.isEmpty()) null else "in ${inTrips.size}")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            trips.forEach { tr -> SelectChip(tr.name, tr.id in inTrips, { onToggleTrip(tr.id) }) }
            SelectChip("+ New trip", naming, { naming = !naming })
        }
        if (naming) {
            Spacer(Modifier.height(Space.s))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                SoftField(newName, { newName = it }, "Trip name, e.g. Spiti 2026", Modifier.weight(1f))
                PrimaryButton("Add", { onNewTrip(newName); newName = ""; naming = false }, enabled = newName.isNotBlank())
            }
        }
    }

    if (share) ShareDialog({ share = false }, title) { hide -> rideCard(t, title, hide) }
}

private fun exportGpx(t: SavedTrack, title: String, ctx: android.content.Context) {
    val name = Sharing.fileName(title, t.analysis.points.first().t)
    Sharing.gpx(ctx, Gpx.of(title, listOf(title to t.analysis.points)), name)
}

/** A single ride as a card. [hideM] trims the ends for privacy. */
fun rideCard(t: SavedTrack, title: String, hideM: Double): Pair<ShareCardData, String> {
    val a = t.analysis
    val st = Ride.stats(a)
    val pace = a.sport.usesPace
    val (legs, speeds) = ShareCard.trimEnds(listOf(a.points), listOf(a.speed), hideM)
    val hasAlt = a.alt.any { it != null }
    val date = Instant.ofEpochMilli(a.points.first().t).atZone(ZoneId.systemDefault()).format(cardDate)
    val stats = buildList {
        add("Moving" to Pace.clock(a.movingMs))
        add((if (pace) "Pace" else "Avg") to (if (pace) "${Pace.pace(a.paceSecPerKm)} /km" else "${Pace.speed(a.avgSpeedMps)} km/h"))
        if (!pace) add("Top" to "${Pace.speed(st.topSpeedMps)} km/h")
        if (hasAlt) add("Climb" to "${a.gainM.toInt()} m")
        if (a.sport.motor && st.maxLeanDeg != null) add("Lean est." to "${st.maxLeanDeg!!.toInt()}°")
        st.highestM?.takeIf { hasAlt }?.let { add("Highest" to "${it.toInt()} m") }
    }.take(6)
    val profile = if (!hasAlt) emptyList() else a.alt.indices.mapNotNull { i -> a.alt[i]?.let { a.cumDist[i] to it } }
    val data = ShareCardData(a.sport.noun.uppercase(), title, date, Pace.km(a.distanceM) to "km", stats, legs, speeds, false, profile)
    val text = buildString {
        append(title).append(" · ").append(date).append('\n')
        append(Pace.km(a.distanceM)).append(" km in ").append(Pace.clock(a.movingMs))
        if (pace) append(" · ").append(Pace.pace(a.paceSecPerKm)).append(" /km")
        else append(" · avg ").append(Pace.speed(a.avgSpeedMps)).append(" km/h · top ").append(Pace.speed(st.topSpeedMps)).append(" km/h")
        if (hasAlt) append(" · ").append(a.gainM.toInt()).append(" m climb")
        append("\nRecorded with Kinetic")
    }
    return data to text
}

/**
 * Preview and share: Story, Post or a transparent Sticker to lay over a photo; the route ends are hidden by default so
 * a card never shows where you live. Also shares a plain-text summary (WhatsApp).
 */
@Composable
fun ShareDialog(onDismiss: () -> Unit, title: String, build: (hideM: Double) -> Pair<ShareCardData, String>) {
    val c = Kinetic.colors
    val ctx = LocalContext.current
    var format by remember { mutableStateOf(CardFormat.STORY) }
    var hide by remember { mutableStateOf(true) }
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var text by remember { mutableStateOf("") }
    LaunchedEffect(format, hide) {
        val (b, s) = withContext(Dispatchers.Default) { val (d, s) = build(if (hide) 300.0 else 0.0); ShareCard.render(d, format) to s }
        bmp = b; text = s
    }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Card(Modifier.fillMaxWidth().padding(Space.l), padding = Space.l) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Share", style = KineticType.headline, color = c.text)
                Spacer(Modifier.height(Space.m))
                Segmented(CardFormat.entries.map { it.label }, format.ordinal, { format = CardFormat.entries[it] }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(Space.m))
                Box(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp).aspectRatio(format.w.toFloat() / format.h).align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(14.dp)).background(if (format == CardFormat.STICKER) c.textFaint.copy(alpha = 0.35f) else c.text.copy(alpha = 0.04f)),
                    contentAlignment = Alignment.Center,
                ) {
                    val b = bmp
                    if (b == null) Text("Drawing…", style = KineticType.label, color = c.textDim)
                    else Image(remember(b) { b.asImageBitmap() }, "Preview of the share card", Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(Space.m))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Hide start and finish", style = KineticType.bodyStrong, color = c.text)
                        Text("Leaves out the first and last 300 m of each ride", style = KineticType.micro, color = c.textFaint)
                    }
                    SoftSwitch(hide, { hide = it })
                }
                Spacer(Modifier.height(Space.l))
                PrimaryButton("Share image", { bmp?.let { Sharing.image(ctx, it, text, Sharing.fileName(title, System.currentTimeMillis()) + "-" + format.name.lowercase()) } }, Modifier.fillMaxWidth(), enabled = bmp != null)
                Spacer(Modifier.height(Space.s))
                SecondaryButton("Share as text (WhatsApp)", { if (text.isNotEmpty()) Sharing.text(ctx, text) }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(Space.s))
                SecondaryButton("Close", onDismiss, Modifier.fillMaxWidth(), accent = c.textDim)
            }
        }
    }
}
