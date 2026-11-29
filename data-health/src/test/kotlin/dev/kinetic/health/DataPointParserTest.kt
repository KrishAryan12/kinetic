package dev.kinetic.health

import dev.kinetic.model.HealthType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Fixtures mirror the live payload shapes captured in Phase 0 (values are synthetic). */
class DataPointParserTest {
    private fun j(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun ms(s: String) = Instant.parse(s).toEpochMilli()

    private val stepsJson = """{"dataSource":{"recordingMethod":"PASSIVELY_MEASURED","device":{"formFactor":"FITNESS_BAND","manufacturer":"Google"},"application":{"packageName":"com.google.android.apps.fitness"},"platform":"FITBIT"},
        "steps":{"interval":{"startTime":"2026-11-29T03:00:00Z","startUtcOffset":"19800s","endTime":"2026-11-29T03:01:00Z","endUtcOffset":"19800s",
        "civilStartTime":{"date":{"year":2026,"month":11,"day":29},"time":{"hours":8,"minutes":30,"seconds":0,"nanos":0}}},"count":"87"}}"""

    @Test fun stepsIntervalWithStringCount() {
        val p = DataPointParser.parse(HealthType.STEPS, j(stepsJson)) as Parsed.Sample
        assertEquals(87.0, p.r.value, 0.0)
        assertEquals("count", p.r.field)
        assertEquals(ms("2026-11-29T03:00:00Z"), p.r.startMs)
        assertEquals(ms("2026-11-29T03:01:00Z"), p.r.endMs)
        assertEquals(19800, p.r.offsetSec)
        assertEquals("FITBIT|PASSIVELY_MEASURED|FITNESS_BAND|com.google.android.apps.fitness", p.r.source.key)
    }

    @Test fun distanceMillimeters() {
        val p = DataPointParser.parse(HealthType.DISTANCE, j(stepsJson.replace("\"steps\":", "\"distance\":").replace("\"count\":\"87\"", "\"millimeters\":\"64500\""))) as Parsed.Sample
        assertEquals(64500.0, p.r.value, 0.0)
        assertEquals("millimeters", p.r.field)
    }

    @Test fun exerciseSessionKeepsTypeSourceAndPayload() {
        val p = DataPointParser.parse(HealthType.EXERCISE, j("""{"name":"users/1/dataTypes/exercise/dataPoints/42",
            "dataSource":{"recordingMethod":"MANUAL","device":{"formFactor":"PHONE"},"platform":"FITBIT"},
            "exercise":{"interval":{"startTime":"2026-11-28T14:30:00Z","startUtcOffset":"19800s","endTime":"2026-11-28T15:30:00Z","endUtcOffset":"19800s"},
            "exerciseType":"BADMINTON","displayName":"Badminton","activeDuration":"3600s",
            "metricsSummary":{"averageHeartRateBeatsPerMinute":"145","caloriesKcal":410},"updateTime":"2026-11-28T15:31:00Z"}}""")) as Parsed.Session
        assertEquals("users/1/dataTypes/exercise/dataPoints/42", p.r.remoteName)
        assertEquals("BADMINTON", p.r.subtype)
        assertTrue(p.r.source.isManual)
        assertEquals(3_600_000L, p.r.durationMs)
        assertEquals(LocalDate.of(2026, 11, 28), p.r.localDate)
        assertTrue(p.r.payloadJson.contains("averageHeartRateBeatsPerMinute"))
        assertEquals(ms("2026-11-28T15:31:00Z"), p.r.updateTimeMs)
    }

    @Test fun sleepCrossingMidnightBelongsToWakeDate() {
        val p = DataPointParser.parse(HealthType.SLEEP, j("""{"name":"users/1/dataTypes/sleep/dataPoints/9","sleep":{
            "interval":{"startTime":"2026-11-28T17:45:00Z","startUtcOffset":"19800s","endTime":"2026-11-29T01:20:00Z","endUtcOffset":"19800s"},
            "type":"STAGES","stages":[{"startTime":"2026-11-28T17:45:00Z","endTime":"2026-11-28T18:10:00Z","type":"LIGHT"}]}}""")) as Parsed.Session
        assertEquals("STAGES", p.r.subtype)
        assertEquals(LocalDate.of(2026, 11, 29), p.r.localDate)
    }

    @Test fun heartRateSampleTime() {
        val p = DataPointParser.parse(HealthType.HEART_RATE, j("""{"heartRate":{"sampleTime":{"physicalTime":"2026-11-29T10:00:05Z","utcOffset":"19800s"},
            "metadata":{"motionContext":"ACTIVE"},"beatsPerMinute":"151"}}""")) as Parsed.Sample
        assertEquals(151.0, p.r.value, 0.0)
        assertEquals(p.r.startMs, p.r.endMs)
    }

    @Test fun dailyWithUnverifiedFieldUsesFirstNumericLeafAndRecordsPath() {
        val p = DataPointParser.parse(HealthType.DAILY_HRV, j("""{"dailyHeartRateVariability":{"date":{"year":2026,"month":11,"day":29},
            "metadata":{"version":3},"averageHeartRateVariabilityMilliseconds":41.7}}""")) as Parsed.Daily
        assertEquals(LocalDate.of(2026, 11, 29), p.r.date)
        assertEquals(41.7, p.r.value, 1e-9)
        assertEquals("averageHeartRateVariabilityMilliseconds", p.r.field)
    }

    @Test fun rollupBucket() {
        val r = DataPointParser.parseRollup(HealthType.TOTAL_CALORIES,
            j("""{"startTime":"2026-11-29T10:00:00Z","endTime":"2026-11-29T11:00:00Z","totalCalories":{"kcalSum":96.4}}"""), 19800)!!
        assertEquals(96.4, r.value, 1e-9)
        assertEquals("kcalSum", r.field)
    }

    @Test fun missingTimeOrValueIsSkippedNotZero() {
        assertNull(DataPointParser.parse(HealthType.STEPS, j("""{"steps":{"count":"5"}}""")))
        assertNull(DataPointParser.parse(HealthType.HEART_RATE, j("""{"heartRate":{"sampleTime":{"physicalTime":"2026-11-29T10:00:05Z"}}}""")))
        assertNull(DataPointParser.parse(HealthType.EXERCISE, j("""{"exercise":{"interval":{"startTime":"2026-11-29T10:00:00Z","endTime":"2026-11-29T11:00:00Z"}}}""")))
        assertNull(DataPointParser.parse(HealthType.STEPS, j("""{"distance":{}}""")))
    }
}
