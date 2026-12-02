package dev.kinetic.feature.today

import kotlinx.coroutines.flow.flowOn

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

data class MetricUi(
    val def: MetricDef,
    val period: Period,
    val offset: Int,
    val window: Window,
    /** Chart points in display units: days, weekly/monthly buckets, or (Day view) hours / 5-minute bins. */
    val points: List<Bucket>,
    val cur: Summary,
    val prev: Summary,
    val baseline: BaselineStat?,
    val todayValue: Double?,
    /** Day view: the day's value (total, or resting heart rate). */
    val dayValue: Double? = null,
    /** Day view of heart rate: 5-minute bins; else hourly. */
    val heartDay: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MetricViewModel @Inject constructor(saved: SavedStateHandle, private val repo: HealthRepository) : ViewModel() {
    val def: MetricDef = Metrics.byKey(saved.get<String>("key") ?: "rhr") ?: Metrics.RHR
    val period = MutableStateFlow(if (def.sum) Period.WEEK else Period.MONTH)
    val offset = MutableStateFlow(0)

    fun setPeriod(p: Period) { period.value = p; offset.value = 0 }
    fun shift(by: Int) { offset.value = (offset.value + by).coerceAtLeast(0) }

    val ui: StateFlow<MetricUi?> = combine(period, offset) { p, o -> p to o }.flatMapLatest { (p, o) ->
        val today = repo.today()
        val w = Periods.window(p, o, today)
        val prevW = Periods.window(p, o + 1, today)
        if (p == Period.DAY) dayView(w, prevW, today)
        else {
            val fetchEnd = minOf(w.to, today)
            val n = (fetchEnd.toEpochDay() - prevW.from.toEpochDay() + 1).toInt() + Baseline.WINDOW_DAYS
            series(n, fetchEnd).map { all ->
                val cur = all.filter { it.epochDay in w.from.toEpochDay()..fetchEnd.toEpochDay() }
                val prev = all.filter { it.epochDay in prevW.from.toEpochDay()..prevW.to.toEpochDay() }
                val scaled = if (def.logScale) Baseline.lnSeries(all) else all
                val base = if (o == 0) Baseline.of(scaled, today.toEpochDay() + 1) else null
                MetricUi(def, p, o, w, Periods.buckets(p, w, cur), Periods.summary(cur), Periods.summary(prev), base,
                    all.lastOrNull { it.epochDay == today.toEpochDay() }?.value)
            }
        }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun dayView(w: Window, prevW: Window, today: LocalDate): Flow<MetricUi> {
        val s = repo.dayStartMs(w.from); val e = repo.dayStartMs(w.from.plusDays(1))
        val days = series(Baseline.WINDOW_DAYS + 2, w.from)
        val heart = def.key == "rhr"
        val intra: Flow<List<Bucket>> = if (heart) repo.heartRate(s, e).map { hr ->
            val sum = DoubleArray(288); val n = IntArray(288)
            hr.forEach { (t, v) -> val i = ((t - s) / 300_000L).toInt(); if (i in 0 until 288) { sum[i] += v; n[i]++ } }
            (0 until 288).map { Bucket(it.toLong(), if (n[it] > 0) sum[it] / n[it] else null) }
        } else repo.hourly(def.type!!, s).map { h -> h.mapIndexed { i, v -> Bucket(i.toLong(), v) } }
        return combine(days, intra) { all, pts ->
            val dv = all.lastOrNull { it.epochDay == w.from.toEpochDay() }?.value
            val pv = all.lastOrNull { it.epochDay == prevW.from.toEpochDay() }
            val vals = pts.mapNotNull { it.value }
            val cur = Summary(if (heart) vals.takeIf { it.isNotEmpty() }?.average() else dv, vals.minOrNull()?.let { DayValue(w.from.toEpochDay(), it) },
                vals.maxOrNull()?.let { DayValue(w.from.toEpochDay(), it) }, dv, if (dv != null) 1 else 0)
            MetricUi(def, Period.DAY, offset.value, w, pts, cur, Periods.summary(listOfNotNull(pv)), null,
                all.lastOrNull { it.epochDay == today.toEpochDay() }?.value, dayValue = dv, heartDay = heart)
        }
    }

    private fun series(days: Int, end: LocalDate): Flow<List<DayValue>> = when {
        def.key == "sleep" -> repo.sleepMinutes(days, end)
        def.sum -> repo.dailySum(def.type!!, days, end)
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
