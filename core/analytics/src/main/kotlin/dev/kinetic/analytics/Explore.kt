package dev.kinetic.analytics

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.exp

/** When in a day a feature happens: the night and its morning readings, or the waking day's behaviour. */
enum class Phase { MORNING, DAY }

enum class FGroup(val label: String) { RECOVERY("Recovery"), SLEEP("Sleep"), TIMING("Sleep timing"), ACTIVITY("Activity"), FOOD("Food & water"), TAG("Tags"), CALENDAR("Calendar") }

/**
 * One column of the day table. [higherIsBetter]: +1 / −1 / 0 (neutral) decides the colour of a change, never the maths.
 * [derivedFrom]: features this one is computed from (pairs with them are skipped as tautologies).
 */
data class Feature(
    val key: String, val label: String, val unit: String, val group: FGroup, val phase: Phase,
    val decimals: Int = 0, val higherIsBetter: Int = 0, val binary: Boolean = false, val derivedFrom: Set<String> = emptySet(),
) {
    fun fmt(v: Double): String = when {
        binary -> if (v >= 0.5) "yes" else "no"
        unit == "clock" -> clock(v)
        unit == "min" && abs(v) >= 90 -> Math.round(v).let { m -> "${m / 60} h ${"%02d".format(abs(m % 60))}" }
        decimals == 0 -> "%,d".format(Math.round(v))
        else -> "%.${decimals}f".format(v)
    } + if (unit.isNotEmpty() && unit != "clock" && !binary) " $unit" else ""

    /** Label inside a sentence: "Resting HR" → "resting HR", "REM sleep" stays. */
    val inline: String get() = if (label.length > 1 && label[1].isUpperCase()) label else label.replaceFirstChar { it.lowercase() }

    companion object {
        /** Minutes relative to midnight (may be negative = before midnight) → "23:40". */
        fun clock(min: Double): String { val m = Math.floorMod(Math.round(min).toInt(), 1440); return "%02d:%02d".format(m / 60, m % 60) }
    }
}

/** The table Explore runs on: one row per local day, null = missing (never 0 by default). */
class DayMatrix(val days: List<Long>, val features: List<Feature>, val values: Map<String, List<Double?>>) {
    fun col(key: String) = values[key]
    fun feature(key: String) = features.firstOrNull { it.key == key }
    val n get() = days.size
}

data class LogLite(val kind: String, val startMs: Long, val kcal: Double?, val ml: Double?)

/** Raw inputs for [DayMatrixBuilder]. Everything optional; features with too little data are dropped. */
data class ExploreInputs(
    val from: LocalDate,
    val to: LocalDate,
    val zone: ZoneId,
    /** Daily Google Health values by key (hrv, rhr, resp, temp, spo2) → epochDay → value. */
    val daily: Map<String, Map<Long, Double>>,
    val nights: List<SleepNight>,
    val steps: Map<Long, Double>,
    val activities: List<Activity>,
    val logs: List<LogLite>,
    /** Tag → days it was marked. */
    val tags: Map<String, Set<Long>>,
    /** First day any tag was used: before it, tags are unknown rather than "no". */
    val firstTagDay: Long?,
    val restHr: Double?,
    val maxHr: Double?,
    /** Extra day features from other modules (calendar categories), already aligned to epoch days. */
    val extra: List<Pair<Feature, Map<Long, Double>>> = emptyList(),
)

/**
 * Builds the day table (Explore v1). Morning features of day d describe the night that ended on d and its readings;
 * day features describe what happened while awake on d. A day feature on d is therefore compared with morning
 * features on d+1 ("after").
 */
object DayMatrixBuilder {
    const val VERSION = 1

