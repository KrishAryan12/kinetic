package dev.kinetic.analytics

enum class Lane { SLEEP, ACTIVITY, RIDE, CALENDAR, FOOD }

data class TraceSpan(val id: String, val label: String, val lane: Lane, val startMs: Long, val endMs: Long, val auto: Boolean, val detail: String?) {
    val minutes get() = ((endMs - startMs) / 60_000).toInt()
}

data class RawSession(val id: String, val kind: String, val subtype: String?, val title: String?, val startMs: Long, val endMs: Long, val manual: Boolean)

/** Builds one local day's trace: sessions clipped to the day, laned, sorted. Pure and deterministic. */
object DayTrace {
    fun build(sessions: List<RawSession>, dayStartMs: Long, dayEndMs: Long): List<TraceSpan> =
        sessions.filter { it.endMs > dayStartMs && it.startMs < dayEndMs }.map { s ->
            val lane = when {
                s.kind == "sleep" -> Lane.SLEEP
                s.kind == "nutrition-log" -> Lane.FOOD
                s.kind == "calendar" -> Lane.CALENDAR
                s.subtype == "MOTORCYCLE" || s.subtype == "DRIVING" -> Lane.RIDE
                else -> Lane.ACTIVITY
            }
            TraceSpan(
                id = s.id, label = label(s), lane = lane,
                startMs = maxOf(s.startMs, dayStartMs), endMs = minOf(s.endMs, dayEndMs),
                auto = !s.manual && s.kind != "sleep" && s.kind != "calendar", detail = s.subtype,
            )
        }.sortedBy { it.startMs }

    fun label(s: RawSession): String = when {
        s.kind == "sleep" -> "Sleep"
        !s.title.isNullOrBlank() -> s.title
        s.subtype != null -> s.subtype.lowercase().split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
        else -> s.kind
    }
}
