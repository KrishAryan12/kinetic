package dev.kinetic.local

import dev.kinetic.analytics.Baseline
import dev.kinetic.analytics.Brief
import dev.kinetic.analytics.CalCategory
import dev.kinetic.analytics.CalendarClassifier
import dev.kinetic.analytics.CalendarFeatures
import dev.kinetic.analytics.CalendarImpact
import dev.kinetic.analytics.Category
import dev.kinetic.analytics.Classified
import dev.kinetic.analytics.MorningBrief
import dev.kinetic.calendar.CalInfo
import dev.kinetic.calendar.CalendarSource
import dev.kinetic.model.HealthType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Calendar, read-only: picks the real provider or the fake one, applies your selected calendars, classifies
 * events (your corrections first), and derives the morning brief, Explore features and "after the fact" impact.
 * Event titles are never stored; only your corrections (normalised title → category) live in the encrypted DB.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CalendarRepository(
    private val holder: DatabaseHolder,
    private val repo: HealthRepository,
    private val settings: Settings,
    private val provider: CalendarSource,
    private val fake: CalendarSource,
) {
    private val dao = holder.db.filterNotNull().map { it.dao() }
    private val tick = MutableStateFlow(0)
    private val zone get() = ZoneId.systemDefault()

    /** Call after the permission dialog closes so the permission check runs again. */
    fun refresh() { tick.value++ }

    private val source: Flow<CalendarSource?> = combine(settings.fakeMode, settings.calendarOn, tick) { f, on, _ ->
        when { f -> fake; on && provider.hasPermission() -> provider; else -> null }
    }

    val connected: Flow<Boolean> = source.map { it != null }
    fun hasPermission() = provider.hasPermission()

    fun calendars(): Flow<List<CalInfo>> = source.flatMapLatest { it?.calendars() ?: flowOf(emptyList()) }
    val selectedIds: Flow<Set<Long>?> = settings.calendarIds

    private val rules: Flow<Map<String, CalCategory>> = dao.flatMapLatest { d ->
        d.observeCalendarRules().map { l -> l.mapNotNull { r -> runCatching { CalCategory.valueOf(r.category) }.getOrNull()?.let { r.titleKey to it } }.toMap() }
    }

    fun events(fromMs: Long, toMs: Long): Flow<List<Classified>> = combine(source, settings.calendarIds) { s, ids -> s to ids }
        .flatMapLatest { (s, ids) -> s?.events(fromMs, toMs, ids) ?: flowOf(emptyList()) }
        .combine(rules) { evs, r -> evs.map { CalendarClassifier.classify(it, r) } }

    suspend fun correct(title: String, category: CalCategory?) {
        val d = dao.first(); val key = CalendarClassifier.key(title)
        if (category == null) d.deleteCalendarRule(key) else d.upsertCalendarRule(CalendarRuleEntity(key, category.name, System.currentTimeMillis()))
    }

    suspend fun setOn(on: Boolean) { settings.setCalendarOn(on); refresh() }
    suspend fun toggleCalendar(id: Long, all: List<Long>) {
        val cur = settings.calendarIds.first() ?: all.toSet()
        settings.setCalendarIds(if (id in cur) cur - id else cur + id)
    }

    /** Explore hook: per-day calendar features. */
    val features = ExtraFeatures { fromDay, toDay ->
        val from = LocalDate.ofEpochDay(fromDay); val to = LocalDate.ofEpochDay(toDay)
        events(repo.dayStartMs(from), repo.dayStartMs(to.plusDays(1))).map { evs -> if (evs.isEmpty()) emptyList() else CalendarFeatures.build(evs, fromDay, toDay, zone) }
    }

    /** Today's plan + tomorrow's first event → brief. Null when no calendar is connected. */
    fun brief(date: LocalDate, recovery: Flow<Int?>, needMin: Flow<Int?>): Flow<Brief?> = connected.flatMapLatest { on ->
        if (!on) flowOf(null) else combine(
            events(repo.dayStartMs(date), repo.dayStartMs(date.plusDays(2))),
            recovery, needMin, usualWakeMin(date),
        ) { evs, r, need, wake ->
            val split = repo.dayStartMs(date.plusDays(1))
            MorningBrief.build(r, evs.filter { it.event.startMs < split }, evs.filter { it.event.startMs >= split }, System.currentTimeMillis(), date.plusDays(1), need, wake, zone)
        }
    }

    /** Median wake time (minutes after midnight) over the last 14 main sleeps; needs 5. */
    fun usualWakeMin(date: LocalDate): Flow<Int?> = repo.nights(14, date).map { ns ->
        ns.filter { it.mainSleep }.map { Instant.ofEpochMilli(it.endMs).atZone(zone).let { z -> z.hour * 60.0 + z.minute } }
            .takeIf { it.size >= 5 }?.let { Baseline.median(it).toInt() }
    }

    /** "After the fact": last 60 days of events vs heart rate, exercise and sleep. */
    fun impact(days: Int = 60): Flow<CalendarImpact.Result?> = connected.flatMapLatest { on ->
        if (!on) flowOf(null) else {
            val to = repo.today(); val from = to.minusDays(days.toLong())
            val fromMs = repo.dayStartMs(from); val toMs = System.currentTimeMillis()
            combine(
                events(fromMs, toMs), repo.heartRate(fromMs, toMs), repo.activities(fromMs, toMs),
                repo.daily(HealthType.DAILY_RESTING_HR, days + 1, to), repo.sleepMinutes(days + 2, to.plusDays(1)),
            ) { evs, hr, acts, rest, sleep ->
                CalendarImpact.compute(
                    evs.filter { it.event.endMs <= toMs }, hr,
                    acts.filter { it.category != Category.RIDE && !it.rejected }.map { it.startMs to it.endMs },
                    rest.mapNotNull { d -> d.value?.let { d.epochDay to it } }.toMap(),
                    sleep.mapNotNull { d -> d.value?.let { d.epochDay to it } }.toMap(), zone,
                )
            }
        }
    }
}