    val base = listOf(
        Feature("recovery", "Recovery", "", FGroup.RECOVERY, Phase.MORNING, higherIsBetter = 1, derivedFrom = setOf("hrv", "rhr", "resp", "temp", "sleep_min")),
        Feature("hrv", "HRV", "ms", FGroup.RECOVERY, Phase.MORNING, higherIsBetter = 1),
        Feature("rhr", "Resting HR", "bpm", FGroup.RECOVERY, Phase.MORNING, higherIsBetter = -1),
        Feature("resp", "Breathing rate", "/min", FGroup.RECOVERY, Phase.MORNING, 1, higherIsBetter = -1),
        Feature("temp", "Skin temp Δ", "°C", FGroup.RECOVERY, Phase.MORNING, 2, higherIsBetter = -1),
        Feature("spo2", "SpO₂", "%", FGroup.RECOVERY, Phase.MORNING, 1),
        Feature("sleep_min", "Sleep", "min", FGroup.SLEEP, Phase.MORNING, higherIsBetter = 1),
        Feature("sleep_eff", "Sleep efficiency", "%", FGroup.SLEEP, Phase.MORNING, higherIsBetter = 1, derivedFrom = setOf("sleep_min", "awake_min")),
        Feature("deep_min", "Deep sleep", "min", FGroup.SLEEP, Phase.MORNING, higherIsBetter = 1),
        Feature("rem_min", "REM sleep", "min", FGroup.SLEEP, Phase.MORNING, higherIsBetter = 1),
        Feature("awake_min", "Awake in bed", "min", FGroup.SLEEP, Phase.MORNING, higherIsBetter = -1),
        Feature("awakenings", "Awakenings", "", FGroup.SLEEP, Phase.MORNING, higherIsBetter = -1),
        Feature("bedtime", "Bedtime", "clock", FGroup.TIMING, Phase.MORNING),
        Feature("waketime", "Wake time", "clock", FGroup.TIMING, Phase.MORNING),
        Feature("midpoint", "Sleep midpoint", "clock", FGroup.TIMING, Phase.MORNING, derivedFrom = setOf("bedtime", "waketime")),
        Feature("steps", "Steps", "", FGroup.ACTIVITY, Phase.DAY),
        Feature("exercise_min", "Exercise", "min", FGroup.ACTIVITY, Phase.DAY),
        Feature("load", "Training load", "TRIMP", FGroup.ACTIVITY, Phase.DAY, derivedFrom = setOf("exercise_min", "badminton_min")),
        Feature("badminton_min", "Badminton", "min", FGroup.ACTIVITY, Phase.DAY, derivedFrom = setOf("exercise_min")),
        Feature("ride_min", "Riding", "min", FGroup.ACTIVITY, Phase.DAY),
        Feature("water_ml", "Water", "ml", FGroup.FOOD, Phase.DAY),
        Feature("meals", "Meals logged", "", FGroup.FOOD, Phase.DAY),
        Feature("kcal", "Calories logged", "kcal", FGroup.FOOD, Phase.DAY),
        Feature("last_meal", "Last meal", "clock", FGroup.FOOD, Phase.DAY),
    )

    private val weights = mapOf("hrv" to 1.5, "rhr" to 1.25, "sleep_min" to 1.0, "resp" to 0.75, "temp" to 0.75)
    private val dirs = mapOf("hrv" to 1, "rhr" to -1, "sleep_min" to 1, "resp" to -1, "temp" to -1)

