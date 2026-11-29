package dev.kinetic.feature.today

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.ExpPhase
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.SelectChip
import dev.kinetic.designsystem.Space
import dev.kinetic.local.ExperimentRepository
import dev.kinetic.local.ExperimentView
import dev.kinetic.local.HealthRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ExperimentPromptViewModel @Inject constructor(private val exps: ExperimentRepository, private val repo: HealthRepository) : ViewModel() {
    val today get() = repo.today().toEpochDay()
    /** Active intervention-phase experiments still waiting for today's answer. */
    val pending: StateFlow<List<ExperimentView>> = exps.experiments.map { l -> l.filter { !it.stopped && it.phaseToday == ExpPhase.INTERVENTION && !it.answers.containsKey(today) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun answer(id: String, done: Boolean) = viewModelScope.launch { exps.answer(id, today, done) }
}

/** Shown on Today only while an experiment needs today's answer; otherwise takes no space. */
@Composable
fun ExperimentPrompt(vm: ExperimentPromptViewModel = hiltViewModel()) {
    val pending by vm.pending.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    pending.forEach { x ->
        Card(Modifier.fillMaxWidth().padding(top = Space.m), tint = c.sleep, padding = Space.m) {
            Column {
                Text("Experiment · ${x.e.title}", style = KineticType.micro, color = c.textDim)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp())) {
                    Text("Did you ${x.e.behaviour.replaceFirstChar { it.lowercase() }} today?", style = KineticType.label, color = c.text, modifier = Modifier.weight(1f))
                    SelectChip("Yes", false, { vm.answer(x.e.id, true) }, color = c.ok)
                    Spacer(Modifier.padding(start = Space.s))
                    SelectChip("No", false, { vm.answer(x.e.id, false) }, color = c.bad)
                }
            }
        }
    }
}

private fun Int.dp() = androidx.compose.ui.unit.Dp(this.toFloat())
