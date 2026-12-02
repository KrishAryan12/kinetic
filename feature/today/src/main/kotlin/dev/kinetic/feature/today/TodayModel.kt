package dev.kinetic.feature.today

import dev.kinetic.analytics.Baseline
import dev.kinetic.analytics.BaselineStat
import dev.kinetic.analytics.DayValue
import dev.kinetic.analytics.Recovery
import dev.kinetic.analytics.RecoveryInput
import dev.kinetic.analytics.RecoveryResult
import dev.kinetic.analytics.SleepCalc
import dev.kinetic.analytics.SleepStats
import dev.kinetic.analytics.TraceSpan
import dev.kinetic.model.HealthType
import kotlin.math.abs
import kotlin.math.exp

enum class Signal { RECOVERY, SLEEP, STRAIN, FOOD, NEUTRAL }

/** A metric shown on Today and in detail. [direction]: +1 higher is better, −1 lower is better, 0 neither. */
data class MetricDef(
    val key: String,
    val type: HealthType?,
    val label: String,
    val unit: String,
    val decimals: Int,
    val signal: Signal,
    val direction: Int,
    val recoveryWeight: Double,
    val logScale: Boolean = false,
    val explain: String,
    /** Stored value × [scale] = what's shown (sleep minutes → hours, distance mm → km). */
    val scale: Double = 1.0,
    /** Summed over the day (steps, distance); else a daily reading. */
    val sum: Boolean = false,
    /** Has a meaningful Day view (hourly totals, or heart rate through the day). */
    val intraday: Boolean = false,
)

object Metrics {
    val HRV = MetricDef("hrv", HealthType.DAILY_HRV, "HRV", "ms", 0, Signal.RECOVERY, +1, 1.5, logScale = true,
        explain = "Nightly heart-rate variability from Google Health (daily-heart-rate-variability). Compared on a log scale (ln), as in HRV-guided training research, against your 60-day median.")
    val RHR = MetricDef("rhr", HealthType.DAILY_RESTING_HR, "Resting HR", "bpm", 0, Signal.RECOVERY, -1, 1.25,
        explain = "Daily resting heart rate from Google Health (daily-resting-heart-rate). Lower than your baseline counts as better for recovery.", intraday = true)
    val RESP = MetricDef("resp", HealthType.DAILY_RESP_RATE, "Resp. rate", "/min", 1, Signal.SLEEP, -1, 0.75,
        explain = "Breaths per minute during sleep (daily-respiratory-rate). A rise above your own baseline often comes with strain or illness.")
    val TEMP = MetricDef("temp", HealthType.DAILY_SLEEP_TEMP, "Skin temp Δ", "°C", 2, Signal.SLEEP, -1, 0.75,
        explain = "Nightly skin-temperature deviation (daily-sleep-temperature-derivations). Above your baseline counts against recovery.")
    val SPO2 = MetricDef("spo2", HealthType.DAILY_SPO2, "SpO₂", "%", 1, Signal.RECOVERY, 0, 0.0,
        explain = "Average blood-oxygen saturation during sleep (daily-oxygen-saturation). Shown for context; not part of the recovery score.")
    val SLEEP = MetricDef("sleep", HealthType.SLEEP, "Sleep", "h", 1, Signal.SLEEP, +1, 1.0,
        explain = "Minutes asleep in your main sleep, from Google's sleep summary (minutesAsleep), or the sum of non-awake stages when the summary is absent.", scale = 1 / 60.0)
    val STEPS = MetricDef("steps", HealthType.STEPS, "Steps", "", 0, Signal.STRAIN, 0, 0.0,
        explain = "Sum of step intervals for the local day. Days with no step records are missing, not zero.", sum = true, intraday = true)
    val DISTANCE = MetricDef("distance", HealthType.DISTANCE, "Distance", "km", 2, Signal.STRAIN, 0, 0.0,
        explain = "Distance from your band and phone, merged so the same walk isn't counted twice (IntervalMerge v1).", scale = 1e-6, sum = true, intraday = true)
    val CALORIES = MetricDef("calories", HealthType.TOTAL_CALORIES, "Calories burned", "kcal", 0, Signal.FOOD, 0, 0.0,
        explain = "Total energy burned, resting plus active, from Google Health (total-calories).", sum = true, intraday = true)
    val AZM = MetricDef("azm", HealthType.ACTIVE_ZONE_MINUTES, "Zone minutes", "min", 0, Signal.STRAIN, +1, 0.0,
        explain = "Active Zone Minutes from Google Health: minutes in fat-burn count once, cardio and peak twice. Health guidelines suggest about 150 a week.", sum = true, intraday = true)
    val FLOORS = MetricDef("floors", HealthType.FLOORS, "Floors", "", 0, Signal.STRAIN, 0, 0.0,
        explain = "Floors climbed, from your band's altimeter.", sum = true)

