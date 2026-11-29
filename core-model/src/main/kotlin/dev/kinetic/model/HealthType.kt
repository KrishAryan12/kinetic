package dev.kinetic.model

/** How a Google Health data type is shaped and therefore stored. */
enum class Shape {
    /** Instant samples (sampleTime): heart rate, SpO2. */
    SAMPLE,
    /** Short intervals with a value: steps per minute, distance. */
    INTERVAL,
    /** Identifiable sessions with a remote name: sleep, exercise, logs. Edits and deletions propagate. */
    SESSION,
    /** One value per civil date. */
    DAILY,
    /** Only available through rollUp: total calories, floors. Stored as hourly buckets. */
    ROLLUP,
}

/** OAuth scope groups (https://www.googleapis.com/auth/googlehealth.<group>.readonly). */
enum class ScopeGroup(val suffix: String) {
    ACTIVITY("activity_and_fitness"),
    METRICS("health_metrics_and_measurements"),
    SLEEP("sleep"),
    IRN("irn"),
    NUTRITION("nutrition");

    val readScope get() = "https://www.googleapis.com/auth/googlehealth.$suffix.readonly"
    val writeScope get() = "https://www.googleapis.com/auth/googlehealth.$suffix.writeonly"
}

/**
 * Registry of the Google Health v4 types Kinetic reads.
 *
 * [valueField] is the primary numeric field inside the union object; null means "not yet verified against a
 * live payload", and the parser falls back to the first numeric leaf (recording which path it used).
 * [verified] marks types whose payload shape was confirmed on the real account in Phase 0.
 * [detailDays] is how long full-resolution rows are kept before compaction to per-minute aggregates.
 */
enum class HealthType(
    val id: String,
    val union: String,
    val shape: Shape,
    val scope: ScopeGroup,
    val valueField: String?,
    val unit: String,
    val backfillChunkDays: Int,
    val detailDays: Int = Int.MAX_VALUE,
    val verified: Boolean = false,
) {
    HEART_RATE("heart-rate", "heartRate", Shape.SAMPLE, ScopeGroup.METRICS, "beatsPerMinute", "bpm", 3, detailDays = 90),
    HRV("heart-rate-variability", "heartRateVariability", Shape.SAMPLE, ScopeGroup.METRICS, null, "ms", 14, detailDays = 180),
    DAILY_HRV("daily-heart-rate-variability", "dailyHeartRateVariability", Shape.DAILY, ScopeGroup.METRICS, null, "ms", 90),
    DAILY_RESTING_HR("daily-resting-heart-rate", "dailyRestingHeartRate", Shape.DAILY, ScopeGroup.METRICS, "beatsPerMinute", "bpm", 90),
    SPO2("oxygen-saturation", "oxygenSaturation", Shape.SAMPLE, ScopeGroup.METRICS, null, "%", 14, detailDays = 90),
    DAILY_SPO2("daily-oxygen-saturation", "dailyOxygenSaturation", Shape.DAILY, ScopeGroup.METRICS, null, "%", 90),
    RESP_RATE_SLEEP("respiratory-rate-sleep-summary", "respiratoryRateSleepSummary", Shape.INTERVAL, ScopeGroup.METRICS, null, "brpm", 30),
    DAILY_RESP_RATE("daily-respiratory-rate", "dailyRespiratoryRate", Shape.DAILY, ScopeGroup.METRICS, null, "brpm", 90),
    DAILY_SLEEP_TEMP("daily-sleep-temperature-derivations", "dailySleepTemperatureDerivations", Shape.DAILY, ScopeGroup.METRICS, null, "°C", 90),
    SLEEP("sleep", "sleep", Shape.SESSION, ScopeGroup.SLEEP, null, "", 30, verified = true),
    EXERCISE("exercise", "exercise", Shape.SESSION, ScopeGroup.ACTIVITY, null, "", 30, verified = true),
    STEPS("steps", "steps", Shape.INTERVAL, ScopeGroup.ACTIVITY, "count", "steps", 7, verified = true),
    DISTANCE("distance", "distance", Shape.INTERVAL, ScopeGroup.ACTIVITY, "millimeters", "mm", 7, verified = true),
    FLOORS("floors", "floors", Shape.ROLLUP, ScopeGroup.ACTIVITY, null, "floors", 14),
    ACTIVE_MINUTES("active-minutes", "activeMinutes", Shape.INTERVAL, ScopeGroup.ACTIVITY, null, "min", 14),
    ACTIVE_ZONE_MINUTES("active-zone-minutes", "activeZoneMinutes", Shape.INTERVAL, ScopeGroup.ACTIVITY, null, "min", 14),
    SEDENTARY("sedentary-period", "sedentaryPeriod", Shape.INTERVAL, ScopeGroup.ACTIVITY, null, "", 14),
    TOTAL_CALORIES("total-calories", "totalCalories", Shape.ROLLUP, ScopeGroup.ACTIVITY, "kcalSum", "kcal", 14, verified = true),
    VO2_MAX("vo2-max", "vo2Max", Shape.SAMPLE, ScopeGroup.ACTIVITY, null, "ml/kg/min", 90),
    DAILY_VO2_MAX("daily-vo2-max", "dailyVo2Max", Shape.DAILY, ScopeGroup.ACTIVITY, null, "ml/kg/min", 90),
    RUN_VO2_MAX("run-vo2-max", "runVo2Max", Shape.SAMPLE, ScopeGroup.ACTIVITY, null, "ml/kg/min", 90),
    SWIM_LENGTHS("swim-lengths-data", "swimLengthsData", Shape.INTERVAL, ScopeGroup.ACTIVITY, null, "", 30),
    IRN("irregular-rhythm-notification", "irregularRhythmNotification", Shape.SESSION, ScopeGroup.IRN, null, "", 90),
    NUTRITION_LOG("nutrition-log", "nutritionLog", Shape.SESSION, ScopeGroup.NUTRITION, null, "", 30),
    HYDRATION_LOG("hydration-log", "hydrationLog", Shape.SESSION, ScopeGroup.NUTRITION, null, "", 30);

    /** snake_case name used in list() filters (live API rejected camelCase for multi-word types). */
    val filterPrefix get() = id.replace('-', '_')

    companion object {
        fun byId(id: String) = entries.firstOrNull { it.id == id }
        fun byUnion(union: String) = entries.firstOrNull { it.union == union }
    }
}
