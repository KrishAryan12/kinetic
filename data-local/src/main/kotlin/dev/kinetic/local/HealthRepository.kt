package dev.kinetic.local

import dev.kinetic.analytics.DayValue
import dev.kinetic.analytics.RawSession
import dev.kinetic.analytics.SleepNight
import dev.kinetic.analytics.Stage
import dev.kinetic.analytics.StageSpan
import dev.kinetic.model.HealthType
import dev.kinetic.model.Source
import dev.kinetic.model.TimeUtil
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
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
class HealthRepository(private val holder: DatabaseHolder) {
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

    fun sessions(fromMs: Long, toMs: Long): Flow<List<RawSession>> = dao.flatMapLatest { d ->
        d.observeSessionsOverlapping(fromMs, toMs).map { rows ->
            rows.map { RawSession(it.remoteName, it.type, it.subtype, it.title, it.startMs, it.endMs, Source.parse(it.source).isManual) }
        }
    }

    fun sessionPayload(remoteName: String, fromMs: Long, toMs: Long): Flow<SessionEntity?> = dao.flatMapLatest { d ->
        d.observeSessionsOverlapping(fromMs, toMs).map { rows -> rows.firstOrNull { it.remoteName == remoteName } }
    }

    /** Heart rate points (time, bpm): full detail where kept, per-minute means beyond the detail window. */
    fun heartRate(fromMs: Long, toMs: Long): Flow<List<Pair<Long, Double>>> = dao.flatMapLatest { d ->
        combine(d.observeSamples(HealthType.HEART_RATE.id, fromMs, toMs), d.observeAggs(HealthType.HEART_RATE.id, fromMs, toMs)) { s, a ->
            (s.map { it.startMs to it.value } + a.map { it.minuteStartMs + 30_000 to it.mean }).sortedBy { it.first }
        }
    }

    /** Per-day totals for interval types (steps). Days without any record are null, not 0. */
    fun dailySum(type: HealthType, days: Int, end: LocalDate = today()): Flow<List<DayValue>> = dao.flatMapLatest { d ->
        val from = end.minusDays(days - 1L)
        d.observeDailySums(type.id, dayStartMs(from) - 86_400_000L).map { rows ->
            val by = rows.associate { it.day to it.total }
            (from.toEpochDay()..end.toEpochDay()).map { DayValue(it, by[it]) }
        }
    }

    companion object {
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
    }
}
