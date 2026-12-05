package dev.kinetic.feature.today

import androidx.compose.foundation.horizontalScroll

import androidx.lifecycle.viewModelScope

import kotlinx.coroutines.flow.stateIn

import kotlinx.coroutines.flow.map

import androidx.compose.animation.core.animateFloat

import androidx.compose.foundation.border
import androidx.compose.material3.Icon
import dev.kinetic.designsystem.KIcons
import dev.kinetic.designsystem.RoundButton
import dev.kinetic.designsystem.Eyebrow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kinetic.analytics.Baseline
import dev.kinetic.analytics.Lane
import dev.kinetic.analytics.Recovery
import dev.kinetic.analytics.RecoveryResult
import dev.kinetic.analytics.TraceSpan
import dev.kinetic.designsystem.AnimatedNumber
import dev.kinetic.designsystem.ArcGauge
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Chip
import dev.kinetic.designsystem.Figure
import dev.kinetic.designsystem.HrStrip
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticColors
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.LaneSpan
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.Sparkline
import dev.kinetic.designsystem.Tone
import dev.kinetic.designsystem.TraceLane
import dev.kinetic.designsystem.pressable
import dev.kinetic.designsystem.reveal
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class TodayNav(
    val metric: (String) -> Unit,
    val sleep: () -> Unit,
    val recovery: () -> Unit,
    val timeline: () -> Unit,
    val log: () -> Unit,
    val system: () -> Unit,
    val sync: () -> Unit,
    val calendar: () -> Unit = {},
    val meal: () -> Unit = {},
    val activity: () -> Unit = {},
    val live: () -> Unit = {},
    val guide: () -> Unit = {},
    val reports: () -> Unit = {},
    val profile: () -> Unit = {},
    val record: () -> Unit = {},
    val day: () -> Unit = {},
    val week: () -> Unit = {},
)

fun KineticColors.of(s: Signal): Color = when (s) {
    Signal.RECOVERY -> recovery; Signal.SLEEP -> sleep; Signal.STRAIN -> strain; Signal.FOOD -> food; Signal.NEUTRAL -> textDim
}

fun KineticColors.of(l: Lane): Color = when (l) {
    Lane.SLEEP -> sleep; Lane.ACTIVITY -> strain; Lane.RIDE -> textDim; Lane.CALENDAR -> textFaint; Lane.FOOD -> food
}

private fun laneName(l: Lane) = when (l) { Lane.SLEEP -> "Sleep"; Lane.ACTIVITY -> "Activity"; Lane.RIDE -> "Rides"; Lane.CALENDAR -> "Calendar"; Lane.FOOD -> "Food" }

@Composable
fun TodayRoute(nav: TodayNav, vm: TodayViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    when (val u = ui) {
        TodayUi.Loading -> LoadingState("Opening your data…")
        is TodayUi.Empty -> EmptyToday(u.fake, nav)
        is TodayUi.Ready -> TodayScreen(u, nav)
    }
}

@Composable
fun LoadingState(text: String) {
    val c = Kinetic.colors
    Box(Modifier.fillMaxSize().background(c.base), contentAlignment = Alignment.Center) { Text(text, style = KineticType.label, color = c.textDim) }
}

