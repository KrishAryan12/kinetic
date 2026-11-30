package dev.kinetic.analytics

import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One input to the recovery composite. [direction] +1 means higher is better, −1 lower is better. */
data class RecoveryInput(val key: String, val label: String, val today: Double?, val baseline: BaselineStat?, val direction: Int, val weight: Double)

data class RecoveryPart(val key: String, val label: String, val z: Double, val signedZ: Double, val weight: Double)

sealed interface RecoveryResult {
    data class Score(val value: Int, val parts: List<RecoveryPart>, val missing: List<String>, val lowConfidence: Boolean) : RecoveryResult
    /** Not enough data: which inputs are still building a baseline (n of MIN_N). */
    data class Building(val progress: Map<String, Int>) : RecoveryResult
}

/**
 * Recovery v1 — "my own heuristic", inspired by ln-rMSSD baseline work (Plews et al. 2012) and multi-signal
 * readiness scores. Each input is a robust z-score against the personal 60-day baseline, signed so that positive
 * = better, clamped to ±3, then weighted-averaged and mapped to 0–100 through the normal CDF (50 = baseline).
 * Needs ≥ 2 inputs with ready baselines; < 3 inputs is flagged low confidence. Full spec in docs/METRICS.md.
 */
object Recovery {
    const val VERSION = 1

    fun compute(inputs: List<RecoveryInput>): RecoveryResult {
        val usable = inputs.filter { it.today != null && it.baseline?.ready == true }
        if (usable.size < 2) return RecoveryResult.Building(inputs.associate { it.key to (it.baseline?.n ?: 0).coerceAtMost(Baseline.MIN_N) })
        val parts = usable.map { i ->
            val z = i.baseline!!.z(i.today!!)
            RecoveryPart(i.key, i.label, z, (z * i.direction).coerceIn(-3.0, 3.0), i.weight)
        }
        val composite = parts.sumOf { it.signedZ * it.weight } / parts.sumOf { it.weight }
        val score = (normalCdf(composite) * 100).roundToInt().coerceIn(1, 99)
        return RecoveryResult.Score(score, parts, inputs.filter { it !in usable }.map { it.label }, parts.size < 3)
    }

    /** Abramowitz–Stegun 7.1.26 erf approximation (|error| < 1.5e-7). */
    fun normalCdf(z: Double): Double {
        val x = z / sqrt(2.0)
        val t = 1 / (1 + 0.3275911 * kotlin.math.abs(x))
        val y = 1 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * exp(-x * x)
        return 0.5 * (1 + if (x >= 0) y else -y)
    }

    fun band(score: Int) = when {
        score >= 67 -> "above your baseline"
        score >= 34 -> "around your baseline"
        else -> "below your baseline"
    }
}