    fun build(i: ExploreInputs): DayMatrix {
        val days = (i.from.toEpochDay()..i.to.toEpochDay()).toList()
        val cols = LinkedHashMap<String, MutableList<Double?>>()
        fun col(k: String) = cols.getOrPut(k) { MutableList(days.size) { null } }
        val idx = days.withIndex().associate { it.value to it.index }
        fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(i.zone)

        for (k in listOf("hrv", "rhr", "resp", "temp", "spo2")) i.daily[k]?.forEach { (d, v) -> idx[d]?.let { col(k)[it] = v } }

        // Nights, keyed to wake date. The longest main sleep wins if there are several.
        i.nights.filter { it.mainSleep }.groupBy { local(it.endMs).toLocalDate().toEpochDay() }.forEach { (d, ns) ->
            val at = idx[d] ?: return@forEach
            val n = ns.maxBy { it.endMs - it.startMs }
            val s = SleepCalc.stats(n)
            col("sleep_min")[at] = s.asleepMin.toDouble()
            col("sleep_eff")[at] = s.efficiency * 100
            if (n.stages.isNotEmpty()) {
                col("deep_min")[at] = (s.byStage[Stage.DEEP] ?: 0).toDouble()
                col("rem_min")[at] = (s.byStage[Stage.REM] ?: 0).toDouble()
                col("awake_min")[at] = (s.byStage[Stage.AWAKE] ?: 0).toDouble()
                col("awakenings")[at] = s.awakenings.toDouble()
            }
            val wakeDayStart = LocalDate.ofEpochDay(d).atStartOfDay(i.zone).toInstant().toEpochMilli()
            val bed = (n.startMs - wakeDayStart) / 60_000.0
            val wake = (n.endMs - wakeDayStart) / 60_000.0
            col("bedtime")[at] = bed; col("waketime")[at] = wake; col("midpoint")[at] = (bed + wake) / 2
        }

        // Recovery v1 per day (same formula as Today; baselines exclude the day itself).
        val series = weights.keys.associateWith { k ->
            val raw = days.map { d -> DayValue(d, col(k)[idx.getValue(d)]) }
            val longer = (days.first() - 60 until days.first()).map { d -> DayValue(d, i.daily[k]?.get(d)) } + raw
            if (k == "hrv") Baseline.lnSeries(longer) else longer
        }
        days.forEachIndexed { at, d ->
            val inputs = weights.keys.map { k ->
                val v = series.getValue(k).firstOrNull { it.epochDay == d }?.value
                RecoveryInput(k, k, v, Baseline.of(series.getValue(k), d), dirs.getValue(k), weights.getValue(k))
            }
            (Recovery.compute(inputs) as? RecoveryResult.Score)?.let { col("recovery")[at] = it.value.toDouble() }
        }

        // Activity: zero on days the band was worn (steps present) or something was logged; missing otherwise.
        i.steps.forEach { (d, v) -> idx[d]?.let { col("steps")[it] = v } }
        val acts = i.activities.filterNot { it.rejected }.groupBy { local(it.startMs).toLocalDate().toEpochDay() }
        days.forEachIndexed { at, d ->
            val worn = i.steps.containsKey(d) || acts.containsKey(d)
            if (!worn) return@forEachIndexed
            val list = acts[d].orEmpty()
            val exercise = list.filter { it.category != Category.RIDE }
            col("exercise_min")[at] = exercise.sumOf { it.minutes }.toDouble()
            col("badminton_min")[at] = list.filter { it.type == "BADMINTON" }.sumOf { it.minutes }.toDouble()
            col("ride_min")[at] = list.filter { it.category == Category.RIDE }.sumOf { it.minutes }.toDouble()
            val loads = exercise.map { a -> Load.banister(a.minutes.toDouble(), a.avgHr, i.restHr, i.maxHr) }
            col("load")[at] = if (exercise.isEmpty()) 0.0 else if (loads.all { it == null }) null else loads.sumOf { it ?: 0.0 }
        }

        // Food & water: counted from the first day you logged that kind; missing before.
        val byKind = i.logs.groupBy { it.kind }
        fun firstDay(kind: String) = byKind[kind]?.minOfOrNull { local(it.startMs).toLocalDate().toEpochDay() }
        firstDay("WATER")?.let { f ->
            val sums = byKind.getValue("WATER").groupBy { local(it.startMs).toLocalDate().toEpochDay() }.mapValues { (_, v) -> v.sumOf { it.ml ?: 0.0 } }
            days.forEachIndexed { at, d -> if (d >= f) col("water_ml")[at] = sums[d] ?: 0.0 }
        }
        firstDay("MEAL")?.let { f ->
            val meals = byKind.getValue("MEAL").groupBy { local(it.startMs).toLocalDate().toEpochDay() }
            days.forEachIndexed { at, d ->
                if (d < f) return@forEachIndexed
                val m = meals[d].orEmpty()
                col("meals")[at] = m.size.toDouble()
                if (m.any { it.kcal != null }) col("kcal")[at] = m.sumOf { it.kcal ?: 0.0 }
                m.maxOfOrNull { it.startMs }?.let { last -> col("last_meal")[at] = (last - LocalDate.ofEpochDay(d).atStartOfDay(i.zone).toInstant().toEpochMilli()) / 60_000.0 }
            }
        }

        // Tags: yes/no from the first tagging day on.
        val tagFeatures = i.tags.keys.sorted().map { t -> Feature("tag:$t", t, "", FGroup.TAG, Phase.DAY, binary = true) }
        i.firstTagDay?.let { f -> i.tags.forEach { (t, set) -> days.forEachIndexed { at, d -> if (d >= f) col("tag:$t")[at] = if (d in set) 1.0 else 0.0 } } }

        i.extra.forEach { (f, m) -> m.forEach { (d, v) -> idx[d]?.let { col(f.key)[it] = v } } }

        val feats = (base + tagFeatures + i.extra.map { it.first }).filter { f -> cols[f.key]?.count { it != null } ?: 0 >= 7 }
        return DayMatrix(days, feats, feats.associate { it.key to cols.getValue(it.key).toList() })
    }
}

