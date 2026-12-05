package dev.kinetic.analytics

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One ride of a trip, analysed. */
data class TripLeg(val id: String, val logId: String, val title: String?, val analysis: TrackAnalysis, val ride: RideStats)

/** A day of a trip: every leg that started that day. */
data class TripDay(
    val date: LocalDate, val index: Int, val legs: List<TripLeg>,
    val distanceM: Double, val movingMs: Long, val gainM: Double, val topSpeedMps: Double?, val highestM: Double?,
    val startMs: Long, val endMs: Long,
)

/** A whole road trip: totals, records and the days. */
data class TripAnalysis(
    val legs: List<TripLeg>,
    val days: List<TripDay>,
    val distanceM: Double,
    val movingMs: Long,
    /** First start to last finish, nights included. */
    val spanMs: Long,
    val gainM: Double,
    val lossM: Double,
    val highestM: Double?,
    val lowestM: Double?,
    val topSpeedMps: Double?,
    val topSpeedDay: Int?,
    val avgMovingMps: Double?,
    val maxLeanDeg: Double?,
    val corners: Int,
    val stops: Int,
    val longestDay: TripDay?,
    val longestNonStopM: Double,
    val maxGradePct: Double?,
    /** Straight-line distance from the first start to the farthest point reached. */
    val farthestM: Double,
    val twistDegPerKm: Double?,
    val bands: List<SpeedBand>,
)

object Trip {
    fun analyze(legs: List<TripLeg>, zone: ZoneId): TripAnalysis {
        val sorted = legs.sortedBy { it.analysis.points.first().t }
        val byDay = sorted.groupBy { Instant.ofEpochMilli(it.analysis.points.first().t).atZone(zone).toLocalDate() }.toSortedMap()
        val first = byDay.keys.firstOrNull()
        val days = byDay.map { (d, ls) ->
            TripDay(
                d, if (first == null) 1 else (d.toEpochDay() - first.toEpochDay()).toInt() + 1, ls,
                ls.sumOf { it.analysis.distanceM }, ls.sumOf { it.analysis.movingMs }, ls.sumOf { it.analysis.gainM },
                ls.mapNotNull { it.ride.topSpeedMps }.maxOrNull(), ls.mapNotNull { it.ride.highestM }.maxOrNull(),
                ls.first().analysis.points.first().t, ls.last().analysis.points.last().t,
            )
        }
        val dist = sorted.sumOf { it.analysis.distanceM }
        val moving = sorted.sumOf { it.analysis.movingMs }
        val top = sorted.maxByOrNull { it.ride.topSpeedMps ?: 0.0 }
        val origin = sorted.firstOrNull()?.analysis?.points?.first()
        val farthest = if (origin == null) 0.0 else sorted.maxOf { l -> l.analysis.points.maxOf { Geo.distance(origin, it) } }
        val twistKm = sorted.filter { it.ride.twistDegPerKm != null }
        val bandEdges = sorted.firstOrNull()?.ride?.bands?.map { it.fromKmh to it.toKmh }.orEmpty()
        val bands = bandEdges.map { (f, t) -> SpeedBand(f, t, sorted.sumOf { l -> l.ride.bands.firstOrNull { it.fromKmh == f }?.ms ?: 0L }) }
        return TripAnalysis(
            sorted, days, dist, moving,
            if (sorted.isEmpty()) 0 else sorted.last().analysis.points.last().t - sorted.first().analysis.points.first().t,
            sorted.sumOf { it.analysis.gainM }, sorted.sumOf { it.analysis.lossM },
            sorted.mapNotNull { it.ride.highestM }.maxOrNull(), sorted.mapNotNull { it.ride.lowestM }.minOrNull(),
            top?.ride?.topSpeedMps, top?.let { t -> days.firstOrNull { d -> t in d.legs }?.index },
            if (moving > 0 && dist > 0) dist / (moving / 1000.0) else null,
            sorted.mapNotNull { it.ride.maxLeanDeg }.maxOrNull(), sorted.sumOf { it.ride.corners }, sorted.sumOf { it.ride.stops.size },
            days.maxByOrNull { it.distanceM }, sorted.maxOfOrNull { it.ride.longestNonStopM } ?: 0.0,
            sorted.mapNotNull { it.ride.maxGradePct }.maxOrNull(), farthest,
            if (twistKm.isEmpty()) null else twistKm.sumOf { it.ride.twistDegPerKm!! * it.analysis.distanceM } / twistKm.sumOf { it.analysis.distanceM },
            bands,
        )
    }
}
