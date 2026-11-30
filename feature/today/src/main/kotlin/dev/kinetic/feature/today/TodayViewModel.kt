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
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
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
        val plan: dev.kinetic.analytics.Brief? = null,
        val calendarOn: Boolean = false,
    ) : TodayUi
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(private val repo: HealthRepository, settings: Settings, private val cal: dev.kinetic.local.CalendarRepository, @dagger.hilt.android.qualifiers.ApplicationContext private val ctx: android.content.Context) : ViewModel() {
    private val minute = flow { while (true) { emit(System.currentTimeMillis()); delay(60_000) } }

    val ui: StateFlow<TodayUi> = minute.map { repo.today() }.distinctUntilChanged().flatMapLatest { date -> build(date) }
        // Only the clock moves each minute; the queries above rebuild when the date changes.
        .combine(minute) { ui, t -> if (ui is TodayUi.Ready) ui.copy(nowMs = t) else ui }
        .combine(settings.fakeMode) { ui, fake -> if (ui is TodayUi.Ready) ui.copy(fake = fake) else if (ui is TodayUi.Empty) TodayUi.Empty(fake) else ui }
        .onEach { u ->
            // Keep the home-screen widget current; never from fake data.
            if (u is TodayUi.Ready && !u.fake) runCatching {
                val f = u.facts
                val hrv = f.tiles.firstOrNull { it.def.key == "hrv" }; val rhr = f.tiles.firstOrNull { it.def.key == "rhr" }
                dev.kinetic.local.WidgetCache.write(ctx, dev.kinetic.local.WidgetCache.Snapshot(
                    recovery = (f.recovery as? dev.kinetic.analytics.RecoveryResult.Score)?.value, sleepMin = f.sleep?.asleepMin, atMs = System.currentTimeMillis(),
                    sleepNeedMin = f.sleepNeedMin, hrv = hrv?.today?.let { Math.round(it).toInt() }, hrvDelta = hrv?.delta?.let { Math.round(it).toInt() },
                    rhr = rhr?.today?.let { Math.round(it).toInt() }, rhrDelta = rhr?.delta?.let { Math.round(it).toInt() }, steps = f.steps.today?.toInt()))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUi.Loading)

    private fun build(date: LocalDate): Flow<TodayUi> {
        val start = repo.dayStartMs(date); val end = repo.dayStartMs(date.plusDays(1))
        val days = 75
        val vitals: Flow<Map<String, List<DayValue>>> = combine(Metrics.vitals.map { d -> repo.daily(d.type!!, days, date).map { d.key to it } }) { it.toMap() }
        val series = combine(vitals, repo.sleepMinutes(days, date), repo.dailySum(HealthType.STEPS, days, date)) { v, s, st -> v + ("sleep" to s) + ("steps" to st) }
        val lastNight = repo.nights(1, date).map { ns ->
            ns.filter { it.mainSleep && it.endMs >= start - 6 * 3_600_000L }.maxByOrNull { it.endMs }?.let(SleepCalc::stats)
        }
        val calSessions = cal.events(start, end).map { evs ->
            evs.filter { !it.event.allDay && it.event.busy }.map { dev.kinetic.analytics.RawSession("c:${it.event.id}", "calendar", it.category.name, it.event.title, it.event.startMs, it.event.endMs, true) }
        }
        val trace: Flow<List<TraceSpan>> = combine(repo.sessions(start, end), calSessions) { a, b -> DayTrace.build(a + b, start, end) }
        val ready = combine(series, lastNight, trace, repo.heartRate(start, end), repo.lastSyncMs) { s, ln, tr, hr, sync ->
            val anything = s.values.any { l -> l.any { it.value != null } } || tr.any { it.lane != dev.kinetic.analytics.Lane.CALENDAR } || hr.isNotEmpty()
            if (!anything) TodayUi.Empty(false)
            else TodayUi.Ready(date, System.currentTimeMillis(), start, TodayModel.build(date.toEpochDay(), s, ln, tr.filter { it.lane != dev.kinetic.analytics.Lane.CALENDAR }).copy(trace = tr), hr, sync, false)
        }.shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1)
        val score = ready.map { ((it as? TodayUi.Ready)?.facts?.recovery as? dev.kinetic.analytics.RecoveryResult.Score)?.value }.distinctUntilChanged()
        val need = ready.map { (it as? TodayUi.Ready)?.facts?.sleepNeedMin }.distinctUntilChanged()
        return combine(ready, cal.brief(date, score, need), cal.connected) { u, b, on -> if (u is TodayUi.Ready) u.copy(plan = b, calendarOn = on) else u }
    }
}
