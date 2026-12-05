package dev.kinetic.analytics

import java.time.DayOfWeek
import java.time.LocalDate

/** One goal for the week (or today) and how far along you are. [value] may pass [target]: over 100 % is shown. */
data class Goal(val key: String, val label: String, val value: Double, val target: Double, val unit: String, val daily: Boolean = false) {
    val pct: Int get() = if (target <= 0) 0 else (value / target * 100).toInt()
    val met: Boolean get() = value >= target
}

/**
 * The week so far against your goals. [weekPct] is the average of the weekly goals, each capped at 100 %, so beating
 * one doesn't hide missing another. [paceFraction] is how much of the week has passed (to say ahead or behind).
 */
data class WeekGoals(val goals: List<Goal>, val weekPct: Int, val paceFraction: Double, val weekStart: LocalDate) {
    val weekly get() = goals.filter { !it.daily }
    /** The weekly goal furthest behind the week's pace, the one worth acting on today. */
    val behind: Goal? get() = weekly.filter { !it.met }.minByOrNull { it.value / it.target - paceFraction }?.takeIf { it.value / it.target < paceFraction }
}

/** A day's exercise, for counting exercise days. */
data class ExerciseDay(val epochDay: Long, val minutes: Int)

object Goals {
    const val ZONE_MIN_WEEK = 150.0
    const val EXERCISE_DAYS = 5.0
    const val ACTIVE_HOURS = 9
    const val ACTIVE_HOUR_STEPS = 250.0

    /** Monday of [date]'s week. */
    fun weekStart(date: LocalDate): LocalDate = date.with(DayOfWeek.MONDAY)

    /**
     * Exercise days count a day with ≥ 15 min of exercise (motorcycle excluded upstream) or ≥ 20 zone minutes.
     * Active hours are today's hours 9:00–17:59 with at least 250 steps.
     */
    fun week(
        date: LocalDate, nowHourFraction: Double,
        zoneMin: List<DayValue>, steps: List<DayValue>, sleepMin: List<DayValue>, exercise: List<ExerciseDay>,
        stepGoal: Int, sleepGoalMin: Int, hourlyStepsToday: List<Double?>,
    ): WeekGoals {
        val ws = weekStart(date).toEpochDay(); val d = date.toEpochDay()
        fun inWeek(v: DayValue) = v.epochDay in ws..d
        val zm = zoneMin.filter(::inWeek).sumOf { it.value ?: 0.0 }
        val zmDays = zoneMin.filter { inWeek(it) && (it.value ?: 0.0) >= 20 }.map { it.epochDay }.toSet()
        val exDays = (exercise.filter { it.epochDay in ws..d && it.minutes >= 15 }.map { it.epochDay }.toSet() + zmDays).size
        val st = steps.filter(::inWeek).sumOf { it.value ?: 0.0 }
        val nights = sleepMin.count { inWeek(it) && (it.value ?: 0.0) >= sleepGoalMin }
        val active = (9..17).count { h -> (hourlyStepsToday.getOrNull(h) ?: 0.0) >= ACTIVE_HOUR_STEPS }
        val goals = listOf(
            Goal("zone", "Zone minutes", zm, ZONE_MIN_WEEK, "min"),
            Goal("exdays", "Exercise days", exDays.toDouble(), EXERCISE_DAYS, "days"),
            Goal("steps", "Steps", st, stepGoal * 7.0, "steps"),
            Goal("sleep", "Nights of ${sleepGoalMin / 60} h${if (sleepGoalMin % 60 > 0) " ${sleepGoalMin % 60}" else ""}+", nights.toDouble(), 7.0, "nights"),
            Goal("hours", "Active hours today", active.toDouble(), ACTIVE_HOURS.toDouble(), "h", daily = true),
        )
        val weekly = goals.filter { !it.daily }
        val pct = (weekly.sumOf { (it.value / it.target).coerceAtMost(1.0) } / weekly.size * 100).toInt()
        val pace = ((d - ws) + nowHourFraction.coerceIn(0.0, 1.0)) / 7.0
        return WeekGoals(goals, pct, pace, weekStart(date))
    }

    /** One line for today: what closes the gap on the goal furthest behind. */
    fun nudge(w: WeekGoals, date: LocalDate): String? {
        val g = w.behind ?: return if (w.weekly.all { it.met }) "Every weekly goal met. Anything more is a bonus." else null
        val daysLeft = 7 - (date.toEpochDay() - w.weekStart.toEpochDay()).toInt()
        val left = g.target - g.value
        return when (g.key) {
            "zone" -> "${left.toInt()} zone minutes to go this week: about ${(left / daysLeft).toInt().coerceAtLeast(1)} a day."
            "exdays" -> "${left.toInt()} more exercise day${if (left > 1) "s" else ""} this week (15 min or more)."
            "steps" -> "%,d steps to go this week: about %,d a day.".format(left.toInt(), (left / daysLeft).toInt())
            "sleep" -> "Behind on sleep nights this week. An earlier night tonight counts."
            else -> null
        }
    }
}
