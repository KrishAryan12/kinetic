package dev.kinetic.feature.log

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.kinetic.analytics.ActivityTypes
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.RoundButton
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.SelectChip
import dev.kinetic.designsystem.SoftField
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.pressable
import dev.kinetic.designsystem.reveal
import dev.kinetic.feature.today.DetailScaffold
import dev.kinetic.health.LogKind
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun EditorRoute(onDone: () -> Unit, vm: EditorViewModel = hiltViewModel()) {
    val c = Kinetic.colors
    val kind by vm.kind.collectAsState()
    val loaded by vm.loaded.collectAsState()
    val title = when (kind) { LogKind.ACTIVITY -> if (vm.id == null) "Log activity" else "Edit activity"; LogKind.MEAL -> if (vm.id == null) "Log a meal" else "Edit meal"; LogKind.WATER -> "Water" }
    val glow = when (kind) { LogKind.ACTIVITY -> c.strain; LogKind.MEAL -> c.food; LogKind.WATER -> c.stageRem }
    DetailScaffold(title, onDone, glow) {
        if (!loaded) { Text("Loading…", style = KineticType.label, color = c.textDim); return@DetailScaffold }
        val start by vm.startMs.collectAsState()
        val minutes by vm.minutes.collectAsState()
        var picking by remember { mutableStateOf(false) }

        when (kind) {
            LogKind.ACTIVITY -> {
                val type by vm.type.collectAsState()
                var showAll by remember { mutableStateOf(false) }
                SectionLabel("What", Modifier.reveal(1))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.reveal(1)) {
                    val shown = if (showAll) ActivityTypes.common else ActivityTypes.common.take(6).let { l -> if (l.none { it.type == type }) l + ActivityTypes.common.filter { it.type == type } else l }
                    shown.forEach { d -> SelectChip(d.label, d.type == type, { vm.type.value = d.type }, color = c.strain) }
                    SelectChip(if (showAll) "Fewer" else "More…", false, { showAll = !showAll })
                }
            }
            LogKind.MEAL -> {
                val name by vm.title.collectAsState()
                val kcal by vm.kcal.collectAsState()
                val mt by vm.mealType.collectAsState()
                SectionLabel("What", Modifier.reveal(1))
                SoftField(name, { vm.title.value = it.take(60) }, "e.g. Dal, rice and salad", Modifier.reveal(1))
                Spacer(Modifier.height(Space.s))
                SoftField(kcal, { vm.kcal.value = it.take(6) }, "Calories (optional)", Modifier.reveal(1), number = true)
                Spacer(Modifier.height(Space.m))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.reveal(2)) {
                    LogModel.mealTypes.forEach { (k, label) -> SelectChip(label, k == mt, { vm.mealType.value = k }, color = c.food) }
                }
            }
            LogKind.WATER -> {
                val ml by vm.ml.collectAsState()
                SectionLabel("How much", Modifier.reveal(1))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.reveal(1)) {
                    LogModel.waterAmounts.forEach { a -> SelectChip("$a ml", ml == a.toString(), { vm.ml.value = a.toString() }, color = c.stageRem) }
                }
                Spacer(Modifier.height(Space.s))
                SoftField(ml, { vm.ml.value = it.take(5) }, "Millilitres", number = true)
            }
        }

        SectionLabel("When", Modifier.reveal(3))
        Card(Modifier.fillMaxWidth().reveal(3)) {
            Column {
                val zone = ZoneId.systemDefault()
                val st = Instant.ofEpochMilli(start).atZone(zone)
                val today = vm.today()
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    listOf(0L to "Today", 1L to "Yesterday", 2L to "2 days ago").forEach { (back, label) ->
                        val d = today.minusDays(back)
                        SelectChip(label, st.toLocalDate() == d, { vm.setStart(d, st.hour, st.minute) })
                    }
                }
                Spacer(Modifier.height(Space.m))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Started", style = KineticType.micro, color = c.textDim)
                        Text(st.format(DateTimeFormatter.ofPattern("HH:mm")), style = KineticType.hero, color = c.text,
                            modifier = Modifier.pressable({ picking = true }, "Change start time"))
                    }
                    if (kind == LogKind.ACTIVITY) Column(horizontalAlignment = Alignment.End) {
                        Text("Ends", style = KineticType.micro, color = c.textDim)
                        Text(Instant.ofEpochMilli(start + minutes * 60_000L).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm")), style = KineticType.headline, color = c.textDim)
                    }
                }
                if (kind == LogKind.ACTIVITY) {
                    Spacer(Modifier.height(Space.m))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RoundButton("−", "5 minutes shorter", { vm.setMinutes(minutes - 5) })
                        Text(hm(minutes), style = KineticType.headline, color = c.text, modifier = Modifier.weight(1f).padding(horizontal = Space.m), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        RoundButton("+", "5 minutes longer", { vm.setMinutes(minutes + 5) })
                    }
                    Spacer(Modifier.height(Space.s))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        LogModel.durations.forEach { m -> SelectChip(hm(m), m == minutes, { vm.setMinutes(m) }) }
                    }
                }
            }
        }

        if (kind == LogKind.ACTIVITY) {
            val rpe by vm.rpe.collectAsState()
            SectionLabel("Effort", Modifier.reveal(4), trailing = LogModel.rpeText(rpe))
            RpePicker(rpe, { vm.rpe.value = it }, Modifier.reveal(4))
        }
        if (kind != LogKind.WATER) {
            val notes by vm.notes.collectAsState()
            SectionLabel("Notes", Modifier.reveal(5))
            SoftField(notes, { vm.notes.value = it.take(500) }, if (kind == LogKind.ACTIVITY) "Doubles, 3 games, knee felt fine…" else "Optional", Modifier.reveal(5), singleLine = false)
        }

        Spacer(Modifier.height(Space.xl))
        PrimaryButton(if (vm.id == null) "Save" else "Save changes", { vm.save(onDone) }, Modifier.fillMaxWidth(), enabled = vm.canSave())
        if (vm.id != null) {
            Spacer(Modifier.height(Space.s))
            var confirm by remember { mutableStateOf(false) }
            SecondaryButton(if (confirm) "Tap again to delete" else "Delete", { if (confirm) vm.delete(onDone) else confirm = true }, Modifier.fillMaxWidth(), accent = c.bad)
        }

        if (picking) {
            val zone = ZoneId.systemDefault()
            val st = Instant.ofEpochMilli(start).atZone(zone)
            val state = rememberTimePickerState(st.hour, st.minute, is24Hour = true)
            AlertDialog(
                onDismissRequest = { picking = false },
                containerColor = c.surfaceRaised,
                confirmButton = { Text("Set", style = KineticType.button, color = c.text, modifier = Modifier.pressable({ vm.setStart(st.toLocalDate(), state.hour, state.minute); picking = false }, "Set time").padding(12.dp)) },
                dismissButton = { Text("Cancel", style = KineticType.button, color = c.textDim, modifier = Modifier.pressable({ picking = false }, "Cancel").padding(12.dp)) },
                text = {
                    TimePicker(state, colors = TimePickerDefaults.colors(
                        clockDialColor = c.surfaceHigh, selectorColor = c.recovery, containerColor = c.surfaceRaised,
                        timeSelectorSelectedContainerColor = c.recovery.copy(alpha = 0.22f),
                        timeSelectorSelectedContentColor = c.text,
                        clockDialSelectedContentColor = c.base,
                    ))
                },
            )
        }
    }
}

@Composable
private fun RpePicker(value: Int?, onPick: (Int) -> Unit, modifier: Modifier) {
    val c = Kinetic.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (1..10).forEach { n ->
            val sel = value != null && n <= value
            val col = when { n <= 3 -> c.recovery; n <= 6 -> c.food; n <= 8 -> c.strain; else -> c.strainDeep }
            Box(
                Modifier.weight(1f).height(44.dp).pressable({ onPick(n) }, "Effort $n of 10", scale = 0.9f, role = Role.RadioButton)
                    .clip(Radius.pill).background(if (sel) col.copy(alpha = 0.85f) else c.surface).border(1.dp, if (value == n) c.text.copy(alpha = 0.6f) else c.line, Radius.pill),
                contentAlignment = Alignment.Center,
            ) { Text("$n", style = KineticType.label, color = if (sel) c.base else c.textDim) }
        }
    }
}
