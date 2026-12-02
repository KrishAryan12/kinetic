package dev.kinetic.local

import dev.kinetic.analytics.DayValue
import dev.kinetic.analytics.IntervalMerge
import dev.kinetic.analytics.Activity
import dev.kinetic.analytics.ActivityMerge
import dev.kinetic.analytics.Category
import dev.kinetic.analytics.LocalActivity
import dev.kinetic.analytics.Origin
import dev.kinetic.analytics.RawSession
import dev.kinetic.analytics.RemoteActivity
import dev.kinetic.analytics.SessionNote
import dev.kinetic.analytics.Verdict
import dev.kinetic.analytics.SleepNight
import dev.kinetic.analytics.Stage
import dev.kinetic.analytics.StageSpan
import dev.kinetic.model.HealthType
import dev.kinetic.model.Source
import dev.kinetic.model.TimeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import java.time.LocalDate
import java.time.ZoneId

/** Read side for the UI. Turns rows into the pure analytics inputs. Missing days are explicit nulls. */
@OptIn(ExperimentalCoroutinesApi::class)
class HealthRepository(
    private val holder: DatabaseHolder,
    /** What you've told Kinetic about yourself; overrides and age-based estimates feed the baselines. */
    private val profile: Flow<dev.kinetic.analytics.Profile> = kotlinx.coroutines.flow.flowOf(dev.kinetic.analytics.Profile()),
) {
    private val dao: Flow<KineticDao> = holder.db.filterNotNull().map { it.dao() }
    private val zone get() = ZoneId.systemDefault()

    fun today(): LocalDate = LocalDate.now(zone)
    fun dayStartMs(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()

    val lastSyncMs: Flow<Long?> = dao.flatMapLatest { it.observeLastSync() }

    /** Daily-type values for [days] local days ending [end], one entry per day, null where missing. */
    fun daily(type: HealthType, days: Int, end: LocalDate = today()): Flow<List<DayValue>> =
        dao.flatMapLatest { d ->
            val from = end.minusDays(days - 1L).toEpochDay()
            d.observeDaily(type.id, from, end.toEpochDay()).map { rows ->
                val byDay = rows.groupBy { it.epochDay }.mapValues { (_, v) -> v.first().value }
                (from..end.toEpochDay()).map { DayValue(it, byDay[it]) }
            }
        }

    /** Main-sleep nights whose wake date falls in the window. */
    fun nights(days: Int, end: LocalDate = today()): Flow<List<SleepNight>> =
        dao.flatMapLatest { d ->
            val from = dayStartMs(end.minusDays(days.toLong())) - 12 * 3_600_000L
            d.observeSessionsOfType(HealthType.SLEEP.id, from, dayStartMs(end.plusDays(1))).map { rows -> rows.mapNotNull(::parseNight) }
        }

    /** Asleep minutes per wake date (main sleep only), null where no night was recorded. */
    fun sleepMinutes(days: Int, end: LocalDate = today()): Flow<List<DayValue>> = nights(days, end).map { ns ->
        val byDay = ns.filter { it.mainSleep }.groupBy { TimeUtil.localDate(it.endMs, it.offsetSec).toEpochDay() }
            .mapValues { (_, v) -> v.maxOf { n -> dev.kinetic.analytics.SleepCalc.stats(n).asleepMin }.toDouble() }
        val from = end.minusDays(days - 1L).toEpochDay()
        (from..end.toEpochDay()).map { DayValue(it, byDay[it]) }
    }

    /**
     * Band-detected sessions, Kinetic's written-back logs and local-only logs merged into one activity list
     * (ActivityMerge v1). Rejected detections are included with rejected = true so the UI can offer undo.
     */
    fun activities(fromMs: Long, toMs: Long): Flow<List<Activity>> = dao.flatMapLatest { d ->
        combine(
            d.observeSessionsOfType(HealthType.EXERCISE.id, fromMs, toMs),
            d.observeLogs(fromMs, toMs),
            d.observeNotes(),
        ) { rows, logs, notes ->
            ActivityMerge.merge(
                rows.map(::remoteActivity),
                logs.filter { it.kind == "ACTIVITY" }.map { LocalActivity(it.id, it.type ?: "OTHER", it.startMs, it.endMs, it.remoteName, it.rpe, it.notes) },
                notes.map { SessionNote(it.remoteName, it.verdict?.let { v -> runCatching { Verdict.valueOf(v) }.getOrNull() }, it.typeOverride, it.rpe, it.notes) },
            )
        }
    }

    /** One activity by key ("r:<remote>" or "l:<local id>"). A local log that later merged is still found by its id. */
    fun activity(key: String): Flow<Activity?> = dao.flatMapLatest { d ->
        val id = key.drop(2)
        val window: Flow<Pair<Long, Long>?> =
            if (key.startsWith("r:")) d.observeSession(id).map { it?.let { s -> s.startMs to s.endMs } }
            else d.observeLog(id).map { it?.let { l -> l.startMs to l.endMs } }
        window.flatMapLatest { w ->
            if (w == null) flowOf(null)
            else activities(w.first - 3 * 3_600_000L, w.second + 3 * 3_600_000L).map { list ->
                list.firstOrNull { it.key == key } ?: list.firstOrNull { key.startsWith("l:") && it.localId == id }
            }
        }
    }

    /** Sessions for the day trace: sleep and meals as stored, activities merged, rejected detections dropped. */
    fun sessions(fromMs: Long, toMs: Long): Flow<List<RawSession>> = dao.flatMapLatest { d ->
        combine(d.observeSessionsOverlapping(fromMs, toMs), d.observeLogs(fromMs, toMs), activities(fromMs, toMs)) { rows, logs, acts ->
            val written = logs.mapNotNull { it.remoteName }.toSet()
            val other = rows.filter { it.type != HealthType.EXERCISE.id && it.remoteName !in written }
                .map { RawSession(it.remoteName, it.type, it.subtype, it.title, it.startMs, it.endMs, Source.parse(it.source).isManual) }
            val meals = logs.filter { it.kind == "MEAL" }.map { RawSession("l:${it.id}", "nutrition-log", null, it.title ?: "Meal", it.startMs, maxOf(it.endMs, it.startMs + 15 * 60_000L), true) }
            val ex = acts.filterNot { it.rejected }.map { a ->
                RawSession(a.key, "exercise", a.type, a.label, a.startMs, a.endMs, manual = a.origin != Origin.AUTO || (a.category == Category.RIDE && !a.needsConfirm))
            }
            other + meals + ex
        }
    }

    /**
     * Total of an interval type (steps, distance) over a time range, merged across sources so the phone and the band
     * aren't both counted (IntervalMerge v1). Null when there are no records at all.
     */
    fun intervalSum(type: HealthType, fromMs: Long, toMs: Long): Flow<Double?> = dao.flatMapLatest { d ->
        d.observeSamples(type.id, fromMs - 6 * 3_600_000L, toMs).map { rows -> IntervalMerge.total(rows.map { it.span() }, fromMs, toMs) }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    /** Hourly totals of an interval type (steps) from [startMs], merged across sources; null hours had no record. */
    fun hourly(type: HealthType, startMs: Long, hours: Int = 24): Flow<List<Double?>> = dao.flatMapLatest { d ->
        d.observeSamples(type.id, startMs - 6 * 3_600_000L, startMs + hours * 3_600_000L).map { rows ->
            val spans = rows.map { it.span() }
            (0 until hours).map { i -> IntervalMerge.total(spans, startMs + i * 3_600_000L, startMs + (i + 1) * 3_600_000L) }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    /** Resting heart rate median over the last 60 days and highest heart rate in the last 180 days (load inputs). */
    fun loadBaselines(): Flow<Pair<Double?, Double?>> = dao.flatMapLatest { d ->
        // Highest heart rate in 180 days. Scanning months of samples took tens of seconds and, as a live query,
        // re-ran after every sync write while holding up every screen that needed it. Now the scan runs at most every
        // 6 hours and the result is kept in memory; until the first one lands, this emits null (zones use defaults).
        val max = kotlinx.coroutines.flow.flow {
            val now = System.currentTimeMillis()
            if (now - maxHrAt >= 6 * 3_600_000L) {
                maxHrAt = now
                emit(maxHr.value)
                runCatching { d.maxOnce(HealthType.HEART_RATE.id, now - 180 * 86_400_000L) }
                    .onSuccess { maxHr.value = it }.onFailure { if (it is kotlinx.coroutines.CancellationException) { maxHrAt = 0L; throw it } else maxHrAt = 0L }
            }
            emitAll(maxHr)
        }
        combine(daily(HealthType.DAILY_RESTING_HR, 60), max, profile) { rhr, m, p ->
            val rest = p.restHrOverride?.toDouble() ?: rhr.mapNotNull { it.value }.takeIf { it.size >= 7 }?.let(dev.kinetic.analytics.Baseline::median)
            // Your override, else the higher of the highest you've reached and the age estimate (Tanaka).
            val maxHr = if (p.maxHrOverride == null && p.birthYear == null) m else dev.kinetic.analytics.Body.maxHr(p, today().year, m)
            rest to maxHr
        }
    }.distinctUntilChanged()

    private val maxHr = kotlinx.coroutines.flow.MutableStateFlow<Double?>(null)
    @Volatile private var maxHrAt = 0L

    fun sessionPayload(remoteName: String, fromMs: Long, toMs: Long): Flow<SessionEntity?> = dao.flatMapLatest { d ->
        d.observeSessionsOverlapping(fromMs, toMs).map { rows -> rows.firstOrNull { it.remoteName == remoteName } }
    }

    /** Heart rate points (time, bpm): full detail where kept, per-minute means beyond the detail window. */
    fun heartRate(fromMs: Long, toMs: Long): Flow<List<Pair<Long, Double>>> = dao.flatMapLatest { d ->
        combine(d.observeSamples(HealthType.HEART_RATE.id, fromMs, toMs), d.observeAggs(HealthType.HEART_RATE.id, fromMs, toMs)) { s, a ->
            (s.map { it.startMs to it.value } + a.map { it.minuteStartMs + 30_000 to it.mean }).sortedBy { it.first }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    /** Per-day totals for interval types (steps), merged across sources. Days without any record are null, not 0. */
    fun dailySum(type: HealthType, days: Int, end: LocalDate = today()): Flow<List<DayValue>> = dao.flatMapLatest { d ->
        val from = end.minusDays(days - 1L)
        val offMs = zone.rules.getOffset(java.time.Instant.now()).totalSeconds * 1000L
        // SQLite returns one fingerprint row per day; a day (with its neighbours, for records crossing midnight) is
        // re-read and re-merged only when its fingerprint changes. The one-minute live sync then costs one day, not months.
        d.observeDayPrints(type.id, offMs, dayStartMs(from) - SIX_H, dayStartMs(end.plusDays(1)) + SIX_H).distinctUntilChanged().map { prints ->
            val by = prints.associateBy { it.day }
            (from.toEpochDay()..end.toEpochDay()).map { day ->
                val fp = listOf(by[day - 1], by[day], by[day + 1])
                if (by[day] == null) return@map DayValue(day, null)
                val key = type.id + ":" + day
                val hit = dayCache[key]
                if (hit != null && hit.first == fp) return@map DayValue(day, hit.second)
                val s = dayStartMs(LocalDate.ofEpochDay(day)); val e = dayStartMs(LocalDate.ofEpochDay(day + 1))
                val v = IntervalMerge.total(d.samples(type.id, s - SIX_H, e).map { it.span() }, s, e)
                dayCache[key] = fp to v
                DayValue(day, v)
            }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    private val dayCache = java.util.concurrent.ConcurrentHashMap<String, Pair<List<DayPrint?>, Double?>>()

    private fun SampleEntity.span() = IntervalMerge.Span(startMs, endMs, value, source, offsetSec)

    companion object {
        private const val SIX_H = 6 * 3_600_000L
        private val json = Json { ignoreUnknownKeys = true }

        /** Parses a stored sleep body (verified live shape, Phase 0). */
        fun parseNight(e: SessionEntity): SleepNight? = runCatching {
            val body = json.parseToJsonElement(e.payloadJson).jsonObject
            val stages = body["stages"]?.jsonArray.orEmpty().mapNotNull { el ->
                val o = el.jsonObject
                val a = TimeUtil.parseInstantMs(o.str("startTime")) ?: return@mapNotNull null
                val b = TimeUtil.parseInstantMs(o.str("endTime")) ?: return@mapNotNull null
                StageSpan(a, b, Stage.of(o.str("type")))
            }
            val summary = body["summary"] as? JsonObject
            val meta = body["metadata"] as? JsonObject
            SleepNight(
                startMs = e.startMs, endMs = e.endMs, offsetSec = e.endOffsetSec, stages = stages,
                apiMinutesAsleep = summary?.get("minutesAsleep")?.jsonPrimitive?.let { it.intOrNull ?: it.content.toIntOrNull() },
                mainSleep = meta?.get("mainSleep")?.jsonPrimitive?.booleanOrNull ?: true,
            )
        }.getOrNull()

        private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.content

        /** Exercise row → merge input. Average HR and calories come from the stored metricsSummary when present. */
        fun remoteActivity(e: SessionEntity): RemoteActivity {
            val ms = runCatching { json.parseToJsonElement(e.payloadJson).jsonObject["metricsSummary"] as? JsonObject }.getOrNull()
            fun num(k: String) = ms?.get(k)?.jsonPrimitive?.content?.toDoubleOrNull()
            return RemoteActivity(e.remoteName, e.subtype, e.title, e.startMs, e.endMs, Source.parse(e.source).isManual, num("averageHeartRateBeatsPerMinute"), num("caloriesKcal"))
        }
    }
}
