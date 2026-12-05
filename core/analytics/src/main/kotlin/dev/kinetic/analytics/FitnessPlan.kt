package dev.kinetic.analytics

import java.time.LocalDate
import kotlin.math.roundToInt

enum class DayKind(val label: String, val weight: Double, val line: String) {
    REST("Rest", 0.0, "Recovery day. A walk is fine."),
    EASY("Easy", 0.5, "Easy effort: you can talk in full sentences."),
    MODERATE("Moderate", 1.0, "Steady effort: breathing harder, still in control."),
    HARD("Hard", 1.5, "Intervals or a match: push into zones 4–5 in bursts."),
    LONG("Long", 1.5, "Longer and steady: time on your feet or the saddle."),
}

enum class PlanStatus { DONE, PARTIAL, MISSED, TODAY, AHEAD }

data class PlanDay(val date: LocalDate, val kind: DayKind, val activity: String, val zoneMin: Int, val status: PlanStatus, val actualZoneMin: Int?)

data class FitnessPlan(
    val weekStart: LocalDate,
    val targetZoneMin: Int,
    val targetWhy: String,
    val doneZoneMin: Int,
    val days: List<PlanDay>,
    val note: String?,
)

/**
 * A week of training that adapts: the weekly zone-minute target follows what you actually managed in the last two
 * weeks (up 10 % when you hit it, eased back when you were far short), and the minutes still to do are spread over the
 * days left, so a missed day moves the work forward instead of failing the week. Today's session is capped by Coach's
 * intensity from recovery. Sessions name the sports you actually do. Own heuristic, not medical advice.
 */
object FitnessPlans {
    /** Mon..Sun: two quality days apart, an easy day after the first, a long one at the weekend, two rest days. */
    private val template = listOf(DayKind.MODERATE, DayKind.HARD, DayKind.EASY, DayKind.MODERATE, DayKind.REST, DayKind.LONG, DayKind.REST)

    fun target(lastWeeks: List<Double>): Pair<Int, String> {
        val base = Goals.ZONE_MIN_WEEK
        if (lastWeeks.isEmpty()) return base.toInt() to "Starting at the 150 minutes a week health guidelines suggest"
        val avg = lastWeeks.average()
        return when {
            avg >= base * 1.05 -> ((avg * 1.1).coerceAtMost(300.0)).roundTo5() to "Up 10 % on the ${avg.toInt()} min you've averaged lately"
            avg >= base * 0.6 -> base.toInt() to "You're close to 150 min; holding the target there"
            else -> (maxOf(90.0, avg * 1.2)).roundTo5() to "Built up from your recent ${avg.toInt()} min a week, towards 150"
        }
    }

    private fun Double.roundTo5() = ((this / 5).roundToInt() * 5)

    /**
     * [zoneByDay] holds this week's zone minutes per day so far. [sports] are your activity labels by how often you've
     * done them lately (most first). [todayLevel] is Coach's level for today.
     */
    fun week(
        today: LocalDate, lastWeeks: List<Double>, zoneByDay: Map<Long, Double>,
        sports: List<Pair<String, Category>>, todayLevel: Coach.Level?,
    ): FitnessPlan {
        val ws = Goals.weekStart(today)
        val (target, why) = target(lastWeeks)
        val done = (0..6).sumOf { i -> val d = ws.plusDays(i.toLong()); if (d < today) zoneByDay[d.toEpochDay()] ?: 0.0 else 0.0 }
        val todaySoFar = zoneByDay[today.toEpochDay()] ?: 0.0

        val kinds = template.toMutableList()
        val ti = (today.toEpochDay() - ws.toEpochDay()).toInt()
        // Today is capped by recovery: a low day turns a quality session into an easy one (or rest) and moves it on.
        var note: String? = null
        val capped = when (todayLevel) {
            Coach.Level.REST -> DayKind.REST
            Coach.Level.EASY -> DayKind.EASY
            else -> null
        }
        if (capped != null && kinds[ti].weight > capped.weight) {
            val moved = kinds[ti]
            kinds[ti] = capped
            val slot = (ti + 1..6).firstOrNull { kinds[it] == DayKind.REST || kinds[it] == DayKind.EASY }
            if (slot != null) { kinds[slot] = moved; note = "Recovery is low today, so the ${moved.label.lowercase()} session moved to ${ws.plusDays(slot.toLong()).dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }}." }
            else note = "Recovery is low today, so today is lighter."
        }

        // Spread what's left over today and the days ahead, by their weights.
        val left = (target - done).coerceAtLeast(0.0)
        val ahead = (ti..6).filter { kinds[it].weight > 0 }
        val wsum = ahead.sumOf { kinds[it].weight }.takeIf { it > 0 } ?: 1.0

        fun activity(k: DayKind): String {
            val byCat = sports.groupBy({ it.second }, { it.first })
            fun first(vararg cs: Category) = cs.firstNotNullOfOrNull { byCat[it]?.firstOrNull() }
            return when (k) {
                DayKind.REST -> "Rest or an easy walk"
                DayKind.EASY -> first(Category.WALK) ?: "Walk"
                DayKind.MODERATE -> first(Category.CARDIO, Category.RIDE, Category.STRENGTH) ?: "Brisk walk or cycle"
                DayKind.HARD -> first(Category.RACKET, Category.CARDIO) ?: "Intervals"
                DayKind.LONG -> first(Category.RIDE, Category.CARDIO) ?: "Long walk or ride"
            }
        }

        val days = (0..6).map { i ->
            val date = ws.plusDays(i.toLong()); val k = kinds[i]
            val actual = zoneByDay[date.toEpochDay()]
            if (i < ti) {
                // Past days keep their template share for comparison.
                val planned = (target * k.weight / template.sumOf { it.weight }).roundToInt()
                val a = actual ?: 0.0
                val st = when { k == DayKind.REST && a < 10 -> PlanStatus.DONE; a >= planned * 0.8 -> PlanStatus.DONE; a >= planned * 0.4 -> PlanStatus.PARTIAL; else -> PlanStatus.MISSED }
                PlanDay(date, k, activity(k), planned, st, actual?.roundToInt())
            } else {
                val share = if (k.weight > 0) (left * k.weight / wsum).roundToInt() else 0
                val st = if (i == ti) PlanStatus.TODAY else PlanStatus.AHEAD
                PlanDay(date, k, activity(k), share, st, if (i == ti) todaySoFar.roundToInt() else null)
            }
        }
        if (note == null && left <= 0) note = "This week's target is already met. Keep the rest easy or enjoy a bonus session."
        return FitnessPlan(ws, target, why, (done + todaySoFar).roundToInt(), days, note)
    }
}
