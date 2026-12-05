package dev.kinetic.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.DayTrace
import dev.kinetic.analytics.DayValue
import dev.kinetic.analytics.SleepCalc
import dev.kinetic.analytics.TraceSpan
import dev.kinetic.local.HealthRepository
import dev.kinetic.local.LogRepository
import dev.kinetic.local.Settings
import dev.kinetic.model.HealthType
import kotlinx.coroutines.CoroutineScope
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
import javax.inject.Singleton

/** Food in vs energy out for one day. [eatenKcal] null = no meal logged with calories (missing, not zero). */
data class Energy(val eatenKcal: Double?, val meals: Int, val burnedKcal: Double?)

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
        val energy: Energy? = null,
        val rhrBase: Double? = null,
        val hrMax: Double? = null,
        val stepGoal: Int = 8000,
        val coach: dev.kinetic.analytics.Coach.Plan? = null,
        val bed: dev.kinetic.analytics.Coach.Bed? = null,
        /** Last week's story, shown Monday to Wednesday. */
        val week: dev.kinetic.analytics.Report? = null,
        /** This week against your goals, with percentages. */
        val goals: dev.kinetic.analytics.WeekGoals? = null,
        /** This week's adaptive training plan. */
        val fitness: dev.kinetic.analytics.FitnessPlan? = null,
    ) : TodayUi
}

