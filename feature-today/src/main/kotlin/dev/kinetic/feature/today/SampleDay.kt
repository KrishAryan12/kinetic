package dev.kinetic.feature.today

/**
 * SAMPLE data for the Phase 2 direction mockups only. Not computed from your data: the recovery and strain
 * formulas arrive in Phase 4. Every screen that shows this says "SAMPLE".
 */
data class Contribution(val label: String, val z: Double, val shown: String)
data class Span(val label: String, val startMin: Int, val endMin: Int, val kind: Domain, val auto: Boolean = false)
data class Event(val time: String, val title: String, val kind: String)
data class Slo(val name: String, val met: Int, val of: Int, val target: Int)
data class Metric(val label: String, val value: String?, val unit: String, val delta: String?, val domain: Domain, val spark: List<Float?>, val lowConfidence: Boolean = false)

enum class Domain { RECOVERY, SLEEP, STRAIN, FOOD, NEUTRAL }

data class SampleDay(
    val date: String,
    val recovery: Int,
    val recoveryBand: String,
    val contributions: List<Contribution>,
    val sleepMin: Int,
    val sleepNeedMin: Int,
    val strain: Double,
    val load7v28: Double,
    val metrics: List<Metric>,
    val spans: List<Span>,
    val events: List<Event>,
    val slos: List<Slo>,
    val incident: String?,
    val brief: String,
    val lastSync: String,
)

val sampleDay = SampleDay(
    date = "Mon 30 Nov",
    recovery = 58,
    recoveryBand = "below baseline",
    contributions = listOf(
        Contribution("HRV (ln)", -1.1, "38 ms"),
        Contribution("Resting HR", -0.6, "61 bpm"),
        Contribution("Sleep", -0.4, "6 h 42 m"),
        Contribution("Resp. rate", 0.1, "14.8 /min"),
        Contribution("Skin temp", 0.2, "+0.1 °C"),
    ),
    sleepMin = 402, sleepNeedMin = 450,
    strain = 11.4, load7v28 = 1.24,
    metrics = listOf(
        Metric("HRV", "38", "ms", "−9 vs 60 d", Domain.RECOVERY, listOf(46f, 44f, 47f, 45f, 41f, 40f, 38f)),
        Metric("RESTING HR", "61", "bpm", "+3", Domain.RECOVERY, listOf(58f, 57f, 58f, 59f, 60f, 60f, 61f)),
        Metric("SLEEP", "6:42", "h", "−48 m", Domain.SLEEP, listOf(7.4f, 7.1f, null, 6.9f, 7.6f, 6.5f, 6.7f)),
        Metric("STEPS", "4 210", "", "by 09:40", Domain.STRAIN, listOf(9.1f, 7.2f, 11.4f, 6.3f, 8.8f, 12.0f, 4.2f)),
        Metric("SpO₂", null, "%", null, Domain.RECOVERY, listOf(97f, 96f, null, null, 97f, null, null)),
        Metric("RESP", "14.8", "/min", "low confidence", Domain.SLEEP, listOf(14.5f, 14.6f, 14.4f, 14.9f, 14.7f, 14.6f, 14.8f), lowConfidence = true),
    ),
    spans = listOf(
        Span("Sleep", -75, 327, Domain.SLEEP),
        Span("Ride", 545, 578, Domain.NEUTRAL, auto = true),
        Span("Standup", 600, 630, Domain.NEUTRAL),
        Span("Focus", 660, 780, Domain.NEUTRAL),
        Span("Lunch", 795, 825, Domain.FOOD),
        Span("Ride", 1110, 1142, Domain.NEUTRAL, auto = true),
        Span("Badminton", 1155, 1215, Domain.STRAIN),
    ),
    events = listOf(
        Event("10:00", "Standup", "meeting"),
        Event("11:00", "Deep work block", "focus"),
        Event("19:15", "Badminton · 2v2", "sport"),
    ),
    slos = listOf(Slo("Sleep ≥ 7 h", 4, 7, 5), Slo("Bed before 00:30", 6, 7, 5), Slo("8k steps", 5, 7, 5)),
    incident = "INC-07 · HRV below baseline 3 nights running",
    brief = "Badminton at 19:15. Recovery is below your baseline: a lighter session fits better than a hard one.",
    lastSync = "3 m ago",
)

fun hm(min: Int): String = "%d h %02d m".format(min / 60, min % 60)
