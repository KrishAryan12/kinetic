package dev.kinetic.probe

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** How a type is filtered by time in list(). Unknown types get several candidates; the probe records which works. */
enum class Kind { SAMPLE, INTERVAL, DAILY, SLEEP_END, ROLLUP }

data class TypeSpec(val id: String, val union: String, val kinds: List<Kind>, val pageSize: Int = 10000)

object Types {
    private val S = Kind.SAMPLE; private val I = Kind.INTERVAL; private val D = Kind.DAILY
    val ALL = listOf(
        TypeSpec("heart-rate", "heartRate", listOf(S)),
        TypeSpec("heart-rate-variability", "heartRateVariability", listOf(S, I)),
        TypeSpec("daily-heart-rate-variability", "dailyHeartRateVariability", listOf(D)),
        TypeSpec("daily-resting-heart-rate", "dailyRestingHeartRate", listOf(D)),
        TypeSpec("oxygen-saturation", "oxygenSaturation", listOf(S, I)),
        TypeSpec("daily-oxygen-saturation", "dailyOxygenSaturation", listOf(D)),
        TypeSpec("respiratory-rate-sleep-summary", "respiratoryRateSleepSummary", listOf(I, S, D)),
        TypeSpec("daily-respiratory-rate", "dailyRespiratoryRate", listOf(D)),
        TypeSpec("daily-sleep-temperature-derivations", "dailySleepTemperatureDerivations", listOf(D)),
        TypeSpec("sleep", "sleep", listOf(Kind.SLEEP_END), pageSize = 25),
        TypeSpec("exercise", "exercise", listOf(I), pageSize = 25),
        TypeSpec("steps", "steps", listOf(I, Kind.ROLLUP)),
        TypeSpec("distance", "distance", listOf(I)),
        TypeSpec("floors", "floors", listOf(Kind.ROLLUP)),
        TypeSpec("active-minutes", "activeMinutes", listOf(I)),
        TypeSpec("active-zone-minutes", "activeZoneMinutes", listOf(I, S)),
        TypeSpec("sedentary-period", "sedentaryPeriod", listOf(I)),
        TypeSpec("total-calories", "totalCalories", listOf(Kind.ROLLUP)),
        TypeSpec("vo2-max", "vo2Max", listOf(S, D, I)),
        TypeSpec("daily-vo2-max", "dailyVo2Max", listOf(D)),
        TypeSpec("run-vo2-max", "runVo2Max", listOf(S, I)),
        TypeSpec("swim-lengths-data", "swimLengthsData", listOf(I, S)),
        TypeSpec("irregular-rhythm-notification", "irregularRhythmNotification", listOf(I, S)),
        TypeSpec("nutrition-log", "nutritionLog", listOf(I)),
        TypeSpec("hydration-log", "hydrationLog", listOf(I)),
    )
}

class Probe(private val client: HealthClient, private val outDir: File, private val log: (String) -> Unit) {
    private val zone = ZoneId.systemDefault()

    /** A filterable time field plus how to format a bound for it. */
    class FilterField(val field: String, val fmt: (Instant) -> String) {
        fun range(from: Instant, to: Instant) = "$field >= \"${fmt(from)}\" AND $field < \"${fmt(to)}\""
        fun before(x: Instant) = "$field < \"${fmt(x)}\""
        override fun toString() = field
    }

    private val rfc: (Instant) -> String = { it.toString() }
    private val civil: (Instant) -> String = { java.time.LocalDateTime.ofInstant(it, zone).truncatedTo(ChronoUnit.SECONDS).toString() }
    private val date: (Instant) -> String = { LocalDate.ofInstant(it, zone).toString() }

    /** Candidate filter fields, most likely first. Live API (2026-11-29) rejected camelCase prefixes for multi-word types. */
    fun candidates(t: TypeSpec, kind: Kind): List<FilterField> {
        val snake = t.id.replace('-', '_')
        val prefixes = listOf(snake, t.union).distinct()
        return prefixes.flatMap { p ->
            when (kind) {
                Kind.SAMPLE -> listOf(FilterField("$p.sample_time.physical_time", rfc), FilterField("$p.sample_time.civil_time", civil))
                Kind.INTERVAL -> listOf(FilterField("$p.interval.start_time", rfc), FilterField("$p.interval.civil_start_time", civil))
                Kind.DAILY -> listOf(FilterField("$p.date", date))
                Kind.SLEEP_END -> listOf(FilterField("$p.interval.end_time", rfc), FilterField("$p.interval.civil_end_time", civil))
                Kind.ROLLUP -> emptyList()
            }
        }
    }

