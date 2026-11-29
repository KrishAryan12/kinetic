package dev.kinetic.analytics

import kotlin.math.max
import kotlin.math.min

/** Broad families used to decide whether a logged session and a band-detected one describe the same thing. */
enum class Category { RACKET, RIDE, CARDIO, STRENGTH, WALK, MIND, OTHER }

/**
 * Exercise types Kinetic offers when logging. Values are Google Health v4 `Exercise.ExerciseType` names
 * (developers.google.com/health/reference/rest/v4/users.dataTypes.dataPoints, read 2026-11-30).
 */
object ActivityTypes {
    data class Def(val type: String, val label: String, val category: Category)

    val common = listOf(
        Def("BADMINTON", "Badminton", Category.RACKET),
        Def("MOTORCYCLE", "Motorcycle ride", Category.RIDE),
        Def("WALKING", "Walk", Category.WALK),
        Def("RUNNING", "Run", Category.CARDIO),
        Def("STRENGTH_TRAINING", "Strength training", Category.STRENGTH),
        Def("WEIGHTLIFTING", "Weightlifting", Category.STRENGTH),
        Def("BIKING", "Cycling", Category.CARDIO),
        Def("SWIMMING", "Swimming", Category.CARDIO),
        Def("YOGA", "Yoga", Category.MIND),
        Def("HIIT", "HIIT", Category.CARDIO),
        Def("TABLE_TENNIS", "Table tennis", Category.RACKET),
        Def("TENNIS", "Tennis", Category.RACKET),
        Def("SQUASH", "Squash", Category.RACKET),
        Def("PICKELBALL", "Pickleball", Category.RACKET), // spelled this way in the API enum
        Def("SOCCER", "Football", Category.CARDIO),
        Def("CRICKET", "Cricket", Category.OTHER),
        Def("HIKING", "Hike", Category.WALK),
        Def("STRETCHING", "Stretching", Category.MIND),
        Def("MEDITATE", "Meditation", Category.MIND),
        Def("OTHER", "Other", Category.OTHER),
    )

    /** Band-side types that carry no specific sport, so a logged session may claim them. */
    val generic = setOf(
        "EXERCISE_TYPE_UNSPECIFIED", "OTHER", "SPORT", "WORKOUT", "AEROBIC_WORKOUT", "CARDIO_WORKOUT",
        "INTERVAL_WORKOUT", "RACKET_SPORTS", "EXERCISE_CLASS", "OUTDOOR_WORKOUT",
    )

    private val extra = mapOf(
        "RACKET_SPORTS" to Category.RACKET, "PADEL" to Category.RACKET, "RACQUETBALL" to Category.RACKET,
        "ELECTRIC_SCOOTER" to Category.RIDE, "SCOOTERING" to Category.RIDE, "MOTOCROSS" to Category.RIDE, "SNOWMOBILING" to Category.RIDE,
        "POWER_WALKING" to Category.WALK, "TREADMILL_WALK" to Category.WALK, "NORDIC_WALKING" to Category.WALK, "INCLINE_WALK" to Category.WALK,
        "TREADMILL" to Category.CARDIO, "TRAIL_RUN" to Category.CARDIO, "INCLINE_RUN" to Category.CARDIO, "OUTDOOR_BIKE" to Category.CARDIO,
        "STATIONARY_BIKE" to Category.CARDIO, "SPINNING" to Category.CARDIO, "ELLIPTICAL" to Category.CARDIO, "ROWING_MACHINE" to Category.CARDIO,
        "FREE_WEIGHTS" to Category.STRENGTH, "WEIGHTS" to Category.STRENGTH, "WEIGHT_MACHINES" to Category.STRENGTH, "CALISTHENICS" to Category.STRENGTH,
        "BODY_WEIGHT" to Category.STRENGTH, "FUNCTIONAL_STRENGTH_TRAINING" to Category.STRENGTH, "POWERLIFTING" to Category.STRENGTH, "CROSSFIT" to Category.STRENGTH,
        "PILATES" to Category.MIND, "TAI_CHI" to Category.MIND,
    )

    fun category(type: String?): Category = common.firstOrNull { it.type == type }?.category ?: extra[type] ?: Category.OTHER

    fun label(type: String?): String = common.firstOrNull { it.type == type }?.label
        ?: type?.lowercase()?.split('_')?.joinToString(" ")?.replaceFirstChar(Char::uppercase) ?: "Activity"
}

