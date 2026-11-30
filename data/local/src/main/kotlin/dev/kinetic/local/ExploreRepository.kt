package dev.kinetic.local

import dev.kinetic.analytics.Explore
import dev.kinetic.analytics.ExploreInputs
import dev.kinetic.analytics.ExploreResult
import dev.kinetic.analytics.Feature
import dev.kinetic.analytics.InsightType
import dev.kinetic.analytics.LogLite
import dev.kinetic.model.HealthType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.ZoneId

/** Extra day features from other modules (calendar categories). */
fun interface ExtraFeatures { fun features(fromDay: Long, toDay: Long): Flow<List<Pair<Feature, Map<Long, Double>>>> }

/**
 * Gathers the last [DAYS] days of everything into Explore's inputs and keeps one shared, debounced analysis.
 * Runs on a background dispatcher; screens only read the result.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ExploreRepository(
    private val holder: DatabaseHolder,
    private val repo: HealthRepository,
    private val settings: Settings,
    private val extras: ExtraFeatures = ExtraFeatures { _, _ -> flowOf(emptyList()) },
    /** Where the shared analysis runs; tests pass their own scope so nothing outlives the test. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val dao = holder.db.filterNotNull().map { it.dao() }

    fun inputs(days: Int = DAYS): Flow<ExploreInputs> {
        val to = repo.today(); val from = to.minusDays(days - 1L)
        val zone = ZoneId.systemDefault()
        val fromMs = repo.dayStartMs(from); val toMs = repo.dayStartMs(to.plusDays(1))
        val keys = mapOf("hrv" to HealthType.DAILY_HRV, "rhr" to HealthType.DAILY_RESTING_HR, "resp" to HealthType.DAILY_RESP_RATE, "temp" to HealthType.DAILY_SLEEP_TEMP, "spo2" to HealthType.DAILY_SPO2)
        val dailyFlows: List<Flow<Pair<String, Map<Long, Double>>>> = keys.map { (k, t) ->
            repo.daily(t, days + 60, to).map { list -> k to list.mapNotNull { d -> d.value?.let { v -> d.epochDay to v } }.toMap() }
        }
        val daily: Flow<Map<String, Map<Long, Double>>> = combine(dailyFlows) { arr: Array<Pair<String, Map<Long, Double>>> -> arr.associate { it.first to it.second } }
        val steps: Flow<Map<Long, Double>> = repo.dailySum(HealthType.STEPS, days, to).map { l -> l.mapNotNull { d -> d.value?.let { d.epochDay to it } }.toMap() }
        val logsAndTags: Flow<Pair<List<LogEntity>, List<TagMarkEntity>>> = dao.flatMapLatest { d: KineticDao ->
            combine(d.observeLogs(fromMs, toMs), d.observeMarks(from.toEpochDay(), to.toEpochDay())) { l: List<LogEntity>, m: List<TagMarkEntity> -> l to m }
        }
        val parts: Flow<Parts> = combine(daily, repo.nights(days, to), steps, repo.activities(fromMs, toMs), logsAndTags) { dly, n, st, acts, lt ->
            Parts(dly, n, st, acts, lt.first, lt.second)
        }
        return combine(parts, repo.loadBaselines(), extras.features(from.toEpochDay(), to.toEpochDay())) { p: Parts, base: Pair<Double?, Double?>, ex: List<Pair<Feature, Map<Long, Double>>> ->
            ExploreInputs(
                from, to, zone, p.daily, p.nights, p.steps, p.acts,
                p.logs.map { LogLite(it.kind, it.startMs, it.kcal, it.ml) },
                p.marks.groupBy { it.tag }.mapValues { (_, v) -> v.map { it.localEpochDay }.toSet() },
                p.marks.minOfOrNull { it.localEpochDay }, base.first, base.second, ex,
            )
        }
    }

    private data class Parts(val daily: Map<String, Map<Long, Double>>, val nights: List<dev.kinetic.analytics.SleepNight>, val steps: Map<Long, Double>,
                             val acts: List<dev.kinetic.analytics.Activity>, val logs: List<LogEntity>, val marks: List<TagMarkEntity>)

    /** Shared analysis. Recomputed at most every 1.5 s while data streams in during a sync. */
    val result: StateFlow<ExploreResult?> = combine(inputs().distinctUntilChanged().debounce(1_500), settings.mutedInsights, settings.dismissedInsights) { i, muted, dismissed ->
        Triple(i, muted.mapNotNull { runCatching { InsightType.valueOf(it) }.getOrNull() }.toSet(), dismissed)
    }.mapLatest { (i, muted, dismissed) -> Explore.analyze(i, muted, dismissed) }
        .stateIn(scope, SharingStarted.WhileSubscribed(60_000), null)

    companion object { const val DAYS = 120 }
}
