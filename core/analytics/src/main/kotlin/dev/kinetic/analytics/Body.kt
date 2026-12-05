package dev.kinetic.analytics

import kotlin.math.roundToInt

enum class Sex(val label: String) { FEMALE("Female"), MALE("Male"), OTHER("Prefer not to say") }

/** What you've told Kinetic about yourself. Everything optional; each estimate says what it needs. */
data class Profile(
    val name: String? = null,
    val birthYear: Int? = null,
    val sex: Sex? = null,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val goalWeightKg: Double? = null,
    /** Overrides when you know better than the estimate (e.g. from a lab test). */
    val maxHrOverride: Int? = null,
    val restHrOverride: Int? = null,
) {
    fun age(year: Int): Int? = birthYear?.let { year - it }?.takeIf { it in 5..110 }
    val complete: Boolean get() = birthYear != null && sex != null && heightCm != null && weightKg != null
}

/**
 * Standard formulas, cited, shown as estimates with what they rest on. Not medical advice.
 * - BMI: kg / m². Categories per WHO.
 * - Resting energy: Mifflin–St Jeor (1990). "Other" sex uses the midpoint.
 * - Max heart rate: Tanaka, Monahan & Seals (2001): 208 − 0.7 × age.
 * - VO₂max from heart rates: Uth et al. (2004): 15.3 × HRmax / HRrest (mL/kg/min).
 * - Activity energy: ACSM metabolic equations for walking and running; cycling by speed bands (Compendium METs).
 */
object Body {
    fun bmi(p: Profile): Double? {
        val h = p.heightCm?.div(100) ?: return null; val w = p.weightKg ?: return null
        return if (h < 0.5 || w < 20) null else w / (h * h)
    }

    fun bmiBand(b: Double): String = when { b < 18.5 -> "below the healthy range"; b < 25 -> "in the healthy range"; b < 30 -> "above the healthy range"; else -> "well above the healthy range" }

    /** Healthy-weight range for your height (BMI 18.5–24.9). */
    fun healthyWeight(p: Profile): ClosedFloatingPointRange<Double>? = p.heightCm?.div(100)?.let { h -> (18.5 * h * h)..(24.9 * h * h) }

    /** Resting energy (kcal/day), Mifflin–St Jeor. */
    fun bmr(p: Profile, year: Int): Double? {
        val w = p.weightKg ?: return null; val h = p.heightCm ?: return null; val a = p.age(year) ?: return null
        val base = 10 * w + 6.25 * h - 5 * a
        return when (p.sex) { Sex.MALE -> base + 5; Sex.FEMALE -> base - 161; else -> base - 78 }
    }

    /** Max heart rate: your override, else the highest you've actually reached (if higher), else Tanaka. */
    fun maxHr(p: Profile, year: Int, observed: Double?): Double? {
        p.maxHrOverride?.let { return it.toDouble() }
        val est = p.age(year)?.let { 208 - 0.7 * it }
        return listOfNotNull(est, observed?.takeIf { it in 120.0..230.0 }).maxOrNull()
    }

    /** VO₂max estimate (mL/kg/min) from max and resting heart rate. */
    fun vo2max(maxHr: Double?, restHr: Double?): Double? =
        if (maxHr == null || restHr == null || restHr < 30 || restHr > 110) null else 15.3 * maxHr / restHr

    /**
     * "Fitness age": the age whose typical VO₂max matches yours, from population norms (roughly 47 mL/kg/min at
     * 20 falling ~0.4 a year for men, 40 and ~0.35 for women). A friendly framing of the estimate, nothing more.
     */
    fun fitnessAge(vo2: Double?, sex: Sex?): Int? {
        vo2 ?: return null
        val (top, slope) = when (sex) { Sex.FEMALE -> 40.0 to 0.35; Sex.MALE -> 47.0 to 0.4; else -> 43.5 to 0.375 }
        return (20 + (top - vo2) / slope).roundToInt().coerceIn(18, 90)
    }

    fun vo2Band(vo2: Double, age: Int?, sex: Sex?): String {
        val a = age ?: 35
        val (top, slope) = when (sex) { Sex.FEMALE -> 40.0 to 0.35; Sex.MALE -> 47.0 to 0.4; else -> 43.5 to 0.375 }
        val typical = top - slope * (a - 20).coerceAtLeast(0)
        val d = vo2 - typical
        return when { d >= 8 -> "excellent for your age"; d >= 3 -> "above average for your age"; d > -3 -> "about average for your age"; else -> "below average for your age" }
    }

    /** Heart-rate zones 1–5 as bpm ranges, by heart-rate reserve (50/60/70/80/90 %). */
    fun zones(maxHr: Double, restHr: Double): List<IntRange> {
        val r = maxHr - restHr
        val cuts = listOf(0.5, 0.6, 0.7, 0.8, 0.9, 1.0).map { (restHr + it * r).roundToInt() }
        return (0 until 5).map { cuts[it] until cuts[it + 1] }
    }

    /** Daily water (ml): 35 ml/kg, a common guideline (more in heat or on training days). */
    fun waterMl(p: Profile): Int? = p.weightKg?.let { (it * 35).roundToInt() }

    /** Protein (g/day) for an active adult: 1.2–1.6 g/kg. */
    fun proteinG(p: Profile): IntRange? = p.weightKg?.let { (it * 1.2).roundToInt()..(it * 1.6).roundToInt() }

    /** Sleep need by age (National Sleep Foundation): hours. */
    fun sleepHours(age: Int?): ClosedFloatingPointRange<Double> = when {
        age == null -> 7.0..9.0; age < 14 -> 9.0..11.0; age < 18 -> 8.0..10.0; age < 65 -> 7.0..9.0; else -> 7.0..8.0
    }

    /**
     * Energy for a stretch of activity (kcal, gross), or null without your weight. [speedMps] average moving speed,
     * [grade] average uphill grade (rise / distance, ≥ 0).
     */
    fun activityKcal(sport: Sport, weightKg: Double?, movingMs: Long, speedMps: Double?, grade: Double = 0.0): Double? {
        val w = weightKg ?: return null
        val min = movingMs / 60_000.0
        if (min <= 0 || speedMps == null) return null
        val mMin = speedMps * 60
        val g = grade.coerceIn(0.0, 0.3)
        val vo2 = when (sport) {
            Sport.RUN -> 3.5 + 0.2 * mMin + 0.9 * mMin * g
            Sport.WALK, Sport.HIKE -> 3.5 + 0.1 * mMin + 1.8 * mMin * g + if (sport == Sport.HIKE) 1.0 else 0.0
            Sport.MOTO -> return null
            Sport.RIDE -> {
                val kmh = speedMps * 3.6
                val met = when { kmh < 16 -> 4.0; kmh < 19 -> 6.8; kmh < 22 -> 8.0; kmh < 25 -> 10.0; kmh < 30 -> 12.0; else -> 15.8 }
                met * 3.5
            }
        }
        // VO₂ (mL/kg/min) → kcal: 5 kcal per litre of oxygen.
        return vo2 * w / 1000 * 5 * min
    }
}