/** Banister TRIMP and the 7:28 load ratio. */
object Load {
    /**
     * Banister TRIMP (Banister 1991): minutes × ΔHRr × 0.64·e^(1.92·ΔHRr), ΔHRr = (avgHR − rest)/(max − rest).
     * Uses the published male coefficients because Kinetic doesn't ask for sex (docs/DECISIONS.md).
     */
    fun banister(minutes: Double, avgHr: Double?, rest: Double?, max: Double?): Double? {
        if (avgHr == null || rest == null || max == null || max <= rest + 20) return null
        val r = ((avgHr - rest) / (max - rest)).coerceIn(0.0, 1.0)
        return minutes * r * 0.64 * exp(1.92 * r)
    }

    data class Ratio(val acute: Double, val chronic: Double, val ratio: Double?)

    /** Acute (7-day mean) : chronic (28-day mean) for the last day of [daily]. Needs 21 days with a value. */
    fun acwr(daily: List<Double?>): Ratio? {
        if (daily.size < 28 || daily.takeLast(28).count { it != null } < 21) return null
        val a = daily.takeLast(7).filterNotNull().average()
        val c = daily.takeLast(28).filterNotNull().average()
        return Ratio(a, c, if (c > 0) a / c else null)
    }

    fun ratioBand(r: Double?) = when { r == null -> "Not enough data"; r < 0.8 -> "Lighter than usual"; r <= 1.3 -> "In your usual range"; r <= 1.5 -> "Building"; else -> "Sharp rise" }
}

enum class Strength(val label: String) { STRONG("Strong"), MODERATE("Moderate"), WEAK("Weak") }
enum class Confidence(val label: String) { SOLID("Solid"), SUGGESTIVE("Suggestive"), UNCLEAR("Not clear yet") }

/**
 * One tested relationship: x on day d against y on day d + [lag].
 * [lowY]/[highY]: mean y when x is in its lowest/highest third (or no/yes for tags), with [nLow]/[nHigh] days.
 */