/** Soft ambient light at the top of a screen, tinted by the screen's signal. The one glow per screen. */
@Composable
fun Ambient(color: Color, content: @Composable () -> Unit) {
    val c = Kinetic.colors
    Box(Modifier.fillMaxSize().background(c.base)) {
        // Two soft light sources: the screen's signal colour from the upper right, a breath of champagne from the left.
        Box(Modifier.fillMaxWidth().height(520.dp).drawBehind {
            drawRect(Brush.radialGradient(listOf(color.copy(alpha = 0.13f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(size.width * 0.85f, -size.height * 0.08f), radius = size.width * 1.0f))
            drawRect(Brush.radialGradient(listOf(c.accent.copy(alpha = 0.035f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(0f, size.height * 0.15f), radius = size.width * 0.8f))
        })
        content()
    }
}

@Composable
private fun EmptyToday(fake: Boolean, nav: TodayNav) {
    val c = Kinetic.colors
    Ambient(c.recovery) {
        Column(Modifier.fillMaxSize().padding(Space.gutter), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            ArcGauge(null, c.recovery, Modifier.size(160.dp).reveal(0))
            Spacer(Modifier.height(Space.xl))
            Text("Nothing to show yet", style = KineticType.title, color = c.text, modifier = Modifier.reveal(1))
            Spacer(Modifier.height(Space.s))
            Text(if (fake) "Fake data is on. The first sync is still generating your sample days."
                 else "Connect Google Health on the System tab, or turn on fake data to look around.",
                style = KineticType.body, color = c.textDim, textAlign = TextAlign.Center, modifier = Modifier.reveal(2))
            Spacer(Modifier.height(Space.xxl))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.m), modifier = Modifier.reveal(3)) {
                PrimaryButton("Open System", nav.system, Modifier.weight(1f))
                SecondaryButton("Sync now", nav.sync, Modifier.weight(1f))
            }
        }
    }
}

private fun greeting(): String = when (LocalTime.now().hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Good night" }

/**
 * The sync status dot. While syncing it pulses in the draw phase only: reading the animation in composition used to
 * recompose the whole Today screen every frame (an ANR on 2026-12-05).
 */
@Composable
private fun SyncDot(syncing: Boolean, idle: androidx.compose.ui.graphics.Color) {
    val c = Kinetic.colors
    if (!syncing) { Box(Modifier.size(6.dp).clip(Radius.pill).background(idle)); return }
    val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "sync").animateFloat(0.35f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(700), androidx.compose.animation.core.RepeatMode.Reverse), label = "a")
    androidx.compose.foundation.Canvas(Modifier.size(6.dp)) { drawCircle(c.accent.copy(alpha = pulse.value)) }
}

@Composable
fun TodayScreen(u: TodayUi.Ready, nav: TodayNav) {
    val c = Kinetic.colors
    val f = u.facts
    Ambient(c.recovery) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
            Spacer(Modifier.height(Space.xl))
            // Header: date as an eyebrow, a light greeting, help on the right.
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.reveal(0)) {
                Column(Modifier.weight(1f)) {
                    Eyebrow(u.date.format(DateTimeFormatter.ofPattern("EEEE · d MMMM")))
                    Spacer(Modifier.height(6.dp))
                    Text(greeting(), style = KineticType.title, color = c.text, modifier = Modifier.semantics { heading() })
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        val fresh = u.lastSyncMs != null && u.nowMs - u.lastSyncMs < 3 * 3_600_000L
                        val syncing by androidx.hilt.navigation.compose.hiltViewModel<SyncViewModel>().busy.collectAsStateWithLifecycle()
                        SyncDot(syncing != null, if (fresh) c.ok else c.warn)
                        Text("  " + (if (syncing != null && syncing != "foreground") "Syncing…" else syncAge(u.lastSyncMs, u.nowMs).replaceFirstChar(Char::uppercase)), style = KineticType.micro, color = c.textDim)
                        if (u.fake) Text("  ·  Sample data", style = KineticType.micro, color = c.warn)
                    }
                }
                RoundButton("?", "How to use Kinetic", nav.guide)
                Spacer(Modifier.width(Space.s))
                ProfileButton(nav.profile)
            }
            Spacer(Modifier.height(Space.xl))

            // Hero ring
            Column(Modifier.fillMaxWidth().reveal(1), horizontalAlignment = Alignment.CenterHorizontally) {
                RecoveryGauge(f.recovery, Modifier.pressable(nav.recovery, "Explain recovery"), size = 216.dp)
                Spacer(Modifier.height(Space.xs))
                Eyebrow(when (val r = f.recovery) {
                    is RecoveryResult.Score -> Recovery.band(r.value)
                    is RecoveryResult.Building -> "Learning your baseline"
                }, color = c.recovery)
                if ((f.recovery as? RecoveryResult.Score)?.lowConfidence == true) Text("Fewer inputs than usual today", style = KineticType.micro, color = c.warn, modifier = Modifier.padding(top = 4.dp))
                Text("Tap the ring to see why", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(Space.l))

            // At a glance: the numbers that move through the day, above the fold.
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.reveal(2).padding(bottom = Space.s)) {
                val steps = f.steps.today
                Stat("Steps", steps?.let { "%,d".format(it.toLong()) }, "", c.accent, Modifier.weight(1f),
                    progress = steps?.let { (it / u.stepGoal).toFloat() }) { nav.metric("steps") }
                val last = u.hr.lastOrNull()?.takeIf { u.nowMs - it.first < 2 * 3_600_000L }
                Stat("Heart", last?.second?.let { "${it.toInt()}" }, "bpm", c.heart, Modifier.weight(1f)) { nav.live() }
                Stat("Burned", u.energy?.burnedKcal?.let { "%,d".format(it.toLong()) }, "kcal", c.strain, Modifier.weight(1f)) { nav.meal() }
            }

            // Key stats
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.reveal(2)) {
                val hrv = f.tiles.first { it.def.key == "hrv" }
                val rhr = f.tiles.first { it.def.key == "rhr" }
                Stat("Sleep", f.sleep?.asleepMin?.let { "${it / 60}:${"%02d".format(it % 60)}" }, "h", c.sleep, Modifier.weight(1f)) { nav.sleep() }
                Stat("HRV", hrv.today?.let { fmt(it, 0) }, "ms", c.recovery, Modifier.weight(1f)) { nav.metric("hrv") }
                Stat("Resting", rhr.today?.let { fmt(it, 0) }, "bpm", c.heart, Modifier.weight(1f)) { nav.metric("rhr") }
            }

            // Trends: every metric opens Day / Week / Month / 6 months / Year.
            Row(Modifier.fillMaxWidth().padding(top = Space.s).horizontalScroll(rememberScrollState()).reveal(2), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                listOf("distance" to "Distance", "azm" to "Zone minutes", "calories" to "Calories", "floors" to "Floors", "resp" to "Breathing", "spo2" to "SpO₂", "temp" to "Skin temp").forEach { (k, label) ->
                    Text("$label  ›", style = KineticType.label, color = c.textDim,
                        modifier = Modifier.clip(Radius.pill).background(c.surface).border(1.dp, c.line, Radius.pill).pressable({ nav.metric(k) }, "Open $label trends").padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }

            // Coach: what to do with today, and when to sleep tonight.
            CoachCard(u, nav.recovery, Modifier.padding(top = Space.s).reveal(3))
            u.goals?.let { WeekGoalsCard(it, u.date, nav.week, Modifier.padding(top = Space.s).reveal(3)) }
            DayMotionCard(nav.day, Modifier.padding(top = Space.s).reveal(3))
            u.week?.let { WeekCard(it, nav.reports, Modifier.padding(top = Space.s).reveal(3)) }

            // Heart now and energy: the numbers that move through the day.
            HeartNowCard(u, nav.live, Modifier.padding(top = Space.s).reveal(3))
            EnergyCard(u.energy, nav.meal, Modifier.padding(top = Space.s).reveal(3))

            // Quick actions: the four things you do most, one tap each. One quiet ink, not four colours.
            Row(Modifier.fillMaxWidth().padding(top = Space.xl).reveal(3), horizontalArrangement = Arrangement.SpaceBetween) {
                QuickAction("Snap meal", KIcons.Meal, c.accent, nav.meal)
                QuickAction("Activity", KIcons.Activity, c.text, nav.activity)
                QuickAction("Live HR", KIcons.Heart, c.text, nav.live)
                QuickAction("Record", KIcons.Route, c.text, nav.record)
            }

            // Brief
            SectionLabel("Brief", Modifier.reveal(4))
            Card(Modifier.fillMaxWidth().reveal(4), tint = c.accent) {
                Row {
                    Icon(KIcons.Sparkle, null, tint = c.accent, modifier = Modifier.size(18.dp).padding(top = 3.dp))
                    Column(Modifier.padding(start = Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                        f.brief.forEach { Text(it, style = KineticType.body, color = c.text) }
                        f.sleepDebtMin?.takeIf { it > 0 }?.let { Text("Sleep debt this week: ${hm(it)}", style = KineticType.label, color = c.textDim) }
                    }
                }
            }

            // Plan (calendar) and any experiment waiting for today's answer
            PlanSection(u, nav)
            ExperimentPrompt()

            // Your day
            SectionLabel("Your day", Modifier.reveal(5), trailing = "Tap for timeline")
            Card(Modifier.fillMaxWidth().reveal(5), onClick = nav.timeline, label = "Open timeline") {
                Column { DayTraceView(f.trace, u.hr, u.dayStartMs, u.nowMs) }
            }

            // Vitals
            SectionLabel("Vitals", Modifier.reveal(6), trailing = "vs your last 60 days")
            val tiles = f.tiles + f.steps
            tiles.chunked(2).forEachIndexed { i, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(bottom = Space.s).reveal(7 + i)) {
                    row.forEach { VitalTile(it, Modifier.weight(1f)) { nav.metric(it.def.key) } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            Text("How recovery is calculated ›", style = KineticType.label, color = c.textDim,
                modifier = Modifier.padding(vertical = Space.l).pressable(nav.recovery, "How recovery is calculated"))
            Spacer(Modifier.height(96.dp)) // room for the floating nav bar
        }
    }
}

private fun hmShort(min: Int) = "${min / 60}h ${"%02d".format(min % 60)}m"

@Composable
private fun Stat(label: String, value: String?, unit: String, color: Color, modifier: Modifier, progress: Float? = null, onClick: () -> Unit) {
    val c = Kinetic.colors
    Card(modifier, onClick = onClick, label = "Open $label", padding = Space.m, shape = Radius.tile, tint = color) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(5.dp).clip(Radius.pill).background(color))
                Eyebrow(label, Modifier.padding(start = 6.dp))
            }
            Spacer(Modifier.height(Space.s))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value ?: "—", style = if ((value?.length ?: 0) > 4) KineticType.headline.copy(fontFeatureSettings = "tnum") else KineticType.figureLarge,
                    color = if (value == null) c.textFaint else c.text, maxLines = 1)
                if (value != null && unit.isNotEmpty()) Text(" $unit", style = KineticType.micro, color = c.textDim, modifier = Modifier.padding(bottom = 4.dp))
            }
            if (progress != null) {
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(3.dp).clip(Radius.pill).background(c.line)) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).height(3.dp).clip(Radius.pill).background(color))
                }
            }
        }
    }
}

