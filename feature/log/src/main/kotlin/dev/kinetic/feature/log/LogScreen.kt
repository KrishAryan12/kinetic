package dev.kinetic.feature.log

import androidx.compose.animation.core.animateFloat

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kinetic.analytics.Verdict
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Chip
import dev.kinetic.designsystem.KIcons
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SelectChip
import dev.kinetic.designsystem.SoftField
import dev.kinetic.designsystem.SoftSwitch
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.Tone
import dev.kinetic.designsystem.UndoBar
import dev.kinetic.designsystem.pressable
import dev.kinetic.designsystem.reveal
import dev.kinetic.feature.today.Ambient
import dev.kinetic.feature.today.LoadingState
import dev.kinetic.health.LogKind
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class LogNav(
    val newActivity: (type: String?) -> Unit,
    val newMeal: () -> Unit,
    val editLog: (id: String) -> Unit,
    val openActivity: (key: String) -> Unit,
    val live: () -> Unit = {},
    val record: () -> Unit = {},
    val trips: () -> Unit = {},
)

@Composable
fun LogRoute(nav: LogNav, vm: LogViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val u = ui ?: return LoadingState("Opening your logs…")
    LogScreen(u, nav, vm)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogScreen(u: LogUi, nav: LogNav, vm: LogViewModel) {
    val c = Kinetic.colors
    var showHidden by remember { mutableStateOf(false) }
    var undoKey by remember { mutableStateOf<String?>(null) }
    Ambient(c.strain) { Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
            Spacer(Modifier.height(Space.xl))
            dev.kinetic.designsystem.Eyebrow("What your band can't know", Modifier.reveal(0))
            Spacer(Modifier.height(6.dp))
            Text("Log", style = KineticType.title, color = c.text, modifier = Modifier.semantics { heading() }.reveal(0))
            Spacer(Modifier.height(Space.l))

            // Record leads: GPS route, live pace and heart rate.
            RecordHero(Modifier.fillMaxWidth().reveal(0), nav.record)
            Spacer(Modifier.height(Space.s))
            // Quick actions: two large, two small.
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.reveal(1)) {
                QuickTile("Badminton", "Log a session", c.strain, Modifier.weight(1f), KIcons.Activity) { nav.newActivity("BADMINTON") }
                QuickTile("Activity", "Any other sport", c.recovery, Modifier.weight(1f), KIcons.Timeline) { nav.newActivity(null) }
            }
            Spacer(Modifier.height(Space.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.reveal(2)) {
                QuickTile("Meal", "Photo, barcode or type", c.food, Modifier.weight(1f), KIcons.Meal) { nav.newMeal() }
                WaterTile(Modifier.weight(1f), vm::water)
            }
            Spacer(Modifier.height(Space.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.reveal(2)) {
                QuickTile("Live heart rate", "Stream from your band", c.heart, Modifier.weight(1f), KIcons.Heart) { nav.live() }
                QuickTile("Road trips", "Rides across days", c.accent, Modifier.weight(1f), KIcons.Explore) { nav.trips() }
            }

            // Tags
            SectionLabel("Today's tags", Modifier.reveal(3), trailing = "Explore compares days with and without them")
            var adding by remember { mutableStateOf(false) }
            var newTag by remember { mutableStateOf("") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.reveal(3)) {
                u.tags.forEach { t -> SelectChip(t, t in u.marked, { vm.toggleTag(t, t !in u.marked) }, color = c.sleep) }
                SelectChip("+ New", false, { adding = !adding })
            }
            if (adding) {
                Spacer(Modifier.height(Space.s))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    SoftField(newTag, { newTag = it.take(24) }, "Tag name", Modifier.weight(1f))
                    SecondaryButton("Add", { if (newTag.isNotBlank()) { vm.addTag(newTag); newTag = ""; adding = false } })
                }
            }

            // Write-back
            SectionLabel("Google Health", Modifier.reveal(4))
            Card(Modifier.fillMaxWidth().reveal(4)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Save my logs to Google Health", style = KineticType.bodyStrong, color = c.text)
                            Text(
                                if (u.writeBack) "Activities, meals and water you log here are also saved to your Google Health account."
                                else "Off. Your logs stay on this phone only.",
                                style = KineticType.label, color = c.textDim,
                            )
                        }
                        SoftSwitch(u.writeBack, vm::setWriteBack)
                    }
                    if (u.writeBack) {
                        Spacer(Modifier.height(Space.s))
                        Text(
                            "Kinetic asks Google for write-only access to exercise and nutrition. Effort, notes on detected sessions and tags never leave the phone." +
                                if (u.fake) " Fake data is on, so nothing is actually sent." else "",
                            style = KineticType.micro, color = c.textFaint,
                        )
                        if (u.pending > 0 || u.writeDeclined) {
                            Spacer(Modifier.height(Space.s))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (u.writeDeclined) "Write access was declined." else "${u.pending} waiting to upload",
                                    style = KineticType.label, color = c.warn, modifier = Modifier.weight(1f))
                                Text("Retry", style = KineticType.label, color = c.text, modifier = Modifier.pressable(vm::retryWrites, "Retry uploading").padding(8.dp))
                            }
                        }
                    }
                }
            }

            // Recent. Rides marked "not a ride" leave this list at once; an undo bar shows for a few seconds and
            // "Show hidden" brings them back for review.
            val hidden = u.entries.count { it.rejected }
            val shown = u.entries.filter { !it.rejected || showHidden }
            SectionLabel("Last 7 days", Modifier.reveal(5), trailing = "${u.entries.size - hidden}")
            if (shown.isEmpty()) Text("Nothing logged or detected yet.", style = KineticType.label, color = c.textFaint)
            shown.forEachIndexed { i, e -> androidx.compose.runtime.key(e.key) { EntryRow(e, Modifier.reveal(6 + minOf(i, 8)), nav, vm) { undoKey = e.key } } }
            if (hidden > 0) Text(if (showHidden) "Hide the $hidden marked not a ride" else "Show $hidden marked not a ride", style = KineticType.label, color = c.textDim,
                modifier = Modifier.pressable({ showHidden = !showHidden }, "Toggle hidden").padding(vertical = Space.m))
            Spacer(Modifier.height(110.dp))
        }
        UndoBar(undoKey?.let { "Hidden from your day" }, onUndo = { undoKey?.let { vm.verdict(it, null) }; undoKey = null }, onTimeout = { undoKey = null },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp))
    } }
}