data class Relationship(
    val x: Feature, val y: Feature, val lag: Int, val n: Int,
    val rho: Double, val p: Double, val q: Double,
    val lowY: Double, val highY: Double, val nLow: Int, val nHigh: Int,
    val adjustedForWeekday: Boolean,
    /** x is mostly explained by weekday (e.g. badminton every Mon/Wed/Fri), so weekday can't be separated out. */
    val weekdayBound: Boolean = false,
    /** v2: 80 % bootstrap interval of [diff] (high third minus low third, or yes minus no for tags). */
    val ciLow: Double? = null, val ciHigh: Double? = null,
    /** v2: same sign and |rho| >= 0.15 in both chronological halves of the data. Null when not checked. */
    val replicated: Boolean? = null,
    /** v2: both series had their slow trend (rolling median) removed before testing. */
    val detrended: Boolean = false,
) {
    val strength get() = when { abs(rho) >= 0.4 -> Strength.STRONG; abs(rho) >= 0.2 -> Strength.MODERATE; else -> Strength.WEAK }
    val confidence get() = when {
        replicated == false -> if (q < 0.05) Confidence.SUGGESTIVE else Confidence.UNCLEAR
        q < 0.05 && n >= 21 -> Confidence.SOLID
        q < 0.2 -> Confidence.SUGGESTIVE
        else -> Confidence.UNCLEAR
    }
    /** The interval doesn't straddle zero: the direction of the effect is settled. */
    val directionSettled get() = ciLow != null && ciHigh != null && (ciLow > 0 || ciHigh < 0)
    val diff get() = highY - lowY
    /** Whether the high-x side is better for y (+1), worse (−1) or neutral (0). */
    val goodness get() = if (y.higherIsBetter == 0 || abs(diff) < 1e-9) 0 else if (diff * y.higherIsBetter > 0) 1 else -1

    fun sentence(): String {
        val when_ = when (lag) { 0 -> if (x.phase == Phase.MORNING && y.phase == Phase.DAY) "that day" else "the same day"; 1 -> if (y.phase == Phase.MORNING) "the next morning" else "the next day"; else -> "$lag days later" }
        val lo = y.fmt(lowY); val hi = y.fmt(highY)
        val (hiWord, loWord) = if (x.unit == "clock") "later" to "earlier" else "higher" to "lower"
        return if (x.binary) "After days tagged ${x.inline}, ${y.inline} $when_ averaged $hi, vs $lo otherwise."
        else "When ${x.inline} is $hiWord, ${y.inline} $when_ averages $hi, vs $lo when it's $loWord."
    }

    /** "-8 ms (-12 to -4)": the effect in the outcome's own units, with its 80 % range when known. */
    fun effectText(): String {
        val unitY = if (y.unit == "clock") y.copy(unit = "min") else y
        fun signed(v: Double) = (if (v > 0) "+" else if (v < 0) "−" else "") + unitY.fmt(abs(v))
        val main = signed(diff)
        val lo = ciLow; val hi = ciHigh
        return if (lo == null || hi == null) main else "$main (${signed(lo).substringBefore(' ')} to ${signed(hi)})"
    }
}

/**
 * Relations engine. v1 ([all]) scans every pair at lags 0-7 for the Links browser; v2 ([focused]) produces the
 * findings: behaviours -> recovery and sleep, detrended, replicated across halves, with an effect range.
 * (v1 notes follow.)
 *  - Spearman ρ on complete pairs, lags 0–7 days in the natural direction (day → following mornings, morning → same day).
 *  - Optional weekday adjustment: each series minus its weekday mean before ranking (removes "weekends differ").
 *  - p from the t approximation, Benjamini–Hochberg q across every pair tested.
 *  - Minimum 14 complete pairs; tags need ≥ 3 days on each side.
 * Correlation, not causation: the UI says so on every result.
 */
object Relations {
    const val VERSION = 2
    const val MIN_N = 14