/** An exercise session as Google Health returned it. [selfWritten] = written by Kinetic's own OAuth client. */
data class RemoteActivity(
    val id: String, val type: String?, val title: String?, val startMs: Long, val endMs: Long,
    val manual: Boolean, val avgHr: Double? = null, val kcal: Double? = null,
)

/** A session the user logged in Kinetic. [remoteName] is set once write-back created it in Google Health. */
data class LocalActivity(
    val id: String, val type: String, val startMs: Long, val endMs: Long,
    val remoteName: String? = null, val rpe: Int? = null, val notes: String? = null,
)

enum class Verdict { CONFIRMED, REJECTED }

/** The user's local annotation of a band-detected session (never written to Google Health). */
data class SessionNote(val remoteId: String, val verdict: Verdict? = null, val typeOverride: String? = null, val rpe: Int? = null, val notes: String? = null)

enum class Origin { AUTO, LOGGED, MERGED }

data class Activity(
    /** Stable key: "r:<remote name>" for band/Google sessions, "l:<local id>" for local-only logs. */
    val key: String,
    val type: String?,
    val label: String,
    val startMs: Long,
    val endMs: Long,
    val origin: Origin,
    val remoteId: String?,
    val localId: String?,
    val avgHr: Double?,
    val kcal: Double?,
    val rpe: Int?,
    val notes: String?,
    /** An auto-detected ride the user hasn't confirmed yet. */
    val needsConfirm: Boolean,
    val rejected: Boolean,
) {
    val category get() = ActivityTypes.category(type)
    val minutes get() = ((endMs - startMs) / 60_000).toInt()
}

/**
 * Merges band-detected sessions, Kinetic's own written-back logs and local-only logs into one list (v1):
 *  1. A local log whose [LocalActivity.remoteName] matches a remote session is that session (Kinetic wrote it).
 *  2. Otherwise a local log merges with the remote session it overlaps most, if the overlap is ≥ 50% of the shorter
 *     of the two and the remote is the same [Category] or a generic type (a badminton log claims a "Sport" detection).
 *     Each remote merges at most once. Times and heart-rate figures come from the band; type, effort and notes
 *     from the user.
 *  3. Session notes override the type or reject a detection; auto-detected rides need confirming.
 *  0. First, remote sessions that overlap ≥ 50% and are the same category (or generic) are one session recorded
 *     twice (band and phone): the longer one is kept, and a note on any copy applies to it (v2).
 * Pure and deterministic.
 */
object ActivityMerge {
    const val VERSION = 2
    const val MIN_OVERLAP = 0.5

    fun overlapFraction(a0: Long, a1: Long, b0: Long, b1: Long): Double {
        val o = min(a1, b1) - max(a0, b0)
        val shorter = min(a1 - a0, b1 - b0)
        return if (o <= 0 || shorter <= 0) 0.0 else o.toDouble() / shorter
    }

    private fun compatible(local: String, remote: String?) =
        remote == null || remote in ActivityTypes.generic || remote == local || ActivityTypes.category(remote) == ActivityTypes.category(local)

    /** Collapses duplicate remote recordings; returns kept sessions and, for each kept id, the ids folded into it. */
    fun dedupe(remote: List<RemoteActivity>): Pair<List<RemoteActivity>, Map<String, List<String>>> {
        val kept = mutableListOf<RemoteActivity>(); val folded = mutableMapOf<String, MutableList<String>>()
        remote.sortedByDescending { it.endMs - it.startMs }.forEach { r ->
            val dup = kept.firstOrNull { k ->
                overlapFraction(k.startMs, k.endMs, r.startMs, r.endMs) >= MIN_OVERLAP &&
                    (k.type == r.type || k.type in ActivityTypes.generic || r.type in ActivityTypes.generic || ActivityTypes.category(k.type) == ActivityTypes.category(r.type))
            }
            if (dup == null) kept += r else folded.getOrPut(dup.id) { mutableListOf() } += r.id
        }
        return kept.sortedBy { it.startMs } to folded
    }