    /** Winning filter field per type, learned during pullAll. */
    private val learned = mutableMapOf<String, FilterField>()

    private fun errorLine(r: HttpResult): String {
        val reason = Regex("\"reason\":\\s*\"([^\"]+)\"").find(r.body)?.groupValues?.get(1)
        val msg = Regex("\"message\":\\s*\"([^\"]+)\"").find(r.body)?.groupValues?.get(1)
        return "${r.code} ${reason ?: ""} ${msg ?: r.body.take(200)}".trim()
    }

    /** Pull [days] of every type; write raw JSON per type and a report. */
    suspend fun pullAll(days: Long = 7): String {
        val now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val from = now.minus(days, ChronoUnit.DAYS)
        val report = StringBuilder("# Kinetic Phase 0 data report\nGenerated $now, window $days days, zone $zone\n\n")
        val spansByType = mutableMapOf<String, List<Span>>()
        val exercises = JSONArray()
        val hrByCtx = mutableMapOf<String, ArrayList<Span>>()
        for (t in Types.ALL) {
            log("Pulling ${t.id}…")
            // Stream pages: write each as one compact JSON line, keep only spans in memory (OOM fix).
            val rawFile = File(outDir, "raw_${t.id}.jsonl").apply { delete() }
            File(outDir, "raw_${t.id}.json").delete()
            val spans = ArrayList<Span>()
            var bytes = 0L
            val how = pullType(t, from, now) { page ->
                val s = page.toString(); bytes += s.length
                rawFile.appendText(s + "\n")
                for (i in 0 until page.length()) {
                    val p = page.getJSONObject(i)
                    val sp = spanOf(p) ?: continue
                    spans += sp
                    if (t.id == "exercise") exercises.put(p)
                    if (t.id == "heart-rate") {
                        val ctx = p.optJSONObject("heartRate")?.optJSONObject("metadata")?.optString("motionContext")?.ifBlank { null } ?: "NONE"
                        hrByCtx.getOrPut(ctx) { ArrayList() }.add(sp)
                    }
                }
            }
            spansByType[t.id] = spans
            val line = "- **${t.id}** via $how: ${Stats.compute(spans, now).describe()}  raw=${bytes / 1024} KB"
            report.appendLine(line); log(line)
        }
        report.appendLine("\n## Heart-rate sampling inside exercise sessions")
        val hr = spansByType["heart-rate"].orEmpty()
        for (i in 0 until exercises.length()) {
            val p = exercises.getJSONObject(i)
            val ex = p.optJSONObject("exercise") ?: continue
            val w = spanOf(p) ?: continue
            val s = Stats.compute(Stats.within(hr, w), now)
            report.appendLine("- ${ex.optString("exerciseType")} \"${ex.optString("displayName")}\" ${w.start}: HR n=${s.count}, median step=${s.medianStepSec ?: "–"}s, p90=${s.p90StepSec ?: "–"}s")
        }
        report.appendLine("\n## Heart-rate sampling by motionContext")
        hrByCtx.forEach { (k, v) -> report.appendLine("- $k: ${Stats.compute(v, now).describe()}") }
        report.appendLine("\n## History depth")
        for (id in listOf("heart-rate", "steps", "daily-resting-heart-rate", "sleep", "exercise")) report.appendLine("- $id: ${historyDepth(Types.ALL.first { it.id == id })}")
        val text = report.toString()
        File(outDir, "report.md").writeText(text)
        log("Report written to ${File(outDir, "report.md")}")
        return text
    }

    /** Collecting variant for small result sets (exercise listings, own writes). */
    private suspend fun pullType(t: TypeSpec, from: Instant, to: Instant, family: String? = null): Pair<JSONArray, String> {
        val all = JSONArray()
        val how = pullType(t, from, to, family) { page -> for (i in 0 until page.length()) all.put(page.get(i)) }
        return all to how
    }

