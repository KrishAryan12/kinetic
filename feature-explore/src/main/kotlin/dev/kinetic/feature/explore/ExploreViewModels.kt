package dev.kinetic.feature.explore

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.ExploreResult
import dev.kinetic.analytics.Feature
import dev.kinetic.analytics.InsightType
import dev.kinetic.analytics.Relations
import dev.kinetic.analytics.Relationship
import dev.kinetic.local.ExploreRepository
import dev.kinetic.local.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ExploreViewModel @Inject constructor(private val explore: ExploreRepository, private val settings: Settings, private val exps: dev.kinetic.local.ExperimentRepository, private val repo: dev.kinetic.local.HealthRepository) : ViewModel() {
    val result: StateFlow<ExploreResult?> = explore.result
    val tab = MutableStateFlow(0)
    val outcome = MutableStateFlow("recovery")
    val trendKey = MutableStateFlow("rhr")

    val experiments: StateFlow<List<dev.kinetic.local.ExperimentView>> = exps.experiments.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val today: Long get() = repo.today().toEpochDay()
    fun startExperiment(title: String, behaviour: String, outcome: String, higher: Boolean, lag: Int, days: Int) =
        viewModelScope.launch { exps.start(title, behaviour, outcome, higher, lag, days, days) }
    fun answer(id: String, day: Long, done: Boolean) = viewModelScope.launch { exps.answer(id, day, done) }
    fun stopExperiment(id: String) = viewModelScope.launch { exps.stop(id) }
    fun deleteExperiment(id: String) = viewModelScope.launch { exps.delete(id) }

    fun dismiss(id: String) = viewModelScope.launch { settings.dismiss(id) }
    fun mute(t: InsightType) = viewModelScope.launch { settings.mute(t.name, true) }
}

data class RelationUi(
    val x: Feature, val y: Feature, val lag: Int,
    val rel: Relationship?, val raw: Relationship?,
    val lagRhos: List<Double?>,
    val points: List<Pair<Double, Double>>,
    val testedPairs: Int,
    val priorLoad: Pair<Double, Int>? = null,
)

@HiltViewModel
class RelationViewModel @Inject constructor(saved: SavedStateHandle, explore: ExploreRepository) : ViewModel() {
    private val xKey = android.net.Uri.decode(saved.get<String>("x").orEmpty())
    private val yKey = android.net.Uri.decode(saved.get<String>("y").orEmpty())
    val lag = MutableStateFlow(saved.get<String>("lag")?.toIntOrNull() ?: 0)

    val ui: StateFlow<RelationUi?> = combine(explore.result, lag) { r, l ->
        r ?: return@combine null
        val m = r.matrix
        val x = m.feature(xKey) ?: return@combine null; val y = m.feature(yKey) ?: return@combine null
        // The q-value comes from the full BH-corrected run when this lag was part of it.
        val fromRun = r.relations.firstOrNull { it.x.key == xKey && it.y.key == yKey && it.lag == l }
        val adj = fromRun ?: Relations.test(m, x, y, l, adjust = true)
        val raw = Relations.test(m, x, y, l, adjust = false)
        val xs = m.col(xKey)!!; val ys = m.col(yKey)!!
        val pts = (0 until m.n - l).mapNotNull { i -> xs[i]?.let { a -> ys[i + l]?.let { b -> a to b } } }
        RelationUi(x, y, l, adj, raw, (0..7).map { Relations.test(m, x, y, it, adjust = true)?.rho }, pts, r.relations.size,
            adj?.let { dev.kinetic.analytics.Partial.controlForPriorLoad(m, it) })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