    fun pairsFor(m: DayMatrix, maxLag: Int = 7): List<Triple<Feature, Feature, Int>> {
        val out = mutableListOf<Triple<Feature, Feature, Int>>()
        for (x in m.features) for (y in m.features) {
            if (x.key == y.key || y.binary) continue
            if (y.key in x.derivedFrom || x.key in y.derivedFrom) continue
            if (x.group == FGroup.TIMING && y.group == FGroup.TIMING) continue
            // One night's own composition (stages, awakenings, efficiency, its timing) is structure, not a finding.
            val night = setOf(FGroup.SLEEP, FGroup.TIMING)
            val sameNightOnly = x.group in night && y.group in night
            val lags = when {
                x.phase == Phase.DAY && y.phase == Phase.MORNING -> 1..maxLag
                x.phase == Phase.MORNING && y.phase == Phase.DAY -> 0..maxLag
                x.key < y.key || x.binary -> 0..maxLag
                else -> 1..maxLag // same phase, reverse order: only real lags (lag 0 already tested the other way)
            }
            for (l in lags) if (!(sameNightOnly && l == 0)) out += Triple(x, y, l)
        }
        return out
    }

    fun weekdayAdjust(days: List<Long>, v: List<Double?>): List<Double?> {
        val byDow = days.indices.filter { v[it] != null }.groupBy { LocalDate.ofEpochDay(days[it]).dayOfWeek }
        val means: Map<DayOfWeek, Double> = byDow.mapValues { (_, ix) -> ix.map { v[it]!! }.average() }
        val overall = v.filterNotNull().average()
        return v.mapIndexed { i, x -> x?.let { it - (means[LocalDate.ofEpochDay(days[i]).dayOfWeek] ?: overall) + overall } }
    }

    /** Share of a series' variance explained by weekday (R² of weekday means). */
    fun weekdayR2(days: List<Long>, v: List<Double?>): Double {
        val pres = v.filterNotNull(); if (pres.size < 8) return 0.0
        val total = pres.sumOf { (it - pres.average()).let { d -> d * d } }; if (total == 0.0) return 0.0
        val adj = weekdayAdjust(days, v).filterNotNull()
        val resid = adj.sumOf { (it - adj.average()).let { d -> d * d } }
        return 1 - resid / total
    }

    fun test(m: DayMatrix, x: Feature, y: Feature, lag: Int, adjust: Boolean, r2Cache: MutableMap<String, Double>? = null): Relationship? {
        val xs0 = m.col(x.key) ?: return null; val ys0 = m.col(y.key) ?: return null
        val bound = adjust && (r2Cache?.getOrPut(x.key) { weekdayR2(m.days, xs0) } ?: weekdayR2(m.days, xs0)) > 0.6
        val useAdj = adjust && !bound
        val xs = if (useAdj && !x.binary) weekdayAdjust(m.days, xs0) else xs0
        val ys = if (useAdj) weekdayAdjust(m.days, ys0) else ys0
        val px = ArrayList<Double>(); val py = ArrayList<Double>(); val rawY = ArrayList<Double>(); val rawX = ArrayList<Double>()
        for (i in 0 until m.n - lag) {
            val a = xs[i]; val b = ys[i + lag]
            if (a != null && b != null) { px += a; py += b; rawX += xs0[i]!!; rawY += ys0[i + lag]!! }
        }
        if (px.size < MIN_N) return null
        val rho = Stats.spearman(px, py); if (rho.isNaN()) return null
        val (lo, hi) = if (x.binary) {
            val yes = rawY.filterIndexed { i, _ -> rawX[i] >= 0.5 }; val no = rawY.filterIndexed { i, _ -> rawX[i] < 0.5 }
            if (yes.size < 3 || no.size < 3) return null
            no to yes
        } else {
            val order = rawX.indices.sortedBy { rawX[it] }; val t = order.size / 3
            if (t < 3) return null
            order.take(t).map { rawY[it] } to order.takeLast(t).map { rawY[it] }
        }
        return Relationship(x, y, lag, px.size, rho, Stats.corrP(rho, px.size), 1.0, lo.average(), hi.average(), lo.size, hi.size, useAdj, bound)
    }

    // ---- v2: the focused family behind "Strongest links" ----

    /** Outcomes worth explaining: how you recover and sleep. */
    val OUTCOMES = setOf("recovery", "hrv", "rhr", "resp", "sleep_min", "sleep_eff", "deep_min", "rem_min", "awakenings")
    private val CAUSE_GROUPS = setOf(FGroup.ACTIVITY, FGroup.FOOD, FGroup.TAG, FGroup.CALENDAR)
    private val CAUSE_KEYS = setOf("bedtime", "sleep_min")