    val vitals = listOf(HRV, RHR, RESP, TEMP, SPO2)
    val all = vitals + SLEEP + STEPS
    val activity = listOf(DISTANCE, CALORIES, AZM, FLOORS)
    fun byKey(k: String) = (all + activity).firstOrNull { it.key == k }
}

data class Tile(
    val def: MetricDef,
    val today: Double?,
    val baseline: BaselineStat?,
    val spark: List<Double?>,
) {
    val delta: Double? get() = today?.let { t -> baseline?.takeIf { it.ready }?.let { t - if (def.logScale) exp(it.median) else it.median } }
}

data class TodayFacts(
    val recovery: RecoveryResult,
    val tiles: List<Tile>,
    val sleep: SleepStats?,
    val sleepNeedMin: Int?,
    val sleepDebtMin: Int?,
    val steps: Tile,
    val trace: List<TraceSpan>,
    val brief: List<String>,
)

/** Pure assembly of Today from series. Unit-tested; every number traces back to a series value. */
object TodayModel {
    fun valueOf(def: MetricDef, series: List<DayValue>, day: Long): Double? = series.firstOrNull { it.epochDay == day }?.value

    fun tile(def: MetricDef, series: List<DayValue>, day: Long): Tile {
        val s = if (def.logScale) Baseline.lnSeries(series) else series
        return Tile(def, valueOf(def, series, day), Baseline.of(s, day), series.takeLast(14).map { it.value })
    }

    fun build(
        day: Long,
        series: Map<String, List<DayValue>>,
        lastNight: SleepStats?,
        trace: List<TraceSpan>,
    ): TodayFacts {
        val tiles = Metrics.vitals.map { tile(it, series[it.key].orEmpty(), day) }
        val sleepSeries = series[Metrics.SLEEP.key].orEmpty()
        val sleepTile = tile(Metrics.SLEEP, sleepSeries, day)
        val inputs = (tiles + sleepTile).filter { it.def.recoveryWeight > 0 }.map { t ->
            val todayScaled = t.today?.let { if (t.def.logScale) kotlin.math.ln(it) else it }
            RecoveryInput(t.def.key, t.def.label, todayScaled, t.baseline, t.def.direction, t.def.recoveryWeight)
        }
        val recovery = Recovery.compute(inputs)
        val need = SleepCalc.needMin(sleepSeries, day)
        val debt = need?.let { SleepCalc.debtMin(sleepSeries, day, it) }
        return TodayFacts(recovery, tiles, lastNight, need, debt, tile(Metrics.STEPS, series[Metrics.STEPS.key].orEmpty(), day), trace, brief(recovery, lastNight, need))
    }

    /** Facts-only sentences. No advice, no praise; each clause is a number from the inputs. */
    fun brief(r: RecoveryResult, sleep: SleepStats?, need: Int?): List<String> {
        val out = mutableListOf<String>()
        when (r) {
            is RecoveryResult.Score -> {
                out += "Recovery ${r.value}: ${Recovery.band(r.value)}."
                r.parts.maxByOrNull { abs(it.signedZ * it.weight) }?.takeIf { abs(it.signedZ) >= 0.75 }?.let {
                    out += "${it.label} moved it most (${"%+.1f".format(it.z)}σ vs your 60-day baseline)."
                }
            }
            is RecoveryResult.Building -> out += "Recovery needs ${Baseline.MIN_N} nights of baseline; building (${r.progress.values.maxOrNull() ?: 0}/${Baseline.MIN_N})."
        }
        if (sleep != null && need != null) {
            val d = sleep.asleepMin - need
            out += "Slept ${hm(sleep.asleepMin)}, ${if (d >= 0) "${hm(d)} over" else "${hm(-d)} under"} your need of ${hm(need)}."
        } else if (sleep != null) out += "Slept ${hm(sleep.asleepMin)}."
        return out
    }
}

fun hm(min: Int): String = if (min >= 60) "%d h %02d m".format(min / 60, min % 60) else "$min m"

fun fmt(v: Double?, decimals: Int): String? = v?.let { "%.${decimals}f".format(it) }

fun fmtDelta(v: Double?, decimals: Int): String? = v?.let { (if (it >= 0) "+" else "−") + "%.${decimals}f".format(abs(it)) }