@Composable
private fun QuickAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, onClick: () -> Unit) {
    val c = Kinetic.colors
    Column(Modifier.pressable(onClick, label, scale = 0.92f), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(60.dp).clip(Radius.pill).background(c.surface).border(1.dp, c.lineStrong, Radius.pill)
            .drawBehind { drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.08f), Color.Transparent))) }, contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
        }
        Text(label, style = KineticType.micro, color = c.textDim, modifier = Modifier.padding(top = Space.s))
    }
}

@Composable
fun RecoveryGauge(r: RecoveryResult, modifier: Modifier = Modifier, size: Dp = 180.dp) {
    val c = Kinetic.colors
    val desc = when (r) { is RecoveryResult.Score -> "Recovery ${r.value} of 100, ${Recovery.band(r.value)}"; is RecoveryResult.Building -> "Recovery not available yet, baseline building" }
    Box(modifier.size(size).semantics(mergeDescendants = true) { contentDescription = desc }, contentAlignment = Alignment.Center) {
        ArcGauge((r as? RecoveryResult.Score)?.value, c.recovery, Modifier.size(size), colorEnd = c.recoveryDeep, stroke = (size.value / 18).dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            when (r) {
                is RecoveryResult.Score -> {
                    AnimatedNumber(r.value, KineticType.display.copy(fontSize = KineticType.display.fontSize * (size.value / 232f)), c.text)
                    Eyebrow("Recovery")
                }
                is RecoveryResult.Building -> {
                    Text("${r.progress.values.maxOrNull() ?: 0}/${Baseline.MIN_N}", style = KineticType.hero, color = c.text)
                    Eyebrow("Nights learned")
                }
            }
        }
    }
}

