package dev.kinetic.feature.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kinetic.analytics.ExpPhase
import dev.kinetic.analytics.ExpVerdict
import dev.kinetic.analytics.ExploreResult
import dev.kinetic.analytics.Experiments
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.SelectChip
import dev.kinetic.designsystem.SoftField
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.pressable
import dev.kinetic.local.ExperimentView

private val outcomeKeys = listOf("hrv", "rhr", "recovery", "sleep_min", "deep_min", "rem_min", "sleep_eff", "awakenings", "bedtime", "steps")

@Composable
fun ExperimentsTab(r: ExploreResult, vm: ExploreViewModel) {
    val c = Kinetic.colors
    val list by vm.experiments.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val active = list.filter { !it.stopped && it.phaseToday != ExpPhase.DONE }
    val past = list - active.toSet()

    SectionLabel("Your experiments", trailing = "N-of-1")
    if (list.isEmpty() && !creating) {
        Card(Modifier.fillMaxWidth()) {
            Text("Test one change on yourself. First you live as usual for a baseline, then you do the thing and tick each day you did it. Kinetic compares your chosen outcome between the two blocks and tells you the size of the change, its uncertainty and whether it's clear.",
                style = KineticType.body, color = c.textDim)
        }
    }
    active.forEach { ExperimentCard(it, vm) }
    if (!creating) SecondaryButton("Start an experiment", { creating = true }, Modifier.fillMaxWidth().padding(top = Space.s))
    else NewExperiment(r, vm) { creating = false }
    if (past.isNotEmpty()) {
        SectionLabel("Finished")
        past.forEach { ExperimentCard(it, vm) }
    }
    SectionLabel("How results are judged")
    Text("Baseline days are compared with the intervention days you marked as done, each paired with the outcome ${"the next morning"} when the outcome is a morning measure. " +
        "The difference comes with a 95% confidence interval (Welch). \"Clear\" means p < 0.05 with at least ${Experiments.MIN_N} days on each side and at least 70% adherence. " +
        "One person, one run: a clear result is a strong hint, not proof. Re-running it is the best check. Experiments v${Experiments.VERSION}.",
        style = KineticType.micro, color = c.textFaint)
}