@Composable
private fun QuickTile(title: String, sub: String, color: Color, modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val c = Kinetic.colors
    Card(modifier.height(108.dp), onClick = onClick, label = "Log $title", padding = Space.l, shape = Radius.tile, tint = color) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            androidx.compose.material3.Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
            Column {
                Text(title, style = KineticType.headline, color = c.text)
                Text(sub, style = KineticType.micro, color = c.textDim)
            }
        }
    }
}

@Composable
private fun WaterTile(modifier: Modifier, onWater: (Int) -> Unit) {
    val c = Kinetic.colors
    Card(modifier.height(108.dp), padding = Space.m, shape = Radius.tile, tint = c.stageRem) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Text("Water", style = KineticType.headline, color = c.text, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(250, 500).forEach { ml ->
                    Box(Modifier.weight(1f).height(40.dp).clip(Radius.pill).background(c.stageRem.copy(alpha = 0.16f)).pressable({ onWater(ml) }, "Log $ml ml water", scale = 0.92f),
                        contentAlignment = Alignment.Center) { Text("+$ml", style = KineticType.label, color = c.text) }
                }
            }
        }
    }
}

private val timeFmt = DateTimeFormatter.ofPattern("EEE HH:mm")

@Composable
private fun EntryRow(e: Entry, modifier: Modifier, nav: LogNav, vm: LogViewModel, onRejected: () -> Unit) {
    val c = Kinetic.colors
    val dot = when (e.kind) { LogKind.ACTIVITY -> c.strain; LogKind.MEAL -> c.food; LogKind.WATER -> c.stageRem }
    val open = { if (e.kind == LogKind.ACTIVITY) nav.openActivity(e.key) else nav.editLog(e.key.removePrefix("l:")) }
    Card(modifier.fillMaxWidth().padding(bottom = Space.s), onClick = open, label = "Open ${e.title}", padding = Space.m, shape = Radius.tile) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(Radius.pill).background(if (e.rejected) c.textFaint else dot))
                Column(Modifier.weight(1f).padding(start = Space.m)) {
                    Text(e.title + if (e.rejected) " · not a ride" else "", style = KineticType.bodyStrong, color = if (e.rejected) c.textFaint else c.text)
                    Text(Instant.ofEpochMilli(e.startMs).atZone(ZoneId.systemDefault()).format(timeFmt) + " · " + e.detail, style = KineticType.micro, color = c.textDim)
                }
                StatusChip(e.status)
            }
            if (e.needsConfirm) {
                Spacer(Modifier.height(Space.s))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Text("Was this a ride?", style = KineticType.label, color = c.text, modifier = Modifier.weight(1f))
                    SelectChip("Yes", false, { vm.verdict(e.key, Verdict.CONFIRMED) }, color = c.ok)
                    SelectChip("No", false, { vm.verdict(e.key, Verdict.REJECTED); onRejected() }, color = c.bad)
                }
            }
            if (e.rejected) Text("Undo", style = KineticType.label, color = c.textDim, modifier = Modifier.padding(top = 6.dp).pressable({ vm.verdict(e.key, null) }, "Undo"))
        }
    }
}