@Composable
fun DayTraceView(spans: List<TraceSpan>, hr: List<Pair<Long, Double>>, dayStartMs: Long, nowMs: Long?, laneHeight: Dp = 20.dp) {
    val c = Kinetic.colors
    val end = dayStartMs + 86_400_000L
    val lanes = spans.groupBy { it.lane }
    if (lanes.isEmpty()) Text("No sessions recorded yet today.", style = KineticType.label, color = c.textFaint, modifier = Modifier.padding(bottom = Space.s))
    Lane.entries.filter { it in lanes }.forEach { lane ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
            Text(laneName(lane), style = KineticType.micro, color = c.textDim, modifier = Modifier.width(64.dp))
            TraceLane(lanes.getValue(lane).map { LaneSpan(it.startMs, it.endMs, c.of(lane), hollow = it.auto && lane == Lane.RIDE) }, dayStartMs, end, nowMs, Modifier.weight(1f).height(laneHeight))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        Text("Heart", style = KineticType.micro, color = c.textDim, modifier = Modifier.width(64.dp))
        if (hr.isEmpty()) Text("No heart-rate data yet", style = KineticType.micro, color = c.textFaint)
        else HrStrip(hr, dayStartMs, end, c.heart, Modifier.weight(1f).height(laneHeight * 2.6f), nowMs = nowMs)
    }
    Row(Modifier.fillMaxWidth().padding(start = 64.dp, top = 6.dp)) {
        listOf("12 am", "6 am", "12 pm", "6 pm").forEach { Text(it, style = KineticType.micro, color = c.textFaint, modifier = Modifier.weight(1f)) }
    }
    val named = spans.filter { it.lane != Lane.SLEEP }
    if (named.isNotEmpty()) {
        Spacer(Modifier.height(Space.m))
        named.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Box(Modifier.size(8.dp).clip(Radius.pill).background(c.of(s.lane)))
                Text("  ${s.label}", style = KineticType.label, color = c.text, modifier = Modifier.weight(1f))
                Text((if (s.auto) "Auto · " else "") + hm(s.minutes), style = KineticType.micro, color = c.textDim)
            }
        }
    }
}