    fun merge(remote0: List<RemoteActivity>, local: List<LocalActivity>, notes: List<SessionNote> = emptyList()): List<Activity> {
        // Kinetic's own written-back records must never be folded away from their log.
        val ownNames = local.mapNotNull { it.remoteName }.toSet()
        val (dd, folded) = dedupe(remote0.filter { it.id !in ownNames })
        val remote = dd + remote0.filter { it.id in ownNames }
        val rawNotes = notes.associateBy { it.remoteId }
        // A note on any folded copy counts for the kept session; the kept session's own note wins.
        val noteBy = rawNotes.toMutableMap()
        folded.forEach { (keep, ids) -> if (keep !in noteBy) ids.firstNotNullOfOrNull { rawNotes[it] }?.let { noteBy[keep] = it } }
        val remoteById = remote.associateBy { it.id }
        val claimed = mutableMapOf<String, LocalActivity>() // remote id → local
        val unmatched = mutableListOf<LocalActivity>()
        local.filter { it.remoteName != null && it.remoteName in remoteById }.forEach { claimed[it.remoteName!!] = it }
        val rest = local.filter { it.remoteName == null || it.remoteName !in remoteById }
        // Greedy by best overlap so the closest pairs win.
        val pairs = rest.flatMap { l ->
            remote.filter { it.id !in claimed && compatible(l.type, it.type) }
                .map { r -> Triple(l, r, overlapFraction(l.startMs, l.endMs, r.startMs, r.endMs)) }
                .filter { it.third >= MIN_OVERLAP }
        }.sortedByDescending { it.third }
        val usedLocal = mutableSetOf<String>()
        for ((l, r, _) in pairs) if (l.id !in usedLocal && r.id !in claimed) { claimed[r.id] = l; usedLocal += l.id }
        rest.filter { it.id !in usedLocal }.forEach { unmatched += it }

        val out = remote.map { r ->
            val l = claimed[r.id]; val n = noteBy[r.id]
            val selfWritten = l != null && l.remoteName == r.id
            val type = n?.typeOverride ?: l?.type ?: r.type
            val auto = l == null && !r.manual
            Activity(
                key = "r:${r.id}", type = type,
                label = if (type == "OTHER" && !r.title.isNullOrBlank()) r.title else ActivityTypes.label(type),
                startMs = r.startMs, endMs = r.endMs,
                origin = when { l == null -> if (r.manual) Origin.LOGGED else Origin.AUTO; selfWritten -> Origin.LOGGED; else -> Origin.MERGED },
                remoteId = r.id, localId = l?.id, avgHr = r.avgHr, kcal = r.kcal,
                rpe = l?.rpe ?: n?.rpe, notes = l?.notes ?: n?.notes,
                needsConfirm = auto && ActivityTypes.category(type) == Category.RIDE && n?.verdict == null,
                rejected = n?.verdict == Verdict.REJECTED,
            )
        } + unmatched.map { l ->
            Activity("l:${l.id}", l.type, ActivityTypes.label(l.type), l.startMs, l.endMs, Origin.LOGGED, null, l.id, null, null, l.rpe, l.notes, needsConfirm = false, rejected = false)
        }
        return out.sortedBy { it.startMs }
    }
}

/**
 * Activity load v1: Edwards' summated heart-rate-zone score (Edwards 1993). Minutes in each zone of heart-rate
 * reserve (50–60, 60–70, 70–80, 80–90, ≥90 % HRR) are weighted 1–5 and summed. HRR uses your resting heart rate
 * and the highest heart rate seen in your data, so it is relative to you, not a population formula.
 * Each sample counts for the time until the next one, capped at 2 minutes (gaps = band not worn).
 */
object ActivityLoad {
    const val VERSION = 1
    private const val CAP_MS = 120_000L

    data class Result(val score: Int, val zoneMinutes: List<Double>, val avgHr: Double, val maxHr: Double, val coverage: Double)

    fun compute(hr: List<Pair<Long, Double>>, startMs: Long, endMs: Long, restHr: Double?, maxHr: Double?): Result? {
        val pts = hr.filter { it.first in startMs until endMs }.sortedBy { it.first }
        if (pts.size < 2 || restHr == null || maxHr == null || maxHr <= restHr + 20) return null
        val zones = DoubleArray(5)
        var covered = 0L; var wSum = 0.0; var w = 0.0
        pts.forEachIndexed { i, (t, v) ->
            val next = if (i + 1 < pts.size) pts[i + 1].first else min(t + 60_000L, endMs)
            val dt = min(next - t, CAP_MS).coerceAtLeast(0)
            covered += dt; wSum += v * dt; w += dt
            val pct = (v - restHr) / (maxHr - restHr)
            val z = when { pct >= 0.9 -> 4; pct >= 0.8 -> 3; pct >= 0.7 -> 2; pct >= 0.6 -> 1; pct >= 0.5 -> 0; else -> -1 }
            if (z >= 0) zones[z] += dt / 60_000.0
        }
        if (w == 0.0) return null
        val score = zones.withIndex().sumOf { (i, m) -> m * (i + 1) }
        return Result(Math.round(score).toInt(), zones.toList(), wSum / w, pts.maxOf { it.second }, covered.toDouble() / (endMs - startMs))
    }
}
