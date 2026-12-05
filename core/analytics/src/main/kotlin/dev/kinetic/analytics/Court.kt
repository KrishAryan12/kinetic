package dev.kinetic.analytics

import kotlin.math.max

/** One stretch of play between breaks, found from heart rate. */
data class CourtGame(val startMs: Long, val endMs: Long, val avgHr: Double, val peakHr: Double) { val ms: Long get() = endMs - startMs }

/** A break between games and how far heart rate fell in its first minute (a fitness signal: bigger is better). */
data class CourtBreak(val startMs: Long, val endMs: Long, val dropBpm: Double?) { val ms: Long get() = endMs - startMs }

data class CourtAnalysis(
    val games: List<CourtGame>,
    val breaks: List<CourtBreak>,
    /** Share of the session spent playing rather than resting, 0–1. */
    val playShare: Double,
    /** Minutes in each heart-rate zone 1–5 (of your reserve). */
    val zoneMin: DoubleArray,
    /** Average heart rate of the last third of play minus the first third (bpm); a rise at the same play means tiring. */
    val driftBpm: Double?,
    /** Peak of the late games against the early ones (bpm): lower late peaks mean you couldn't push as hard. */
    val peakFadeBpm: Double?,
    val avgRecoveryDrop: Double?,
    val tips: List<String>,
)

/**
 * Badminton (and any court sport) from a wrist: no shots or footwork, but heart rate tells when you were playing,
 * how hard, how well you recovered between games and whether you faded. Games are stretches above ~55 % of your
 * heart-rate reserve, split by breaks of at least 90 s below it.
 */
object Court {
    fun analyze(hr: List<Pair<Long, Double>>, startMs: Long, endMs: Long, rest: Double?, maxHr: Double?): CourtAnalysis? {
        val pts = hr.filter { it.first in startMs..endMs }.sortedBy { it.first }
        if (pts.size < 20 || endMs - startMs < 10 * 60_000L) return null
        val r = rest ?: pts.minOf { it.second }
        val m = max(maxHr ?: pts.maxOf { it.second }, r + 40)
        val reserve = m - r
        val playAt = r + 0.55 * reserve

        // Smooth over ~30 s so one reading doesn't split a game.
        var lo = 0; var hi = 0; var sum = 0.0
        val sm = pts.indices.map { i ->
            val t = pts[i].first
            while (hi < pts.size && pts[hi].first <= t + 15_000) { sum += pts[hi].second; hi++ }
            while (pts[lo].first < t - 15_000) { sum -= pts[lo].second; lo++ }
            t to sum / (hi - lo)
        }

        // Runs of play.
        val runs = ArrayList<Pair<Int, Int>>()
        var s = -1
        for (i in sm.indices) {
            val on = sm[i].second >= playAt
            if (on && s < 0) s = i
            if ((!on || i == sm.lastIndex) && s >= 0) { runs += s to (if (on) i else i - 1); s = -1 }
        }
        // Merge runs separated by short dips (< 90 s): a rally pause, not a break.
        val merged = ArrayList<Pair<Int, Int>>()
        runs.forEach { run ->
            val last = merged.lastOrNull()
            if (last != null && sm[run.first].first - sm[last.second].first < 90_000) merged[merged.lastIndex] = last.first to run.second else merged += run
        }
        val games = merged.filter { sm[it.second].first - sm[it.first].first >= 3 * 60_000 }.map { (a, b) ->
            val raw = pts.filter { it.first in sm[a].first..sm[b].first }.map { it.second }
            CourtGame(sm[a].first, sm[b].first, raw.average(), raw.max())
        }
        if (games.isEmpty()) return null

        val breaks = games.zipWithNext { g1, g2 ->
            val atStop = pts.lastOrNull { it.first <= g1.endMs }?.second
            val after = pts.filter { it.first in (g1.endMs + 50_000)..(g1.endMs + 75_000) }.map { it.second }.minOrNull()
            CourtBreak(g1.endMs, g2.startMs, if (atStop != null && after != null) atStop - after else null)
        }

        val zones = DoubleArray(5)
        for (i in 1 until pts.size) {
            val dt = (pts[i].first - pts[i - 1].first).coerceAtMost(60_000) / 60_000.0
            val f = (pts[i].second - r) / reserve
            val z = when { f < 0.5 -> 0; f < 0.6 -> 1; f < 0.7 -> 2; f < 0.8 -> 3; else -> 4 }
            zones[z] += dt
        }

        val playMs = games.sumOf { it.ms }
        val playPts = pts.filter { p -> games.any { p.first in it.startMs..it.endMs } }
        val third = playPts.size / 3
        val drift = if (third >= 10) playPts.takeLast(third).map { it.second }.average() - playPts.take(third).map { it.second }.average() else null
        val half = games.size / 2
        val fade = if (games.size >= 4) games.takeLast(half).map { it.peakHr }.average() - games.take(half).map { it.peakHr }.average() else null
        val drops = breaks.mapNotNull { it.dropBpm }
        val avgDrop = drops.takeIf { it.isNotEmpty() }?.average()

        val tips = buildList {
            val share = playMs.toDouble() / (endMs - startMs)
            val hard = (zones[3] + zones[4]) / zones.sum().coerceAtLeast(1.0)
            if (avgDrop != null) {
                if (avgDrop < 12) add("Heart rate fell only ${avgDrop.toInt()} bpm in the first minute of breaks. Easy aerobic work (zone 2 cycling or jogging, 2× a week) builds the engine that recovers between games.")
                else if (avgDrop >= 25) add("Strong recovery between games: about ${avgDrop.toInt()} bpm down in a minute.")
            }
            if (drift != null && drift > 8) add("Heart rate ran ${drift.toInt()} bpm higher late in play than early: you were tiring. Sip water between games and keep the first games a touch calmer.")
            if (fade != null && fade < -6) add("Your late games peaked ${(-fade).toInt()} bpm lower than the early ones, so you couldn't push as hard. Short interval work (30 s on, 30 s off) trains repeated bursts.")
            if (hard > 0.5) add("Over half your play was in zones 4–5. That's match intensity; balance it with an easier session in the week.")
            else if (hard < 0.15 && share > 0.4) add("Mostly moderate effort. To build speed, add a few games where you chase every shuttle.")
            if (breaks.isNotEmpty() && breaks.map { it.ms }.average() > 6 * 60_000) add("Breaks averaged ${(breaks.map { it.ms }.average() / 60_000).toInt()} min. Shorter rests keep you warm and cut injury risk.")
        }
        return CourtAnalysis(games, breaks, playMs.toDouble() / (endMs - startMs), zones, drift, fade, avgDrop, tips)
    }
}