@Composable
private fun ExperimentCard(x: ExperimentView, vm: ExploreViewModel) {
    val c = Kinetic.colors
    val e = x.e; val res = x.result
    val today = vm.today
    val col = when (res.verdict) { ExpVerdict.BETTER -> c.ok; ExpVerdict.WORSE -> c.bad; else -> c.sleep }
    Card(Modifier.fillMaxWidth().padding(bottom = Space.s), tint = col) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(e.title, style = KineticType.bodyStrong, color = c.text, modifier = Modifier.weight(1f))
                Text(res.verdict.label, style = KineticType.micro, color = col)
            }
            Text("Outcome: ${x.outcome?.label ?: e.outcomeKey} (${if (e.wantHigher) "higher is the hope" else "lower is the hope"})" + if (e.lag == 1) ", next morning" else "", style = KineticType.micro, color = c.textDim)
            Spacer(Modifier.height(Space.s))
            // Progress bar: baseline | intervention
            val total = e.baselineDays + e.interventionDays
            val dayN = (today - e.startDay + 1).coerceIn(0, total.toLong()).toInt()
            Row(Modifier.fillMaxWidth().height(8.dp).clip(Radius.pill).background(c.surfaceHigh)) {
                Box(Modifier.weight(e.baselineDays.toFloat()).height(8.dp).background(c.textDim.copy(alpha = if (dayN > 0) 0.5f else 0.15f)))
                Box(Modifier.weight(e.interventionDays.toFloat()).height(8.dp).background(col.copy(alpha = if (dayN > e.baselineDays) 0.8f else 0.15f)))
            }
            Text(when (x.phaseToday) {
                null -> "Starts tomorrow. Live as usual for ${e.baselineDays} days first."
                ExpPhase.BASELINE -> "Baseline day $dayN of ${e.baselineDays}: live as usual."
                ExpPhase.INTERVENTION -> "Day ${dayN - e.baselineDays} of ${e.interventionDays}: ${e.behaviour.lowercase()}. Done on ${res.daysDone} of ${res.daysAnswered} answered days."
                ExpPhase.DONE -> "Finished."
            }, style = KineticType.label, color = c.text, modifier = Modifier.padding(top = Space.s))
            if (x.phaseToday == ExpPhase.INTERVENTION && !x.stopped) {
                listOf(today - 1, today).filter { it >= e.interventionStart && !x.answers.containsKey(it) }.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Space.s)) {
                        Text(if (d == today) "Did you do it today?" else "Did you do it yesterday?", style = KineticType.label, color = c.text, modifier = Modifier.weight(1f))
                        SelectChip("Yes", false, { vm.answer(e.id, d, true) }, color = c.ok)
                        Spacer(Modifier.padding(start = Space.s))
                        SelectChip("No", false, { vm.answer(e.id, d, false) }, color = c.bad)
                    }
                }
            }
            if (res.verdict != ExpVerdict.RUNNING || res.nIntervention >= Experiments.MIN_N) {
                Text(res.sentence, style = KineticType.body, color = c.textDim, modifier = Modifier.padding(top = Space.s))
                res.p?.let { Text("p = ${"%.3f".format(it)} · adherence ${res.adherence?.let { a -> "${(a * 100).toInt()}%" } ?: "—"}", style = KineticType.micro, color = c.textFaint) }
            } else Text(res.sentence, style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.l), modifier = Modifier.padding(top = Space.s)) {
                if (!x.stopped && x.phaseToday != ExpPhase.DONE) Text("Stop", style = KineticType.label, color = c.textDim, modifier = Modifier.pressable({ vm.stopExperiment(e.id) }, "Stop ${e.title}").padding(vertical = 6.dp))
                Text("Delete", style = KineticType.label, color = c.textDim, modifier = Modifier.pressable({ vm.deleteExperiment(e.id) }, "Delete ${e.title}").padding(vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun NewExperiment(r: ExploreResult, vm: ExploreViewModel, onClose: () -> Unit) {
    val c = Kinetic.colors
    var title by remember { mutableStateOf("") }
    var behaviour by remember { mutableStateOf("") }
    var outcome by remember { mutableStateOf("hrv") }
    var higher by remember { mutableStateOf(true) }
    var lag by remember { mutableStateOf(1) }
    var days by remember { mutableStateOf(14) }
    Card(Modifier.fillMaxWidth().padding(top = Space.s)) {
        Column {
            Text("Pick a template or write your own", style = KineticType.label, color = c.textDim)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Experiments.templates.forEach { t ->
                    SelectChip(t.title, title == t.title, { title = t.title; behaviour = t.behaviour; outcome = t.outcomeKey; higher = t.wantHigher; lag = t.lag }, color = c.sleep)
                }
            }
            SoftField(title, { title = it }, "Name, e.g. No caffeine after 14:00")
            Spacer(Modifier.height(Space.s))
            SoftField(behaviour, { behaviour = it }, "What exactly you'll do each day")
            Text("Outcome", style = KineticType.label, color = c.textDim, modifier = Modifier.padding(top = Space.m))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                outcomeKeys.mapNotNull { k -> r.matrix.feature(k) }.forEach { f ->
                    SelectChip(f.label, outcome == f.key, { outcome = f.key; if (f.higherIsBetter != 0) higher = f.higherIsBetter > 0 }, color = c.sleep)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                SelectChip("Hope: higher", higher, { higher = true }); SelectChip("Hope: lower", !higher, { higher = false })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(top = Space.s)) {
                SelectChip("Same day", lag == 0, { lag = 0 }); SelectChip("Next morning", lag == 1, { lag = 1 })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(top = Space.s)) {
                listOf(7, 14, 21).forEach { n -> SelectChip("$n + $n days", days == n, { days = n }) }
            }
            Text("Baseline starts tomorrow: $days days as usual, then $days days doing it.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(top = Space.m)) {
                PrimaryButton("Start", { vm.startExperiment(title, behaviour.ifBlank { title }, outcome, higher, lag, days); onClose() }, Modifier.weight(1f), enabled = title.isNotBlank())
                SecondaryButton("Cancel", onClose, Modifier.weight(1f))
            }
        }
    }
}
