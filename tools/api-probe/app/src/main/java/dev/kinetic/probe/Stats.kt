package dev.kinetic.probe

import java.time.Duration
import java.time.Instant

/** A point's time span as reported by the API. For instant samples, start == end. */
data class Span(val start: Instant, val end: Instant)

data class SeriesStats(
    val count: Int,
    val first: Instant?,
    val last: Instant?,
    val medianStepSec: Double?,
    val p10StepSec: Double?,
    val p90StepSec: Double?,
    val gapCount: Int,
    val largestGapSec: Long?,
    val newestAgeSec: Long?,
) {
    fun describe(): String = if (count == 0) "no data" else buildString {
        append("n=$count  span=$first → $last")
        append("  step median=${fmt(medianStepSec)}s p10=${fmt(p10StepSec)}s p90=${fmt(p90StepSec)}s")
        append("  gaps(>3×median, ≥10min)=$gapCount largest=${largestGapSec?.let { human(it) } ?: "–"}")
        append("  newest age=${newestAgeSec?.let { human(it) } ?: "–"}")
    }

    companion object {
        private fun fmt(d: Double?) = d?.let { "%.1f".format(it) } ?: "–"
        fun human(sec: Long): String = when {
            sec < 120 -> "${sec}s"
            sec < 7200 -> "${sec / 60}min"
            sec < 172800 -> "%.1fh".format(sec / 3600.0)
            else -> "%.1fd".format(sec / 86400.0)
        }
    }
}

object Stats {
    /** Gap threshold: a step counts as a gap if > 3× median and at least [minGapSec]. */
    fun compute(spans: List<Span>, now: Instant, minGapSec: Long = 600): SeriesStats {
        if (spans.isEmpty()) return SeriesStats(0, null, null, null, null, null, 0, null, null)
        val sorted = spans.sortedBy { it.start }
        val steps = sorted.zipWithNext { a, b -> Duration.between(a.start, b.start).seconds.toDouble() }
            .filter { it >= 0 }
        val median = percentile(steps, 0.5)
        val threshold = median?.let { maxOf(it * 3, minGapSec.toDouble()) }
        val gaps = if (threshold == null) emptyList() else steps.filter { it > threshold }
        val newestEnd = sorted.maxOf { it.end }
        return SeriesStats(
            count = sorted.size,
            first = sorted.first().start,
            last = newestEnd,
            medianStepSec = median,
            p10StepSec = percentile(steps, 0.1),
            p90StepSec = percentile(steps, 0.9),
            gapCount = gaps.size,
            largestGapSec = steps.maxOrNull()?.toLong(),
            newestAgeSec = Duration.between(newestEnd, now).seconds,
        )
    }

    /** Nearest-rank percentile; null for empty input. */
    fun percentile(values: List<Double>, p: Double): Double? {
        if (values.isEmpty()) return null
        val s = values.sorted()
        val idx = ((p * s.size).let { kotlin.math.ceil(it).toInt() } - 1).coerceIn(0, s.size - 1)
        return s[idx]
    }

    /** Spans of [points] falling inside [window] (by start time). */
    fun within(points: List<Span>, window: Span): List<Span> =
        points.filter { !it.start.isBefore(window.start) && it.start.isBefore(window.end) }
}

/** Bluetooth Heart Rate Measurement (0x2A37) parser, per the GATT spec. */
data class HrMeasurement(val bpm: Int, val sensorContact: Boolean?, val energyKj: Int?, val rrMs: List<Double>)

object HrParser {
    fun parse(b: ByteArray): HrMeasurement? {
        if (b.isEmpty()) return null
        val flags = b[0].toInt() and 0xFF
        var i = 1
        val bpm: Int
        if (flags and 0x01 != 0) {
            if (b.size < i + 2) return null
            bpm = u16(b, i); i += 2
        } else {
            if (b.size < i + 1) return null
            bpm = b[i].toInt() and 0xFF; i += 1
        }
        val contactSupported = flags and 0x04 != 0
        val contact = if (contactSupported) flags and 0x02 != 0 else null
        var energy: Int? = null
        if (flags and 0x08 != 0) {
            if (b.size < i + 2) return null
            energy = u16(b, i); i += 2
        }
        val rr = mutableListOf<Double>()
        if (flags and 0x10 != 0) {
            while (i + 1 < b.size) { rr += u16(b, i) * 1000.0 / 1024.0; i += 2 }
        }
        return HrMeasurement(bpm, contact, energy, rr)
    }

    private fun u16(b: ByteArray, i: Int) = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
}
