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
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kinetic.analytics.ActivityLoad
import dev.kinetic.analytics.ActivityTypes
import dev.kinetic.analytics.Category
import dev.kinetic.analytics.Origin
import dev.kinetic.analytics.Verdict
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Figure
import dev.kinetic.designsystem.HrStrip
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

private val dayTime = DateTimeFormatter.ofPattern("EEE d MMM · HH:mm")
private val shortDay = DateTimeFormatter.ofPattern("d MMM")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActivityRoute(onBack: () -> Unit, onEdit: (String) -> Unit, vm: ActivityViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    val u = ui
    DetailScaffold(u?.activity?.label ?: "Activity", onBack, c.strain) {
        if (u == null) { Text("This session is no longer available.", style = KineticType.label, color = c.textDim); return@DetailScaffold }
        val a = u.activity
        val zone = ZoneId.systemDefault()
        Column(Modifier.reveal(1)) {
            Text(Instant.ofEpochMilli(a.startMs).atZone(zone).format(dayTime) + "–" + Instant.ofEpochMilli(a.endMs).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm")),
                style = KineticType.label, color = c.textDim)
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
                    Text(if (a.rejected) "It's hidden from your day. This only changes Kinetic, not Google Health." else "Confirm it so it counts in your ride history.",
                        style = KineticType.label, color = c.textDim)
                    Spacer(Modifier.height(Space.m))
                    if (a.rejected) SecondaryButton("Undo", { vm.verdict(null) }, Modifier.fillMaxWidth())
                    else Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        PrimaryButton("Yes, a ride", { vm.verdict(Verdict.CONFIRMED) }, Modifier.weight(1f))
                        SecondaryButton("No", { vm.verdict(Verdict.REJECTED) }, Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(Modifier.height(Space.l))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.reveal(2)) {
            StatCard("Duration", hm(a.minutes), Modifier.weight(1f))
            StatCard("Avg heart rate", (u.load?.avgHr ?: a.avgHr)?.let { "${it.toInt()} bpm" }, Modifier.weight(1f))
            StatCard("Load", u.load?.score?.toString(), Modifier.weight(1f))
        }

        if (u.hr.size >= 2) {
            SectionLabel("Heart rate", trailing = u.load?.let { "peak ${it.maxHr.toInt()} bpm" })
            Card(Modifier.fillMaxWidth().reveal(3)) {
                Column {
                    HrStrip(u.hr, a.startMs - 5 * 60_000L, a.endMs + 5 * 60_000L, c.heart, Modifier.fillMaxWidth().height(120.dp), gapMs = 5 * 60_000L)
                    u.load?.let { ZoneBars(it, Modifier.padding(top = Space.l)) }
                }
            }
        } else {
            Spacer(Modifier.height(Space.l))
            Text("No heart-rate readings for this session, so load can't be calculated.", style = KineticType.label, color = c.textFaint)
        }

        // Relabel and rate (logged sessions go through the editor; band sessions are annotated locally).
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
                        ActivityTypes.common.take(10).forEach { d -> SelectChip(d.label, d.type == a.type, { vm.annotate(type = d.type); relabel = false }, color = c.strain) }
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

        // History of the same activity
        if (u.history.size > 1) {
            SectionLabel("Your ${a.label.lowercase()}", trailing = "last ${u.history.size} sessions")
            Card(Modifier.fillMaxWidth()) {
                Column {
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

        SectionLabel("How load is calculated")
        Card(Modifier.fillMaxWidth()) {
            Text(
                "Minutes in each heart-rate-reserve zone (50–60, 60–70, 70–80, 80–90 and 90 %+) are weighted 1 to 5 and added up " +
                    "(Edwards, 1993). Reserve uses your resting heart rate" + (u.restHr?.let { " (${it.toInt()} bpm, 60-day median)" } ?: " (not known yet)") +
                    " and the highest heart rate in your last 180 days" + (u.maxHr?.let { " (${it.toInt()} bpm)" } ?: " (not known yet)") +
                    ". Gaps over 2 minutes count as 2 minutes. Activity load v${ActivityLoad.VERSION}; it describes effort, it is not a medical measure.",
                style = KineticType.body, color = c.textDim,
            )
        }
        if (a.category == Category.RACKET && a.origin == Origin.AUTO) {
            Text("Tip: log badminton yourself and Kinetic merges it with what the band measured.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.m))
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
            Figure(value, style = KineticType.headline.copy(fontFeatureSettings = "tnum"), missingReason = "not available")
        }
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
    }
}