/**
 * Everything Today shows for one date, as a flow. Shared by the Today screen and the home-screen widget so both
 * always agree (the widget used to show only what Today last computed, which went stale).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class TodayData @Inject constructor(
    private val repo: HealthRepository,
    private val logs: LogRepository,
    private val cal: dev.kinetic.local.CalendarRepository,
    private val explore: dev.kinetic.local.ExploreRepository,
) {
    /**
     * One shared computation per date for every screen (Today, Recovery, ...). Each screen used to build its own
     * 75-day pipeline, so opening Recovery recomputed everything and showed nothing until it finished.
     */
    private val appScope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    private val shared = java.util.concurrent.ConcurrentHashMap<LocalDate, Flow<TodayUi>>()

    fun today(): LocalDate = repo.today()

    /** Facts without the calendar plan. Pass [scope] to share the heavy queries between collectors. */
    /**
     * [light] is the widget's variant: two days of steps instead of 75 and only the last 3 hours of heart rate, so a
     * cold background process builds it in well under a second.
     */
    fun core(date: LocalDate, scope: CoroutineScope? = null, light: Boolean = false): Flow<TodayUi> {
        val start = repo.dayStartMs(date); val end = repo.dayStartMs(date.plusDays(1))
        val days = 75
        val stepDays = if (light) 2 else days
        val hrFrom = if (light) maxOf(start, System.currentTimeMillis() - 3 * 3_600_000L) else start
        val t0 = System.currentTimeMillis()
        // First-value timing per source, so a slow cold start shows which query is the cause.
        val tag = if (light) "widget build" else "today build"
        fun <T> Flow<T>.timed(name: String): Flow<T> {
            var first = true
            return onEach { if (first) { first = false; android.util.Log.i("Kinetic", "$tag: $name ${System.currentTimeMillis() - t0} ms") } }
        }
        val vitals: Flow<Map<String, List<DayValue>>> = combine(Metrics.vitals.map { d -> repo.daily(d.type!!, days, date).timed(d.key).map { d.key to it } }) { it.toMap() }
        val series = combine(vitals, repo.sleepMinutes(days, date).timed("sleepMinutes"), repo.dailySum(HealthType.STEPS, stepDays, date).timed("steps")) { v, s, st -> v + ("sleep" to s) + ("steps" to st) }
        val lastNight = repo.nights(1, date).timed("nights").map { ns ->
            ns.filter { it.mainSleep && it.endMs >= start - 6 * 3_600_000L }.maxByOrNull { it.endMs }?.let(SleepCalc::stats)
        }
        val calSessions = cal.events(start, end).map { evs ->
            evs.filter { !it.event.allDay && it.event.busy }.map { dev.kinetic.analytics.RawSession("c:${it.event.id}", "calendar", it.category.name, it.event.title, it.event.startMs, it.event.endMs, true) }
        }
        val trace: Flow<List<TraceSpan>> = combine(repo.sessions(start, end).timed("sessions"), calSessions.timed("calendar")) { a, b -> DayTrace.build(a + b, start, end) }
        val energy: Flow<Energy> = combine(logs.logs(start, end).timed("logs"), repo.intervalSum(HealthType.TOTAL_CALORIES, start, end).timed("calories")) { ls, burned ->
            val meals = ls.filter { it.kind == "MEAL" && it.startMs >= start }
            Energy(meals.mapNotNull { it.kcal }.takeIf { it.isNotEmpty() }?.sum(), meals.size, burned)
        }
        val ready = combine(series, lastNight, trace, repo.heartRate(hrFrom, end).timed("heartRate"), repo.lastSyncMs.timed("lastSync")) { s, ln, tr, hr, sync ->
            val anything = s.values.any { l -> l.any { it.value != null } } || tr.any { it.lane != dev.kinetic.analytics.Lane.CALENDAR } || hr.isNotEmpty()
            if (!anything) TodayUi.Empty(false)
            else TodayUi.Ready(date, System.currentTimeMillis(), start, TodayModel.build(date.toEpochDay(), s, ln, tr.filter { it.lane != dev.kinetic.analytics.Lane.CALENDAR }).copy(trace = tr), hr, sync, false)
        }
        val withExtras = combine(ready, energy, repo.loadBaselines().timed("baselines")) { u, e, (rest, max) ->
            if (u is TodayUi.Ready) u.copy(energy = e, rhrBase = rest, hrMax = max) else u
        }
        return if (scope != null) withExtras.shareIn(scope, SharingStarted.WhileSubscribed(5_000), 1) else withExtras
    }

    /** What weekly goals and the training plan need: three weeks of zone minutes, a week of steps and sleep, six weeks of activities, today's hourly steps. */
    class WeekRaw(
        val zone: List<DayValue>, val steps: List<DayValue>, val sleep: List<DayValue>,
        val exercise: List<dev.kinetic.analytics.ExerciseDay>, val sports: List<Pair<String, dev.kinetic.analytics.Category>>, val hourly: List<Double?>,
    )

    fun weekRaw(date: LocalDate): Flow<WeekRaw> {
        val start = repo.dayStartMs(date); val end = repo.dayStartMs(date.plusDays(1))
        val zone = java.time.ZoneId.systemDefault()
        val acts = repo.activities(start - 42 * 86_400_000L, end).map { l ->
            val real = l.filter { !it.rejected && !it.needsConfirm && it.type != "MOTORCYCLE" }
            val ex = real.groupBy { java.time.Instant.ofEpochMilli(it.startMs).atZone(zone).toLocalDate().toEpochDay() }
                .map { (d, xs) -> dev.kinetic.analytics.ExerciseDay(d, xs.sumOf { it.minutes }) }
            val sports = real.groupingBy { it.label to it.category }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
            ex to sports
        }
        return combine(
            repo.dailySum(HealthType.ACTIVE_ZONE_MINUTES, 22, date), repo.dailySum(HealthType.STEPS, 8, date), repo.sleepMinutes(8, date),
            acts, repo.hourly(HealthType.STEPS, start),
        ) { z, s, sl, (ex, sp), h -> WeekRaw(z, s, sl, ex, sp, h) }
    }

    /** [core] plus the calendar plan, morning brief and Coach. Shared across screens; [scope] is kept for callers. */
    @Suppress("UNUSED_PARAMETER")
    fun full(date: LocalDate, scope: CoroutineScope): Flow<TodayUi> = shared.getOrPut(date) {
        shared.keys.filter { it < date }.forEach { shared.remove(it) }
        withCoach(date, fullUncached(date)).shareIn(appScope, SharingStarted.WhileSubscribed(30_000), 1)
    }

    /** Coach v1: today's intensity target with live zone-minute progress, body signals and tonight's lights-out. */
    private fun withCoach(date: LocalDate, ui: Flow<TodayUi>): Flow<TodayUi> {
        val start = repo.dayStartMs(date); val end = repo.dayStartMs(date.plusDays(1))
        val azm = repo.intervalSum(HealthType.ACTIVE_ZONE_MINUTES, start, end)
        val wakes = repo.nights(14, date).map { ns -> ns.filter { it.mainSleep }.map { it.endMs } }.distinctUntilChanged()
        // Weekly story: early in the week only, so the Explore engine isn't kept running from Today the rest of the time.
        val week: Flow<dev.kinetic.analytics.Report?> = if (date.dayOfWeek.value <= 3) {
            val (wf, wt) = dev.kinetic.analytics.Reports.lastWeek(date)
            explore.result.map { r -> r?.let { runCatching { dev.kinetic.analytics.Reports.build(it, wf, wt, emptyList(), false) }.getOrNull() } }.distinctUntilChanged()
        } else kotlinx.coroutines.flow.flowOf(null)
        return combine(ui, azm, wakes, week) { u, z, w, wk ->
            if (u !is TodayUi.Ready) return@combine u
            val f = u.facts
            val signals = dev.kinetic.analytics.Coach.signals(f.tiles.map { t ->
                dev.kinetic.analytics.Coach.Vital(t.def.key, t.def.label, t.today, t.baseline, t.def.direction, t.def.logScale)
            })
            val score = (f.recovery as? dev.kinetic.analytics.RecoveryResult.Score)?.value
            // Training load comes from Explore's last analysis if it has run; never started from here (it's heavy).
            val ratio = explore.result.value?.acwr?.ratio
            val plan = dev.kinetic.analytics.Coach.plan(score, signals, f.sleepDebtMin, ratio, z)
            val bed = dev.kinetic.analytics.Coach.bedtime(date.toEpochDay(), java.time.ZoneId.systemDefault(), f.sleepNeedMin, f.sleepDebtMin, w, u.plan?.bedtime?.wakeMs)
            u.copy(coach = plan, bed = bed, week = wk)
        }
    }

    private fun fullUncached(date: LocalDate): Flow<TodayUi> {
        val ready = core(date, appScope)
        val score = ready.map { ((it as? TodayUi.Ready)?.facts?.recovery as? dev.kinetic.analytics.RecoveryResult.Score)?.value }.distinctUntilChanged()
        val need = ready.map { (it as? TodayUi.Ready)?.facts?.sleepNeedMin }.distinctUntilChanged()
        return combine(ready, cal.brief(date, score, need), cal.connected) { u, b, on -> if (u is TodayUi.Ready) u.copy(plan = b, calendarOn = on) else u }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(private val data: TodayData, settings: Settings) : ViewModel() {
    private val minute = flow { while (true) { emit(System.currentTimeMillis()); delay(60_000) } }

    val ui: StateFlow<TodayUi> = minute.map { data.today() }.distinctUntilChanged().flatMapLatest { date -> data.full(date, viewModelScope) }
        // Only the clock moves each minute; the queries above rebuild when the date changes.
        .combine(minute) { ui, t -> if (ui is TodayUi.Ready) ui.copy(nowMs = t) else ui }
        .combine(settings.stepGoal) { ui, g -> if (ui is TodayUi.Ready) ui.copy(stepGoal = g) else ui }
        .combine(minute.map { data.today() }.distinctUntilChanged().flatMapLatest { data.weekRaw(it) }) { ui, w -> if (ui is TodayUi.Ready) withWeek(ui, w) else ui }
        .combine(settings.fakeMode) { ui, fake -> if (ui is TodayUi.Ready) ui.copy(fake = fake) else if (ui is TodayUi.Empty) TodayUi.Empty(fake) else ui }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUi.Loading)

    private fun withWeek(u: TodayUi.Ready, w: TodayData.WeekRaw): TodayUi.Ready {
        val now = java.time.Instant.ofEpochMilli(u.nowMs).atZone(java.time.ZoneId.systemDefault())
        val sleepGoal = (u.facts.sleepNeedMin ?: 420).coerceIn(360, 540)
        val goals = dev.kinetic.analytics.Goals.week(u.date, (now.hour * 60 + now.minute) / 1440.0, w.zone, w.steps, w.sleep, w.exercise, u.stepGoal, sleepGoal, w.hourly)
        // Completed weeks before this one, for the plan's target.
        val ws = goals.weekStart.toEpochDay()
        val past = listOf(ws - 14, ws - 7).map { s -> w.zone.filter { it.epochDay in s until s + 7 } }.filter { l -> l.count { it.value != null } >= 5 }.map { l -> l.sumOf { it.value ?: 0.0 } }
        val plan = dev.kinetic.analytics.FitnessPlans.week(u.date, past, w.zone.associate { it.epochDay to (it.value ?: 0.0) }, w.sports, u.coach?.level)
        return u.copy(goals = goals, fitness = plan)
    }
}
