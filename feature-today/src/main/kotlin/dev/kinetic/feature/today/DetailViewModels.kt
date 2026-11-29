package dev.kinetic.feature.today

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.Baseline
import dev.kinetic.analytics.BaselineStat
import dev.kinetic.analytics.DayTrace
import dev.kinetic.analytics.DayValue
import dev.kinetic.analytics.SleepCalc
import dev.kinetic.analytics.SleepNight
import dev.kinetic.analytics.SleepStats
import dev.kinetic.analytics.TraceSpan
import dev.kinetic.local.HealthRepository
import dev.kinetic.model.HealthType
import dev.kinetic.model.TimeUtil
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

data class MetricUi(val def: MetricDef, val days: Int, val series: List<DayValue>, val baseline: BaselineStat?, val todayValue: Double?)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MetricViewModel @Inject constructor(saved: SavedStateHandle, private val repo: HealthRepository) : ViewModel() {
    val def: MetricDef = Metrics.byKey(saved.get<String>("key") ?: "rhr") ?: Metrics.RHR
    val range = MutableStateFlow(30)

    val ui: StateFlow<MetricUi?> = range.flatMapLatest { days ->
        val today = repo.today()
        // Fetch extra history so the baseline for the range start is available.
        series(days + Baseline.WINDOW_DAYS, today).map { all ->
            val shown = all.takeLast(days)
            val scaled = if (def.logScale) Baseline.lnSeries(all) else all
            MetricUi(def, days, shown, Baseline.of(scaled, today.toEpochDay() + 1), all.lastOrNull()?.value)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun series(days: Int, end: LocalDate): Flow<List<DayValue>> = when (def.key) {
        "sleep" -> repo.sleepMinutes(days, end)
        "steps" -> repo.dailySum(HealthType.STEPS, days, end)
        else -> repo.daily(def.type!!, days, end)
    }
}

data class SleepUi(val night: SleepNight?, val stats: SleepStats?, val wake: LocalDate, val history: List<DayValue>, val needMin: Int?, val debtMin: Int?)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SleepViewModel @Inject constructor(private val repo: HealthRepository) : ViewModel() {
    val wake = MutableStateFlow(repo.today())
    val ui: StateFlow<SleepUi?> = wake.flatMapLatest { w ->
        combine(repo.nights(2, w), repo.sleepMinutes(90, w)) { ns, hist ->
            val n = ns.filter { it.mainSleep && TimeUtil.localDate(it.endMs, it.offsetSec) == w }.maxByOrNull { it.endMs }
            val need = SleepCalc.needMin(hist, w.toEpochDay())
            SleepUi(n, n?.let(SleepCalc::stats), w, hist.takeLast(30), need, need?.let { SleepCalc.debtMin(hist, w.toEpochDay(), it) })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun shift(days: Long) { val n = wake.value.plusDays(days); if (!n.isAfter(repo.today())) wake.value = n }
}

data class TimelineUi(val date: LocalDate, val startMs: Long, val nowMs: Long?, val spans: List<TraceSpan>, val hr: List<Pair<Long, Double>>)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TimelineViewModel @Inject constructor(private val repo: HealthRepository) : ViewModel() {
    val date = MutableStateFlow(repo.today())
    val ui: StateFlow<TimelineUi?> = date.flatMapLatest { d ->
        val s = repo.dayStartMs(d); val e = repo.dayStartMs(d.plusDays(1))
        combine(repo.sessions(s, e), repo.heartRate(s, e)) { ses, hr ->
            TimelineUi(d, s, System.currentTimeMillis().takeIf { it in s until e }, DayTrace.build(ses, s, e), hr)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun shift(days: Long) { val n = date.value.plusDays(days); if (!n.isAfter(repo.today())) date.value = n }
}