    /**
     * Things you do -> how you recover and sleep, at plausible lags only (same night, next morning, two days on).
     * Roughly 30x fewer tests than [pairsFor], so Benjamini-Hochberg keeps real effects.
     */
    fun focusedPairs(m: DayMatrix): List<Triple<Feature, Feature, Int>> {
        val out = mutableListOf<Triple<Feature, Feature, Int>>()
        for (x in m.features) {
            if (x.group !in CAUSE_GROUPS && x.key !in CAUSE_KEYS) continue
            for (y in m.features) {
                if (y.key !in OUTCOMES || x.key == y.key || y.key in x.derivedFrom || x.key in y.derivedFrom) continue
                val lags = when {
                    x.phase == Phase.DAY && y.phase == Phase.MORNING -> 1..2 // today's choices -> following mornings
                    x.key == "bedtime" -> 0..1                                // tonight's bedtime -> this night, next
                    x.key == "sleep_min" -> 1..2                              // last night's sleep -> following mornings
                    else -> 0..1
                }
                for (l in lags) out += Triple(x, y, l)
            }
        }
        return out
    }

    /** Each value minus the median of its neighbours (+-[half] days, itself excluded): removes slow drifts. */
    fun detrend(v: List<Double?>, half: Int = 10): List<Double?> = v.indices.map { i ->
        val x = v[i] ?: return@map null
        val w = ((i - half).coerceAtLeast(0)..(i + half).coerceAtMost(v.size - 1)).filter { it != i }.mapNotNull { v[it] }
        if (w.size < 5) x else x - Baseline.median(w)
    }

    /** Relations v2: focused family, detrended + weekday-adjusted, split-half replication, bootstrap ranges. */
    fun focused(m: DayMatrix): List<Relationship> {
        val r2 = HashMap<String, Double>()
        val prepared = HashMap<String, List<Double?>>()
        fun series(f: Feature): List<Double?>? {
            val raw = m.col(f.key) ?: return null
            return prepared.getOrPut(f.key) {
                if (f.binary) raw
                else {
                    val bound = r2.getOrPut(f.key) { weekdayR2(m.days, raw) } > 0.6
                    detrend(if (bound) raw else weekdayAdjust(m.days, raw))
                }
            }
        }
        val rs = focusedPairs(m).mapNotNull { (x, y, lag) ->
            val xs = series(x) ?: return@mapNotNull null
            val ys = series(y) ?: return@mapNotNull null
            val xs0 = m.col(x.key)!!; val ys0 = m.col(y.key)!!
            val px = ArrayList<Double>(); val py = ArrayList<Double>(); val rawX = ArrayList<Double>(); val rawY = ArrayList<Double>()
            for (i in 0 until m.n - lag) {
                val a = xs[i]; val b = ys[i + lag]
                if (a != null && b != null) { px += a; py += b; rawX += xs0[i]!!; rawY += ys0[i + lag]!! }
            }
            if (px.size < MIN_N) return@mapNotNull null
            val rho = Stats.spearman(px, py); if (rho.isNaN()) return@mapNotNull null
            val (lo, hi) = split(x.binary, rawX, rawY) ?: return@mapNotNull null
            val h = px.size / 2
            val ra = Stats.spearman(px.subList(0, h), py.subList(0, h))
            val rb = Stats.spearman(px.subList(h, px.size), py.subList(h, py.size))
            val replicated = !ra.isNaN() && !rb.isNaN() && ra * rho > 0 && rb * rho > 0 && abs(ra) >= 0.15 && abs(rb) >= 0.15
            val (cl, ch) = bootstrap(x.binary, rawX, rawY, seed = (x.key + "|" + y.key + "|" + lag).hashCode().toLong())
            val bound = !x.binary && (r2[x.key] ?: 0.0) > 0.6
            Relationship(x, y, lag, px.size, rho, Stats.corrP(rho, px.size), 1.0, lo.average(), hi.average(), lo.size, hi.size,
                adjustedForWeekday = !bound, weekdayBound = bound, ciLow = cl, ciHigh = ch, replicated = replicated, detrended = true)
        }
        val q = Stats.bh(rs.map { it.p })
        return rs.mapIndexed { i, r -> r.copy(q = q[i]) }
    }

