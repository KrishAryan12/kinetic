package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

class ExploreTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    @Test fun ranksAverageTies() {
        assertEquals(listOf(1.0, 2.5, 2.5, 4.0), Stats.ranks(listOf(1.0, 5.0, 5.0, 9.0)).toList())
    }

    @Test fun spearmanKnownValues() {
        assertEquals(1.0, Stats.spearman(listOf(1.0, 2.0, 3.0, 4.0), listOf(10.0, 20.0, 40.0, 80.0)), 1e-12)
        assertEquals(-1.0, Stats.spearman(listOf(1.0, 2.0, 3.0, 4.0), listOf(4.0, 3.0, 2.0, 1.0)), 1e-12)
        // Classic example: x=1..10, y with two swaps → 1 − 6·Σd²/(n(n²−1)) = 1 − 6·4/990
        val y = listOf(2.0, 1.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 10.0, 9.0)
        assertEquals(1 - 24.0 / 990, Stats.spearman((1..10).map { it.toDouble() }, y), 1e-12)
    }

    @Test fun studentPMatchesTables() {
        // t = 2.228, df = 10 → two-sided p = 0.05; t = 2.0, df = 30 → 0.0546
        assertEquals(0.05, Stats.studentP(2.228, 10.0), 5e-4)
        assertEquals(0.0546, Stats.studentP(2.0, 30.0), 5e-4)
        assertEquals(1.0, Stats.studentP(0.0, 5.0), 1e-9)
    }

    @Test fun lgammaKnown() {
        assertEquals(Math.log(24.0), Stats.lgamma(5.0), 1e-10)
        assertEquals(Math.log(Math.sqrt(Math.PI)), Stats.lgamma(0.5), 1e-10)
    }

    @Test fun bhQValues() {
        // p = 0.01, 0.04, 0.03, 0.5 (m = 4) → q = 0.04, 0.0533, 0.0533, 0.5
        val q = Stats.bh(listOf(0.01, 0.04, 0.03, 0.5))
        assertEquals(0.04, q[0], 1e-9); assertEquals(0.04 * 4 / 3, q[1], 1e-9); assertEquals(0.04 * 4 / 3, q[2], 1e-9); assertEquals(0.5, q[3], 1e-9)
    }

    @Test fun theilSenIgnoresOutlier() {
        val x = (1..9).map { it.toDouble() }; val y = x.map { 2 * it }.toMutableList(); y[8] = 500.0
        assertEquals(2.0, Stats.theilSen(x, y)!!, 1e-9)
    }

    @Test fun banisterTrimp() {
        // 60 min, HRr = 0.5 → 60·0.5·0.64·e^0.96
        assertEquals(60 * 0.5 * 0.64 * Math.exp(0.96), Load.banister(60.0, 125.0, 60.0, 190.0)!!, 1e-9)
        assertNull(Load.banister(60.0, null, 60.0, 190.0))
    }

    @Test fun acwrNeedsHistory() {
        assertNull(Load.acwr(List(20) { 10.0 }))
        val r = Load.acwr(List(21) { 10.0 } + List(7) { 20.0 })!!
        assertEquals(20.0, r.acute, 1e-9); assertEquals((21 * 10.0 + 7 * 20) / 28, r.chronic, 1e-9)
    }

    @Test fun relationshipFoundAndLagged() {
        // Steps on day d drive deep sleep on d+1; HRV is noise.
        val days = (0L until 60L).map { 20_000L + it }
        val rnd = java.util.Random(7)
        val steps = days.map { 4000.0 + rnd.nextInt(8000) }
        val deep = days.indices.map { i -> if (i == 0) null else 40 + steps[i - 1] / 400 + rnd.nextGaussian() * 2 }
        val hrv = days.map { 45 + rnd.nextGaussian() * 5 }
        val feats = DayMatrixBuilder.base.filter { it.key in setOf("steps", "deep_min", "hrv") }
        val m = DayMatrix(days, feats, mapOf("steps" to steps, "deep_min" to deep, "hrv" to hrv))
        val rs = Relations.all(m, maxLag = 3, adjust = false)
        val best = Relations.findings(rs).first()
        assertEquals("steps", best.x.key); assertEquals("deep_min", best.y.key); assertEquals(1, best.lag)
        assertTrue(best.rho > 0.8); assertEquals(Confidence.SOLID, best.confidence)
        assertTrue(best.highY > best.lowY)
        assertTrue(rs.none { it.x.key == "hrv" && it.y.key == "steps" && it.confidence == Confidence.SOLID })
    }

    @Test fun noFindingsFromNoise() {
        val days = (0L until 60L).map { 20_000L + it }
        val rnd = java.util.Random(3)
        val feats = DayMatrixBuilder.base.filter { it.key in setOf("steps", "deep_min", "hrv", "rhr") }
        val m = DayMatrix(days, feats, feats.associate { f -> f.key to days.map { rnd.nextGaussian() } })
        assertTrue(Relations.findings(Relations.all(m)).isEmpty())
    }

    @Test fun tagGroupsAndWeekdayAdjust() {
        val days = (0L until 56L).map { 20_000L + it }
        val tag = days.map { if (it % 4 == 0L) 1.0 else 0.0 }
        val hrv = days.indices.map { i -> if (i > 0 && tag[i - 1] == 1.0) 35.0 + i % 3 else 48.0 + i % 3 }
        val f = Feature("tag:Alcohol", "Alcohol", "", FGroup.TAG, Phase.DAY, binary = true)
        val m = DayMatrix(days, listOf(f, DayMatrixBuilder.base.first { it.key == "hrv" }), mapOf(f.key to tag, "hrv" to hrv))
        val r = Relations.test(m, f, m.feature("hrv")!!, 1, adjust = false)!!
        assertTrue(r.highY < r.lowY - 10); assertEquals(-1, r.goodness)
        assertTrue(r.sentence(), r.sentence().startsWith("After days tagged alcohol, HRV the next morning averaged"))
        // Weekday adjustment removes a pure weekday pattern.
        val weekly = days.map { if (java.time.LocalDate.ofEpochDay(it).dayOfWeek.value >= 6) 10.0 else 0.0 }
        assertTrue(Relations.weekdayAdjust(days, weekly).all { abs(it!! - weekly.average()) < 1e-9 })
    }

    @Test fun derivedPairsSkipped() {
        val days = (0L until 30L).map { 20_000L + it }
        val f = DayMatrixBuilder.base.filter { it.key in setOf("exercise_min", "load", "bedtime", "midpoint") }
        val m = DayMatrix(days, f, f.associate { it.key to days.map { d -> d.toDouble() } })
        val pairs = Relations.pairsFor(m, 1)
        assertTrue(pairs.none { setOf(it.first.key, it.second.key) == setOf("exercise_min", "load") })
        assertTrue(pairs.none { setOf(it.first.key, it.second.key) == setOf("bedtime", "midpoint") })
        val sleepF = DayMatrixBuilder.base.filter { it.key in setOf("rem_min", "awakenings", "bedtime", "sleep_min") }
        val m2 = DayMatrix(days, sleepF, sleepF.associate { it.key to days.map { d -> d.toDouble() } })
        assertTrue(Relations.pairsFor(m2, 2).none { it.third == 0 }) // same-night structure skipped
        assertTrue(Relations.pairsFor(m2, 2).any { it.third == 1 })  // tonight → next night still tested
        assertEquals("7 h 32 min", DayMatrixBuilder.base.first { it.key == "sleep_min" }.fmt(452.0))
    }

    @Test fun builderAlignsNightsToWakeDayAndKeepsMissing() {
        val d0 = LocalDate.of(2026, 11, 2)
        val night = SleepNight(d0.minusDays(1).atTime(23, 30).atZone(zone).toInstant().toEpochMilli(), d0.atTime(7, 0).atZone(zone).toInstant().toEpochMilli(), 19800,
            listOf(StageSpan(d0.minusDays(1).atTime(23, 30).atZone(zone).toInstant().toEpochMilli(), d0.atTime(7, 0).atZone(zone).toInstant().toEpochMilli(), Stage.LIGHT)), null, true)
        val nights = (0L until 10L).map { k -> night.copy(startMs = night.startMs + k * 86_400_000, endMs = night.endMs + k * 86_400_000, stages = night.stages.map { it.copy(startMs = it.startMs + k * 86_400_000, endMs = it.endMs + k * 86_400_000) }) }
        val m = DayMatrixBuilder.build(ExploreInputs(d0, d0.plusDays(11), zone, emptyMap(), nights, emptyMap(), emptyList(), emptyList(), emptyMap(), null, null, null))
        val bed = m.col("bedtime")!!
        assertEquals(-30.0, bed[0]!!, 1e-9); assertEquals(450.0, m.col("sleep_min")!![0]!!, 1e-9)
        assertNull(m.col("sleep_min")!![11]) // no night → missing, not zero
        assertEquals("23:30", Feature.clock(-30.0))
        assertNull(m.col("exercise_min")) // no band data at all → feature dropped
    }

    @Test fun sriPerfectlyRegularIs100() {
        val d0 = LocalDate.of(2026, 11, 2)
        val nights = (0L until 8L).map { k ->
            val a = d0.plusDays(k).atTime(0, 0).atZone(zone).toInstant().toEpochMilli(); val b = a + 7 * 3_600_000
            SleepNight(a, b, 19800, emptyList(), null, true)
        }
        assertEquals(100, Regularity.sri(nights, d0, d0.plusDays(7), zone)!!.first)
    }

    @Test fun socialJetlagAndChangePoint() {
        val sat = LocalDate.of(2026, 11, 7).toEpochDay()
        val mids = (sat - 6..sat + 7).associateWith { d -> if (LocalDate.ofEpochDay(d).dayOfWeek.value >= 6) 300.0 else 210.0 }
        assertEquals(90.0, Regularity.socialJetlag(mids)!!, 1e-9)
        val days = (0L until 40L).toList(); val v = days.map { if (it < 20) 55.0 + it % 2 else 60.0 + it % 2 }
        val cp = ChangePoints.find("rhr", days, v)!!
        assertEquals(20L, cp.atDay); assertEquals(5.0, cp.after - cp.before, 1e-9)
        assertNull(ChangePoints.find("rhr", days, days.map { 55.0 + it % 2 }))
    }

    @Test fun hrRecoveryAndDip() {
        val end = 1_000_000L
        val hr = listOf(end - 60_000 to 170.0, end to 165.0, end + 60_000 to 140.0, end + 120_000 to 120.0)
        val (r1, r2) = HeartRate.recovery(hr, end)
        assertEquals(30.0, r1!!, 1e-9); assertEquals(50.0, r2!!, 1e-9)
        val asleep = (0 until 120).map { it * 60_000L to 54.0 }; val awake = (0 until 120).map { it * 60_000L to 72.0 }
        assertEquals(25.0, HeartRate.nightDip(asleep, awake)!!.first, 1e-9)
        assertNotNull(Weekday.profile((0L until 14L).toList(), (0 until 14).map { 1.0 })[0].first)
    }
}