    /** Streams every page of [t] in [from, to) to [onPage]; returns how the data was fetched. */
    private suspend fun pullType(t: TypeSpec, from: Instant, to: Instant, family: String? = null, onPage: (JSONArray) -> Unit): String {
        val errors = mutableListOf<String>()
        val tries = buildList {
            learned[t.id]?.let { add(Kind.INTERVAL to it) }
            for (kind in t.kinds) if (kind == Kind.ROLLUP) add(kind to null) else candidates(t, kind).forEach { add(kind to it) }
        }.distinctBy { it.second?.field ?: "rollup" }
        for ((kind, ff) in tries) {
            if (kind == Kind.ROLLUP) {
                val r = client.rollUp(t.id, from.toString(), to.toString(), 3600)
                if (r.ok) { onPage(r.json().optJSONArray("rollupDataPoints").orEmpty()); return "rollUp(1h)" }
                errors += "rollUp ${errorLine(r)}"; continue
            }
            ff!!
            var token: String? = null
            var pages = 0
            var failed: HttpResult? = null
            do {
                val r = client.list(t.id, ff.range(from, to), t.pageSize, token, family)
                if (!r.ok) { failed = r; break }
                val j = r.json()
                j.optJSONArray("dataPoints")?.let(onPage)
                token = j.optString("nextPageToken").ifBlank { null }
                pages++
            } while (token != null && pages < 500)
            if (failed == null) { learned[t.id] = ff; return "filter `$ff` ($pages pages)" }
            if (pages > 0) return "filter `$ff` PARTIAL ($pages pages, then ${errorLine(failed)})"
            errors += "`$ff` → ${errorLine(failed)}"
        }
        // Last resort: one unfiltered page, so we still learn the payload shape.
        val r = client.list(t.id, null, minOf(t.pageSize, 50), dataSourceFamily = family)
        val tried = errors.joinToString(" | ")
        log("  ${t.id}: no filter accepted. Tried: $tried")
        return if (r.ok) { onPage(r.json().optJSONArray("dataPoints").orEmpty()); "UNFILTERED 1 page (no filter accepted: $tried)" }
        else "FAILED [$tried | unfiltered → ${errorLine(r)}]"
    }

    /** Binary search (by month) for the oldest point, using an upper-bound-only filter. Results are newest-first. */
    private suspend fun historyDepth(t: TypeSpec): String {
        val ff = learned[t.id] ?: return "skipped (no working filter)"
        suspend fun anyBefore(x: Instant): Boolean? {
            val r = client.list(t.id, ff.before(x), 1)
            return if (r.ok) (r.json().optJSONArray("dataPoints")?.length() ?: 0) > 0 else null
        }
        val now = Instant.now()
        var lo = 0L; var hi = 12L * 15   // months back: lo has data-before-or-at, hi assumed empty
        if (anyBefore(now.minus(hi * 30, ChronoUnit.DAYS)) == true) return "older than 15 years"
        while (hi - lo > 1) {
            val mid = (lo + hi) / 2
            when (anyBefore(now.minus(mid * 30, ChronoUnit.DAYS))) {
                true -> lo = mid
                false -> hi = mid
                null -> return "error during search (filter `$ff`)"
            }
        }
        return "oldest data ≈ ${lo} months back (~${"%.1f".format(lo / 12.0)} years)"
    }

    /** Exercise sessions of the last [days] days, with source fields, for badminton/motorcycle/auto-detect checks. */
    suspend fun inspectExercises(days: Long = 30): String {
        val now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val t = Types.ALL.first { it.id == "exercise" }
        val (pts, how) = pullType(t, now.minus(days, ChronoUnit.DAYS), now)
        File(outDir, "exercises_${days}d.json").writeText(pts.toString(1))
        val sb = StringBuilder("# Exercise sessions, last $days days ($how)\n")
        for (i in 0 until pts.length()) {
            val p = pts.getJSONObject(i)
            val ex = p.optJSONObject("exercise") ?: continue
            val ds = p.optJSONObject("dataSource") ?: JSONObject()
            val iv = ex.optJSONObject("interval") ?: JSONObject()
            sb.appendLine(
                "- ${iv.optString("startTime")} ${ex.optString("exerciseType")} \"${ex.optString("displayName")}\" " +
                    "active=${ex.optString("activeDuration")} avgHR=${ex.optJSONObject("metricsSummary")?.optString("averageHeartRateBeatsPerMinute")} " +
                    "recording=${ds.optString("recordingMethod")} platform=${ds.optString("platform")} " +
                    "device=${ds.optJSONObject("device")?.optString("formFactor")} app=${ds.optJSONObject("application")?.optString("packageName")} " +
                    "name=${p.optString("name")}"
            )
        }
        File(outDir, "exercises.md").writeText(sb.toString())
        return sb.toString()
    }