@Composable
private fun VitalTile(t: Tile, modifier: Modifier, onClick: () -> Unit) {
    val c = Kinetic.colors
    val col = c.of(t.def.signal).let { if (t.def.key == "rhr") c.heart else it }
    val b = t.baseline
    Card(modifier, onClick = onClick, label = "Open ${t.def.label}", padding = Space.m, shape = Radius.tile) {
        Column {
            Text(t.def.label, style = KineticType.label, color = c.textDim)
            Spacer(Modifier.height(Space.xs))
            Figure(fmt(t.today, t.def.decimals)?.let { if (t.def.key == "steps") "%,d".format(t.today!!.toLong()) else it }, t.def.unit,
                missingReason = if (t.def.key == "steps") "No steps yet" else "Not available yet")
            Sparkline(t.spark, col, Modifier.fillMaxWidth().height(34.dp).padding(vertical = 6.dp))
            val d = t.delta
            Text(
                when {
                    d != null -> "${fmtDelta(d, t.def.decimals)} ${t.def.unit} vs usual"
                    t.def.key != "steps" && (b == null || !b.ready) -> "Learning · ${b?.n ?: 0}/${Baseline.MIN_N} days"
                    else -> "Last 14 days"
                },
                style = KineticType.micro,
                color = when { d == null || t.def.direction == 0 -> c.textDim; d * t.def.direction >= 0 -> c.ok; else -> c.bad },
            )
        }
    }
}

fun syncAge(ms: Long?, now: Long): String {
    if (ms == null) return "not synced yet"
    val m = (now - ms) / 60_000
    return when { m < 1 -> "synced just now"; m < 60 -> "synced $m min ago"; m < 48 * 60 -> "synced ${m / 60} h ago"; else -> "synced ${m / 1440} d ago" }
}

fun KineticColors.of(c: dev.kinetic.analytics.CalCategory): Color = when (c) {
    dev.kinetic.analytics.CalCategory.MEETING -> sleep
    dev.kinetic.analytics.CalCategory.FOCUS -> recovery
    dev.kinetic.analytics.CalCategory.TRAVEL -> warn
    dev.kinetic.analytics.CalCategory.SPORT -> strain
    dev.kinetic.analytics.CalCategory.SOCIAL -> food
    dev.kinetic.analytics.CalCategory.OTHER -> textDim
}

