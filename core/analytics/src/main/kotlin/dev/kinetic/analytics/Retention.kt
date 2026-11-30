package dev.kinetic.analytics

import dev.kinetic.model.HealthType
import dev.kinetic.model.SampleRecord
import dev.kinetic.model.Source

/** Per-minute aggregate kept after full-resolution samples age out (tiered retention). */
data class MinuteAgg(
    val type: HealthType,
    val minuteStartMs: Long,
    val offsetSec: Int,
    val source: Source,
    val count: Int,
    val min: Double,
    val max: Double,
    val mean: Double,
)

object Retention {
    const val VERSION = 1

    /**
     * Collapses samples into one aggregate per (source, UTC minute). Sources are never mixed, so band and phone
     * data stay separable. Lossless for min/max/mean/count per minute; the original sampling rhythm is dropped.
     */
    fun compactToMinutes(samples: List<SampleRecord>): List<MinuteAgg> =
        samples.groupBy { Triple(it.type, it.source, it.startMs - Math.floorMod(it.startMs, 60_000L)) }
            .map { (k, xs) ->
                MinuteAgg(
                    type = k.first, minuteStartMs = k.third, offsetSec = xs.first().offsetSec, source = k.second,
                    count = xs.size, min = xs.minOf { it.value }, max = xs.maxOf { it.value }, mean = xs.sumOf { it.value } / xs.size,
                )
            }
            .sortedWith(compareBy({ it.minuteStartMs }, { it.source.key }))

    /** Cut-off before which full-resolution samples of [type] are compacted. Null if the type is never compacted. */
    fun detailCutoffMs(type: HealthType, nowMs: Long): Long? =
        if (type.detailDays == Int.MAX_VALUE) null else nowMs - type.detailDays * 86_400_000L
}