    // ---- Round trip ----
    private fun offset(at: Instant) = "${zone.rules.getOffset(at).totalSeconds}s"
    private fun interval(start: Instant, end: Instant) = JSONObject()
        .put("startTime", start.toString()).put("startUtcOffset", offset(start))
        .put("endTime", end.toString()).put("endUtcOffset", offset(end))

    suspend fun writeTestRecords(): String {
        val end = Instant.now().truncatedTo(ChronoUnit.MINUTES).minus(30, ChronoUnit.MINUTES)
        val start = end.minus(20, ChronoUnit.MINUTES)
        val ex = JSONObject().put(
            "exercise", JSONObject()
                .put("interval", interval(start, end))
                .put("exerciseType", "WALKING")
                .put("displayName", "Kinetic probe test")
                .put("notes", "Kinetic Phase 0 probe - safe to delete")
                .put("metricsSummary", JSONObject())
        )
        val mealAt = end.minus(5, ChronoUnit.MINUTES)
        val meal = JSONObject().put(
            "nutritionLog", JSONObject()
                .put("interval", interval(mealAt, mealAt.plusSeconds(60)))
                .put("foodDisplayName", "Kinetic probe test meal")
                .put("energy", JSONObject().put("kcal", 1))
                .put("mealType", "SNACK")
        )
        val water = JSONObject().put(
            "hydrationLog", JSONObject()
                .put("interval", interval(mealAt, mealAt.plusSeconds(60)))
                .put("amountConsumed", JSONObject().put("milliliters", 1).put("userProvidedUnit", "MILLILITER"))
        )
        val sb = StringBuilder("# Write test ${Instant.now()}\n")
        for ((type, body) in listOf("exercise" to ex, "nutrition-log" to meal, "hydration-log" to water)) {
            val r = client.create(type, body)
            sb.appendLine("- create $type → ${r.code}: ${r.body.take(500)}")
        }
        File(outDir, "write_test.md").writeText(sb.toString())
        return sb.toString()
    }

    /** Names of records this OAuth client wrote (dataSourceFamily=self-sources), last 2 days. */
    suspend fun listOwnWrites(): Map<String, List<String>> {
        val now = Instant.now(); val from = now.minus(2, ChronoUnit.DAYS)
        return listOf("exercise", "nutrition-log", "hydration-log").associateWith { id ->
            val t = Types.ALL.first { it.id == id }
            val (a, how) = pullType(t, from, now, family = "self-sources")
            log("self-sources $id via $how: ${a.length()} records")
            (0 until a.length()).map { a.getJSONObject(it).optString("name") }.filter { it.isNotBlank() }
        }
    }

    suspend fun deleteOwnWrites(): String {
        val sb = StringBuilder()
        for ((type, names) in listOwnWrites()) {
            if (names.isEmpty()) { sb.appendLine("- $type: nothing to delete"); continue }
            val r = client.batchDelete(type, names)
            sb.appendLine("- $type: delete ${names.size} → ${r.code} ${r.body.take(300)}")
        }
        return sb.toString()
    }

    companion object {
        /** Extracts the time span of a DataPoint or RollupDataPoint, whatever its type. */
        fun spanOf(p: JSONObject): Span? {
            if (p.has("startTime") && p.has("endTime")) return span(p.optString("startTime"), p.optString("endTime"))
            val key = p.keys().asSequence().firstOrNull { it != "name" && it != "dataSource" } ?: return null
            val inner = p.optJSONObject(key) ?: return null
            inner.optJSONObject("sampleTime")?.optString("physicalTime")?.takeIf { it.isNotBlank() }?.let { return span(it, it) }
            inner.optJSONObject("interval")?.let { iv -> return span(iv.optString("startTime"), iv.optString("endTime").ifBlank { iv.optString("startTime") }) }
            inner.optJSONObject("date")?.let { d ->
                val day = LocalDate.of(d.optInt("year"), d.optInt("month"), d.optInt("day")).atStartOfDay().toInstant(ZoneOffset.UTC)
                return Span(day, day)
            }
            return null
        }

        private fun span(a: String, b: String): Span? = try { Span(Instant.parse(a), Instant.parse(b)) } catch (_: Exception) { null }
    }
}

private fun JSONArray?.orEmpty() = this ?: JSONArray()