@Composable
private fun PlanSection(u: TodayUi.Ready, nav: TodayNav) {
    val c = Kinetic.colors
    val zone = java.time.ZoneId.systemDefault()
    val hhmm = DateTimeFormatter.ofPattern("HH:mm")
    SectionLabel("Today's plan", Modifier.reveal(5), trailing = if (u.calendarOn) "Calendar ›" else null)
    val b = u.plan
    if (!u.calendarOn || b == null) {
        Card(Modifier.fillMaxWidth().reveal(5), onClick = nav.calendar, label = "Connect calendar") {
            Column {
                Text("Connect your calendar", style = KineticType.bodyStrong, color = c.text)
                Text("Kinetic puts recovery next to what's planned and suggests a bedtime from tomorrow's first event. It only reads your calendar and never changes it.",
                    style = KineticType.label, color = c.textDim, modifier = Modifier.padding(top = 4.dp))
            }
        }
        return
    }
    Card(Modifier.fillMaxWidth().reveal(5), onClick = nav.calendar, label = "Open calendar") {
        Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            b.lines.forEach { Text(it, style = KineticType.body, color = c.text) }
            val timed = b.today.filter { !it.event.allDay }.sortedBy { it.event.startMs }
            if (timed.isNotEmpty()) Spacer(Modifier.height(Space.s))
            timed.take(6).forEach { e ->
                val past = e.event.endMs < u.nowMs
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    Text(java.time.Instant.ofEpochMilli(e.event.startMs).atZone(zone).format(hhmm), style = KineticType.label.copy(fontFeatureSettings = "tnum"),
                        color = if (past) c.textFaint else c.textDim, modifier = Modifier.width(52.dp))
                    Box(Modifier.size(8.dp).clip(Radius.pill).background(c.of(e.category).copy(alpha = if (past) 0.4f else 1f)))
                    Text(e.event.title, style = KineticType.label, color = if (past) c.textFaint else c.text, maxLines = 1, modifier = Modifier.padding(start = Space.s).weight(1f))
                    Text(e.category.label, style = KineticType.micro, color = c.textFaint)
                }
            }
            if (timed.size > 6) Text("+${timed.size - 6} more", style = KineticType.micro, color = c.textFaint)
            b.bedtime?.let { bt ->
                Spacer(Modifier.height(Space.s))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Bedtime tonight", style = KineticType.label, color = c.textDim, modifier = Modifier.weight(1f))
                    Text(java.time.Instant.ofEpochMilli(bt.bedMs).atZone(zone).format(hhmm), style = KineticType.headline.copy(fontFeatureSettings = "tnum"), color = c.sleep)
                }
                Text(bt.reason, style = KineticType.micro, color = c.textFaint)
            }
        }
    }
}

/** Your initials (or a person) in a champagne ring: opens Profile. */
@Composable
private fun ProfileButton(onClick: () -> Unit) {
    val c = Kinetic.colors
    val vm = androidx.hilt.navigation.compose.hiltViewModel<ProfileBadgeViewModel>()
    val initials by vm.initials.collectAsStateWithLifecycle()
    Box(Modifier.size(40.dp).pressable(onClick, "Profile").clip(Radius.pill)
        .background(Brush.linearGradient(listOf(c.accentHi, c.accent, c.accentDeep))), contentAlignment = Alignment.Center) {
        val i = initials
        if (i.isNullOrEmpty()) androidx.compose.material3.Icon(dev.kinetic.designsystem.KIcons.Person, null, tint = Color(0xFF1A1610), modifier = Modifier.size(20.dp))
        else Text(i, style = KineticType.label, color = Color(0xFF1A1610))
    }
}

@dagger.hilt.android.lifecycle.HiltViewModel
class ProfileBadgeViewModel @javax.inject.Inject constructor(settings: dev.kinetic.local.Settings) : androidx.lifecycle.ViewModel() {
    val initials: kotlinx.coroutines.flow.StateFlow<String?> = settings.profile.map { p ->
        p.name?.split(' ')?.filter { it.isNotBlank() }?.take(2)?.joinToString("") { it.first().uppercase() }
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), null)
}
