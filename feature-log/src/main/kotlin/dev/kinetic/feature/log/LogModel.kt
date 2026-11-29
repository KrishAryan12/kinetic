package dev.kinetic.feature.log

import dev.kinetic.analytics.Activity
import dev.kinetic.analytics.Origin
import dev.kinetic.local.LogEntity

/** What the app needs from outside this module (implemented in :app). */
interface LogActions {
    /** Push changed logs to Google Health now (no-op unless write-back is on). */
    fun pushWrites()
    /** Let the next write ask for write access again after the user declined it. */
    fun allowWritePrompt()
    val writeDeclined: Boolean
}

enum class WriteStatus(val text: String) {
    BAND("From your band"),
    LOCAL("On this phone only"),
    PENDING("Saving to Google Health…"),
    SAVED("Saved to Google Health"),
    REMOVING("Removing from Google Health…"),
    FAILED("Couldn't save to Google Health"),
}

object LogModel {
    fun status(log: LogEntity?, writeBack: Boolean): WriteStatus = when {
        log == null -> WriteStatus.BAND
        log.deleted -> WriteStatus.REMOVING
        log.remoteName != null && (log.writtenMs ?: -1) >= log.updatedMs -> WriteStatus.SAVED
        !writeBack -> WriteStatus.LOCAL
        log.writeError != null -> WriteStatus.FAILED
        else -> WriteStatus.PENDING
    }

    /** Status of a merged activity: its local log decides, band-only sessions have nothing to save. */
    fun status(a: Activity, logs: Map<String, LogEntity>, writeBack: Boolean): WriteStatus =
        if (a.localId == null) WriteStatus.BAND else status(logs[a.localId], writeBack)

    fun originText(a: Activity) = when (a.origin) {
        Origin.AUTO -> "Detected by your band"
        Origin.LOGGED -> "Logged by you"
        Origin.MERGED -> "Logged by you · measured by your band"
    }

    /** Start of a session that ends now and lasts [minutes], rounded down to 5 minutes. */
    fun defaultStart(nowMs: Long, minutes: Int): Long {
        val five = 5 * 60_000L
        return (nowMs - minutes * 60_000L) / five * five
    }

    /** Effort scale wording (Borg CR10-style), shown under the 1–10 picker. */
    fun rpeText(rpe: Int?) = when (rpe) {
        null -> "Tap how hard it felt"
        1, 2 -> "Very easy"
        3, 4 -> "Easy"
        5, 6 -> "Moderate"
        7, 8 -> "Hard"
        9 -> "Very hard"
        else -> "Maximal"
    }

    val durations = listOf(30, 45, 60, 90, 120)
    val waterAmounts = listOf(250, 500, 750, 1000)
    val mealTypes = listOf("BREAKFAST" to "Breakfast", "LUNCH" to "Lunch", "DINNER" to "Dinner", "SNACK" to "Snack")

    fun mealTypeFor(hour: Int) = when (hour) { in 5..10 -> "BREAKFAST"; in 11..15 -> "LUNCH"; in 18..22 -> "DINNER"; else -> "SNACK" }

    /** Parses a user-typed number; blank or invalid → null (never 0). */
    fun number(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
}
