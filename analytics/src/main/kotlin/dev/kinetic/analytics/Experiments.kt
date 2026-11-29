package dev.kinetic.analytics

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * N-of-1 experiment v1: a baseline block (live as usual) followed by an intervention block (do the thing), with
 * daily adherence. The outcome is compared between baseline days and adherent intervention days.
 * [lag] = 1 for morning outcomes of an evening behaviour (e.g. "no caffeine after 14:00" → next morning's HRV).
 */
data class Experiment(
    val id: String, val title: String, val behaviour: String,
    val outcomeKey: String, val wantHigher: Boolean,
    val startDay: Long, val baselineDays: Int, val interventionDays: Int, val lag: Int,
) {
    val interventionStart get() = startDay + baselineDays
    val endDay get() = interventionStart + interventionDays - 1
    fun phaseOn(day: Long) = when { day < startDay -> null; day < interventionStart -> ExpPhase.BASELINE; day <= endDay -> ExpPhase.INTERVENTION; else -> ExpPhase.DONE }
}

enum class ExpPhase { BASELINE, INTERVENTION, DONE }
enum class ExpVerdict(val label: String) {
    RUNNING("Still running"), TOO_FEW("Not enough data"), LOW_ADHERENCE("Too few days done"),
    BETTER("Clear improvement"), WORSE("Clear worsening"), NO_CLEAR_CHANGE("No clear change"),
}

data class ExpResult(
    val verdict: ExpVerdict, val baselineMean: Double?, val interventionMean: Double?,
    val diff: Double?, val ciLow: Double?, val ciHigh: Double?, val p: Double?,
    val nBaseline: Int, val nIntervention: Int, val adherence: Double?, val daysDone: Int, val daysAnswered: Int,
    val sentence: String,
)

object Experiments {
    const val VERSION = 1
    const val MIN_N = 5
    const val MIN_ADHERENCE = 0.7

    data class Template(val title: String, val behaviour: String, val outcomeKey: String, val wantHigher: Boolean, val lag: Int)

    val templates = listOf(
        Template("No caffeine after 14:00", "No coffee, tea or cola after 2 pm", "deep_min", true, 1),
        Template("In bed by 23:00", "In bed with lights off by 11 pm", "hrv", true, 1),
        Template("No screens in the last hour", "Phone and laptop away an hour before bed", "sleep_eff", true, 1),
        Template("Dinner before 20:00", "Finish the last meal by 8 pm", "rhr", false, 1),
        Template("No alcohol", "No alcohol at all", "hrv", true, 1),
        Template("10-minute evening walk", "A 10-minute walk after dinner", "sleep_min", true, 1),
    )

    /**
     * [outcome]: outcome value per epoch day. [done]: days you answered "did it" (true) or "didn't" (false) during
     * the intervention. Unanswered intervention days count as not done for adherence and are excluded.
     */
    fun evaluate(e: Experiment, outcome: Map<Long, Double>, done: Map<Long, Boolean>, today: Long, label: (Double) -> String = { "%.1f".format(it) }): ExpResult {
        val baseline = (e.startDay until e.interventionStart).mapNotNull { d -> outcome[d + e.lag] }
        val intDays = (e.interventionStart..minOf(e.endDay, today))
        val answered = intDays.count { done.containsKey(it) }
        val did = intDays.filter { done[it] == true }
        val adherence = if (intDays.isEmpty()) null else did.size.toDouble() / intDays.count()
        val intervention = did.mapNotNull { d -> outcome[d + e.lag] }
        val bm = baseline.takeIf { it.isNotEmpty() }?.average(); val im = intervention.takeIf { it.isNotEmpty() }?.average()
        val running = today < e.endDay + e.lag
        fun res(v: ExpVerdict, s: String, diff: Double? = null, ci: Pair<Double, Double>? = null, p: Double? = null) =
            ExpResult(v, bm, im, diff, ci?.first, ci?.second, p, baseline.size, intervention.size, adherence, did.size, answered, s)
        if (baseline.size < MIN_N || intervention.size < MIN_N) {
            return res(if (running) ExpVerdict.RUNNING else ExpVerdict.TOO_FEW,
                if (running) "Day ${maxOf(0, today - e.startDay + 1)} of ${e.baselineDays + e.interventionDays}. ${baseline.size} baseline and ${intervention.size} intervention days with data so far."
                else "Only ${baseline.size} baseline and ${intervention.size} done days had data; ${MIN_N} of each are needed.")
        }
        val diff = im!! - bm!!
        val va = Stats.sd(intervention).let { it * it } / intervention.size; val vb = Stats.sd(baseline).let { it * it } / baseline.size
        val se = sqrt(va + vb)
        val df = if (va + vb == 0.0) (baseline.size + intervention.size - 2.0) else (va + vb) * (va + vb) / (va * va / (intervention.size - 1) + vb * vb / (baseline.size - 1))
        val t = tCrit(df)
        val ci = (diff - t * se) to (diff + t * se)
        val p = Stats.welchP(intervention, baseline)
        val better = (diff > 0) == e.wantHigher
        val word = if (diff >= 0) "higher" else "lower"
        val base = "With \"${e.behaviour.lowercase()}\", the outcome averaged ${label(im)} vs ${label(bm)} at baseline (${label(abs(diff))} $word; 95% CI ${label(ci.first)} to ${label(ci.second)}; ${intervention.size} vs ${baseline.size} days)."
        if (!running && (adherence ?: 0.0) < MIN_ADHERENCE) return res(ExpVerdict.LOW_ADHERENCE, "$base You did it on ${did.size} of ${intDays.count()} days, which is below 70 %, so treat this as unclear.", diff, ci, p)
        val verdict = when {
            running -> ExpVerdict.RUNNING
            p < 0.05 && better -> ExpVerdict.BETTER
            p < 0.05 -> ExpVerdict.WORSE
            else -> ExpVerdict.NO_CLEAR_CHANGE
        }
        return res(verdict, base + if (verdict == ExpVerdict.NO_CLEAR_CHANGE) " The interval includes no change." else "", diff, ci, p)
    }

    /** Two-sided 95 % t critical value by bisection on Stats.studentP. */
    fun tCrit(df: Double): Double {
        var lo = 0.0; var hi = 50.0
        repeat(60) { val mid = (lo + hi) / 2; if (Stats.studentP(mid, df) > 0.05) lo = mid else hi = mid }
        return (lo + hi) / 2
    }

    fun dayIndex(d: LocalDate) = d.toEpochDay()
}

/** Partial Spearman correlation of x and y controlling for z (all aligned, nulls dropped). */
object Partial {
    fun spearman(x: List<Double?>, y: List<Double?>, z: List<Double?>): Pair<Double, Int>? {
        val idx = x.indices.filter { x[it] != null && y[it] != null && z[it] != null }
        if (idx.size < Relations.MIN_N) return null
        val rx = Stats.ranks(idx.map { x[it]!! }); val ry = Stats.ranks(idx.map { y[it]!! }); val rz = Stats.ranks(idx.map { z[it]!! })
        val rxy = Stats.pearson(rx, ry); val rxz = Stats.pearson(rx, rz); val ryz = Stats.pearson(ry, rz)
        val den = sqrt((1 - rxz * rxz) * (1 - ryz * ryz))
        if (den < 1e-9 || den.isNaN()) return null
        return (rxy - rxz * ryz) / den to idx.size
    }

    /**
     * For a finding with a morning outcome, the correlation after controlling for the previous day's training load
     * (the "prior load" confounder). Null when load isn't available or x is itself load-derived.
     */
    fun controlForPriorLoad(m: DayMatrix, r: Relationship): Pair<Double, Int>? {
        if (r.y.phase != Phase.MORNING || r.x.key in setOf("load", "exercise_min", "badminton_min") || r.x.derivedFrom.contains("load")) return null
        val load = m.col("load") ?: return null
        val xs = m.col(r.x.key) ?: return null; val ys = m.col(r.y.key) ?: return null
        val n = m.n - r.lag
        // Outcome on day i+lag; prior load = load on day i+lag-1.
        val x = (0 until n).map { xs[it] }; val y = (0 until n).map { ys[it + r.lag] }; val z = (0 until n).map { i -> (i + r.lag - 1).takeIf { it >= 0 }?.let { load[it] } }
        return spearman(x, y, z)
    }
}

/**
 * Guards for insight text. On-device AI may rephrase a templated insight; the rephrasing is used only if every
 * number in the template survives and no banned phrase appears. Otherwise the plain template is shown.
 */
object InsightText {
    val banned = listOf(
        "great job", "well done", "keep it up", "amazing", "awesome", "proud", "stay hydrated", "staying hydrated",
        "drink more water", "listen to your body", "self-care", "self care", "wellness journey", "you've got this",
        "remember to", "don't forget to", "consult", "healthy lifestyle", "balanced diet",
    )
    private val num = Regex("[-−+]?\\d+(?:[.,:]\\d+)?")

    fun numbers(s: String): List<String> = num.findAll(s).map { it.value.replace('−', '-').replace(',', '.').trimStart('+') }.toList()

    fun bannedIn(s: String): String? = s.lowercase().let { l -> banned.firstOrNull { it in l } }

    /** True when every number of [template] appears in [candidate], it adds no new numbers, and nothing banned. */
    fun valid(template: String, candidate: String): Boolean {
        if (candidate.isBlank() || candidate.length > template.length * 2 + 40) return false
        if (bannedIn(candidate) != null) return false
        val t = numbers(template); val c = numbers(candidate)
        return t.all { it in c } && c.all { it in t }
    }

    fun choose(template: String, candidate: String?): String = if (candidate != null && valid(template, candidate)) candidate else template
}
