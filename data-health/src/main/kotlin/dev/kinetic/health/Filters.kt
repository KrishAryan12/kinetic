package dev.kinetic.health

import dev.kinetic.model.HealthType
import dev.kinetic.model.Shape
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** How a bound is written for a filter field. */
enum class BoundFormat { RFC3339, CIVIL_DATETIME, DATE }

/** A list() filter field such as `steps.interval.start_time`, with the bound format it takes. */
data class FilterField(val field: String, val format: BoundFormat) {
    fun range(fromMs: Long, toMs: Long, zone: ZoneId): String {
        val f = fmt(fromMs, zone, roundUp = false); val t = fmt(toMs, zone, roundUp = true)
        return "$field >= \"$f\" AND $field < \"$t\""
    }

    fun before(ms: Long, zone: ZoneId) = "$field < \"${fmt(ms, zone, roundUp = false)}\""

    private fun fmt(ms: Long, zone: ZoneId, roundUp: Boolean): String {
        val i = Instant.ofEpochMilli(ms)
        return when (format) {
            BoundFormat.RFC3339 -> i.toString()
            BoundFormat.CIVIL_DATETIME -> LocalDateTime.ofInstant(i, zone).truncatedTo(ChronoUnit.SECONDS).toString()
            BoundFormat.DATE -> LocalDate.ofInstant(i, zone).let { if (roundUp) it.plusDays(1) else it }.toString()
        }
    }

    /** Persisted as "field|FORMAT". */
    fun encode() = "$field|$format"

    companion object {
        fun decode(s: String?): FilterField? {
            val p = s?.split("|") ?: return null
            if (p.size != 2) return null
            return runCatching { FilterField(p[0], BoundFormat.valueOf(p[1])) }.getOrNull()
        }
    }
}

/**
 * Candidate filter fields per type, most likely first. Verified on the live API 2026-11-29:
 * `steps.interval.start_time`, `distance.interval.start_time`, `sleep.interval.end_time`,
 * `exercise.interval.civil_start_time`. camelCase prefixes were rejected for multi-word types.
 */
object Filters {
    fun candidates(type: HealthType): List<FilterField> {
        val prefixes = listOf(type.filterPrefix, type.union).distinct()
        return prefixes.flatMap { p ->
            when {
                type == HealthType.SLEEP -> listOf(
                    FilterField("$p.interval.end_time", BoundFormat.RFC3339),
                    FilterField("$p.interval.civil_end_time", BoundFormat.CIVIL_DATETIME),
                )
                type.shape == Shape.SESSION -> listOf(
                    FilterField("$p.interval.civil_start_time", BoundFormat.CIVIL_DATETIME),
                    FilterField("$p.interval.start_time", BoundFormat.RFC3339),
                )
                type.shape == Shape.SAMPLE -> listOf(
                    FilterField("$p.sample_time.physical_time", BoundFormat.RFC3339),
                    FilterField("$p.sample_time.civil_time", BoundFormat.CIVIL_DATETIME),
                    FilterField("$p.interval.start_time", BoundFormat.RFC3339),
                )
                type.shape == Shape.INTERVAL -> listOf(
                    FilterField("$p.interval.start_time", BoundFormat.RFC3339),
                    FilterField("$p.interval.civil_start_time", BoundFormat.CIVIL_DATETIME),
                    FilterField("$p.sample_time.physical_time", BoundFormat.RFC3339),
                )
                type.shape == Shape.DAILY -> listOf(FilterField("$p.date", BoundFormat.DATE))
                else -> emptyList()
            }
        }
    }
}
