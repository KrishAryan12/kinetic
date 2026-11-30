package dev.kinetic.analytics

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** Everything Explore shows, computed once per data change. */
data class ExploreResult(
    val matrix: DayMatrix,
    val relations: List<Relationship>,
    val findings: List<Relationship>,
    val records: List<Record>,
    val changePoints: List<ChangePoint>,
    val periods: List<PeriodChange>,
    val load: List<Double?>,
    val acwr: Load.Ratio?,
    val sri: Pair<Int, Int>?,
    val jetlagMin: Double?,
    val bedSdMin: Double?,
    val wakeSdMin: Double?,
    val drift: DriftFlag?,
    val insights: List<Insight>,
) {
    fun relationsFor(key: String) = relations.filter { (it.x.key == key || it.y.key == key) && it.confidence != Confidence.UNCLEAR }
        .groupBy { setOf(it.x.key, it.y.key) }.values.map { g -> g.maxBy { abs(it.rho) } }.sortedByDescending { abs(it.rho) }
}

enum class InsightType(val label: String) { DRIFT("Vitals drifting together"), SHIFT("Trend shift"), RELATION("Relationship"), LOAD("Training load"), TIMING("Sleep timing") }

/**
 * A statistics-backed statement: what changed, by how much, compared with what, confidence, and at most one action.
 * Text is templated from the numbers; nothing is free-written.
 */
data class Insight(val id: String, val type: InsightType, val title: String, val body: String, val comparedWith: String, val confidence: String, val action: String?)

object Explore {
    const val VERSION = 1

    fun analyze(inputs: ExploreInputs, muted: Set<InsightType> = emptySet(), dismissed: Set<String> = emptySet()): ExploreResult {
        val m = DayMatrixBuilder.build(inputs)
        val rel = Relations.all(m)
        val findings = Relations.findings(Relations.focused(m))
        val cps = listOf("rhr", "hrv", "sleep_min", "resp", "steps", "bedtime").mapNotNull { k -> m.col(k)?.let { ChangePoints.find(k, m.days, it) } }
        val periods = m.features.filter { !it.binary }.mapNotNull { f -> m.col(f.key)?.let { Periods.compare(f.key, it) } }
        val load = m.col("load") ?: List(m.n) { null }
        val acwr = Load.acwr(load)
        val sri = Regularity.sri(inputs.nights.filter { it.mainSleep }, inputs.to.minusDays(14), inputs.to, inputs.zone)
        val mids = m.col("midpoint")?.let { c -> m.days.indices.filter { c[it] != null && m.days[it] > m.days.last() - 28 }.associate { m.days[it] to c[it]!! } }.orEmpty()
        fun sdRecent(k: String) = m.col(k)?.takeLast(28)?.filterNotNull()?.takeIf { it.size >= 7 }?.let(Stats::sd)
        val drift = Drift.check(m, m.n - 1)
        val r = ExploreResult(m, rel, findings, Records.of(m), cps, periods, load, acwr, sri, Regularity.socialJetlag(mids), sdRecent("bedtime"), sdRecent("waketime"), drift, emptyList())
        return r.copy(insights = insights(r, inputs.zone)
            .filter { it.type !in muted && it.id !in dismissed }
            .filter { InsightText.bannedIn(it.title + " " + it.body + " " + (it.action ?: "")) == null } // no wellness filler, ever
            .take(3))
    }

    private fun day(d: Long) = LocalDate.ofEpochDay(d).let { "${it.dayOfMonth} ${it.month.name.lowercase().replaceFirstChar(Char::uppercase).take(3)}" }

    /** Candidate insights in priority order; the caller keeps at most 3. Silence is fine. */
    fun insights(r: ExploreResult, zone: ZoneId): List<Insight> {
        val m = r.matrix
        val out = mutableListOf<Insight>()
        r.drift?.let { d ->
            val names = d.parts.joinToString { (k, z) -> "${m.feature(k)?.label ?: k} (${"%.1f".format(z)} SD)" }
            out += Insight("drift-${d.day}", InsightType.DRIFT, "Several vitals are off your baseline today",
                "$names moved the unfavourable way together.", "your last 60 days", "Pattern flag v${Drift.VERSION}", null)
        }
        r.changePoints.filter { it.atDay >= m.days.last() - 21 }.forEach { c ->
            val f = m.feature(c.key) ?: return@forEach
            val up = c.after > c.before
            out += Insight("shift-${c.key}-${c.atDay}", InsightType.SHIFT, "${f.label} has ${if (up) "risen" else "dropped"} since ${day(c.atDay)}",
                "Average ${f.fmt(c.after)} over ${c.nAfter} days, vs ${f.fmt(c.before)} over the ${c.nBefore} days before.",
                "the period before ${day(c.atDay)}", "p = ${"%.3f".format(c.p)}", null)
        }
        r.acwr?.ratio?.takeIf { it > 1.5 || it < 0.8 }?.let { ratio ->
            out += Insight("load-${m.days.last()}", InsightType.LOAD, if (ratio > 1.5) "This week's load is well above your usual" else "This week's load is below your usual",
                "Last 7 days averaged ${"%.0f".format(r.acwr.acute)} TRIMP a day, vs ${"%.0f".format(r.acwr.chronic)} over 28 days (ratio ${"%.2f".format(ratio)}).",
                "your 28-day average", "Ratio from ${r.load.takeLast(28).count { it != null }} days", null)
        }
        r.findings.firstOrNull()?.let { f ->
            out += Insight("rel-${f.x.key}-${f.y.key}-${f.lag}", InsightType.RELATION, "${f.x.label} and ${f.y.inline}",
                f.sentence() + " Effect " + f.effectText() + ", ρ = ${"%.2f".format(f.rho)}, ${f.n} days" + (if (f.replicated == true) ", seen in both halves of your data." else "."), if (f.x.binary) "days without the tag" else "your lower-${f.x.inline} days",
                "${f.confidence.label} (q = ${"%.3f".format(f.q)})", null)
        }
        r.jetlagMin?.takeIf { it >= 60 }?.let { j ->
            out += Insight("jetlag-${m.days.last() / 7}", InsightType.TIMING, "Weekend sleep shifts by ${"%.0f".format(j)} min",
                "Your sleep midpoint on weekend nights is ${"%.0f".format(j)} minutes away from weeknights (last 4 weeks).", "your weeknights", "Social jetlag v${Regularity.VERSION}", null)
        }
        return out
    }
}