    private fun split(binary: Boolean, rawX: List<Double>, rawY: List<Double>): Pair<List<Double>, List<Double>>? = if (binary) {
        val yes = rawY.filterIndexed { i, _ -> rawX[i] >= 0.5 }; val no = rawY.filterIndexed { i, _ -> rawX[i] < 0.5 }
        if (yes.size < 3 || no.size < 3) null else no to yes
    } else {
        val order = rawX.indices.sortedBy { rawX[it] }; val t = order.size / 3
        if (t < 3) null else order.take(t).map { rawY[it] } to order.takeLast(t).map { rawY[it] }
    }

    /** 80 % percentile bootstrap of the high-minus-low difference; deterministic (seeded LCG), 400 resamples. */
    fun bootstrap(binary: Boolean, rawX: List<Double>, rawY: List<Double>, seed: Long, b: Int = 400): Pair<Double?, Double?> {
        var st = seed xor 0x5DEECE66DL
        fun next(n: Int): Int { st = st * 6364136223846793005L + 1442695040888963407L; return Math.floorMod(st ushr 33, n.toLong()).toInt() }
        val n = rawX.size
        val diffs = ArrayList<Double>(b)
        repeat(b) {
            val ix = IntArray(n) { next(n) }
            val sp = split(binary, ix.map { rawX[it] }, ix.map { rawY[it] })
            if (sp != null) diffs += sp.second.average() - sp.first.average()
        }
        if (diffs.size < b / 2) return null to null
        diffs.sort()
        return diffs[(diffs.size * 0.10).toInt()] to diffs[(diffs.size * 0.90).toInt().coerceAtMost(diffs.size - 1)]
    }

    /** Every pair, BH-corrected together. */
    fun all(m: DayMatrix, maxLag: Int = 7, adjust: Boolean = true): List<Relationship> {
        val cache = HashMap<String, Double>()
        val rs = pairsFor(m, maxLag).mapNotNull { (x, y, l) -> test(m, x, y, l, adjust, cache) }
        val q = Stats.bh(rs.map { it.p })
        return rs.mapIndexed { i, r -> r.copy(q = q[i]) }
    }

    /**
     * Strongest clear findings, one per x–y pair (best lag), favouring things you do → how you sleep/recover.
     * Empty is a valid answer.
     */
    fun findings(rs: List<Relationship>, limit: Int = 8): List<Relationship> {
        val ranked = rs.filter { it.confidence != Confidence.UNCLEAR && it.strength != Strength.WEAK && it.replicated != false && (it.ciLow == null || it.directionSettled) }
            .groupBy { setOf(it.x.key, it.y.key) }.values.map { g -> g.maxBy { abs(it.rho) - it.lag * 0.01 } }
            .sortedByDescending { abs(it.rho) * (if (it.confidence == Confidence.SOLID) 1.0 else 0.75) * (if (it.x.phase == Phase.DAY && it.y.phase == Phase.MORNING) 1.25 else 1.0) }
        // Variety: at most two findings per cause and two per outcome.
        val perX = HashMap<String, Int>(); val perY = HashMap<String, Int>()
        return ranked.filter { r ->
            val ok = (perX[r.x.key] ?: 0) < 2 && (perY[r.y.key] ?: 0) < 2
            if (ok) { perX.merge(r.x.key, 1, Int::plus); perY.merge(r.y.key, 1, Int::plus) }
            ok
        }.take(limit)
    }
}
