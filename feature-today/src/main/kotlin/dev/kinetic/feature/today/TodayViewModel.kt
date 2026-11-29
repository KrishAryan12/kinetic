package dev.kinetic.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.DayTrace
import dev.kinetic.analytics.DayValue
import dev.kinetic.analytics.SleepCalc
import dev.kinetic.analytics.TraceSpan
import dev.kinetic.local.HealthRepository
import dev.kinetic.local.Settings
import dev.kinetic.model.HealthType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

sealed interface TodayUi {
    data object Loading : TodayUi
    data class Empty(val fake: Boolean) : TodayUi
    data class Ready(
        val date: LocalDate,
        val nowMs: Long,
        val dayStartMs: Long,
        val facts: TodayFacts,
        val hr: List<Pair<Long, Double>>,
        val lastSyncMs: Long?,
        val fake: Boolean,
    ) : TodayUi
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(private val repo: HealthRepository, settings: Settings) : ViewModel() {
    private val minute = flow { while (true) { emit(System.currentTimeMillis()); delay(60_000) } }

    val ui: StateFlow<TodayUi> = minute.map { repo.today() }.distinctUntilChanged().flatMapLatest { date -> build(date) }
        // Only the clock moves each minute; the queries above rebuild when the date changes.
        .combine(minute) { ui, t -> if (ui is TodayUi.Ready) ui.copy(nowMs = t) else ui }
        .combine(settings.fakeMode) { ui, fake -> if (ui is TodayUi.Ready) ui.copy(fake = fake) else if (ui is TodayUi.Empty) TodayUi.Empty(fake) else ui }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUi.Loading)

    private fun build(date: LocalDate): Flow<TodayUi> {
        val start = repo.dayStartMs(date); val end = repo.dayStartMs(date.plusDays(1))
        val days = 75
        val vitals: Flow<Map<String, List<DayValue>>> = combine(Metrics.vitals.map { d -> repo.daily(d.type!!, days, date).map { d.key to it } }) { it.toMap() }
        val series = combine(vitals, repo.sleepMinutes(days, date), repo.dailySum(HealthType.STEPS, days, date)) { v, s, st -> v + ("sleep" to s) + ("steps" to st) }
        val lastNight = repo.nights(1, date).map { ns ->
            ns.filter { it.mainSleep && it.endMs >= start - 6 * 3_600_000L }.maxByOrNull { it.endMs }?.let(SleepCalc::stats)
        }
        val trace: Flow<List<TraceSpan>> = repo.sessions(start, end).map { DayTrace.build(it, start, end) }
        return combine(series, lastNight, trace, repo.heartRate(start, end), repo.lastSyncMs) { s, ln, tr, hr, sync ->
            val anything = s.values.any { l -> l.any { it.value != null } } || tr.isNotEmpty() || hr.isNotEmpty()
            if (!anything) TodayUi.Empty(false)
            else TodayUi.Ready(date, System.currentTimeMillis(), start, TodayModel.build(date.toEpochDay(), s, ln, tr), hr, sync, false)
        }
    }
}