@Composable
fun StatusChip(s: WriteStatus) {
    when (s) {
        WriteStatus.BAND -> Unit
        WriteStatus.LOCAL -> Chip("Phone only")
        WriteStatus.PENDING, WriteStatus.REMOVING -> Chip("Uploading", Tone.WARN)
        WriteStatus.SAVED -> Chip("Saved", Tone.OK)
        WriteStatus.FAILED -> Chip("Not saved", Tone.BAD)
    }
}

/** The big Record entry: an animated route sketch behind the call to action. */
@Composable
private fun RecordHero(modifier: Modifier, onClick: () -> Unit) {
    val c = Kinetic.colors
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "hero")
    val k by t.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(4200, easing = androidx.compose.animation.core.LinearEasing)), label = "k")
    dev.kinetic.designsystem.Card(modifier.height(118.dp), onClick = onClick, label = "Record an activity", padding = 0.dp) {
        Box(Modifier.fillMaxSize()) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.52f, h * 0.78f)
                    cubicTo(w * 0.62f, h * 0.95f, w * 0.72f, h * 0.30f, w * 0.80f, h * 0.45f)
                    cubicTo(w * 0.88f, h * 0.60f, w * 0.92f, h * 0.18f, w * 0.96f, h * 0.22f)
                }
                val m = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
                val seg = androidx.compose.ui.graphics.Path(); m.getSegment(0f, m.length * k, seg, true)
                drawPath(path, c.line, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                drawPath(seg, androidx.compose.ui.graphics.Brush.horizontalGradient(dev.kinetic.designsystem.RouteRamp.pace, startX = w * 0.5f, endX = w), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                m.getPosition(m.length * k).let { p -> drawCircle(c.accent.copy(alpha = 0.3f), 9.dp.toPx(), p); drawCircle(c.accentHi, 4.dp.toPx(), p) }
                drawCircle(c.ok, 4.dp.toPx(), androidx.compose.ui.geometry.Offset(w * 0.52f, h * 0.78f), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            }
            Column(Modifier.align(Alignment.CenterStart).padding(Space.l)) {
                Text("RECORD", style = KineticType.eyebrow, color = c.accent)
                Text("Run, walk, ride, hike", style = KineticType.headline, color = c.text)
                Text("GPS route · live pace · splits", style = KineticType.micro, color = c.textDim)
            }
        }
    }
}
