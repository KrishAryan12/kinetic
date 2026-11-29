package dev.kinetic.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kinetic.analytics.Baseline
import dev.kinetic.analytics.Lane
import dev.kinetic.analytics.Recovery
import dev.kinetic.analytics.RecoveryResult
import dev.kinetic.analytics.TraceSpan
import dev.kinetic.designsystem.ArcGauge
import dev.kinetic.designsystem.Chip
import dev.kinetic.designsystem.Figure
import dev.kinetic.designsystem.HrStrip
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticColors
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.LaneSpan
import dev.kinetic.designsystem.Panel
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.Sparkline
import dev.kinetic.designsystem.TactileButton
import dev.kinetic.designsystem.TactileGhost
import dev.kinetic.designsystem.Tone
import dev.kinetic.designsystem.TraceLane
import java.time.format.DateTimeFormatter

data class TodayNav(
    val metric: (String) -> Unit,
    val sleep: () -> Unit,
    val recovery: () -> Unit,
    val timeline: () -> Unit,
    val log: () -> Unit,
    val system: () -> Unit,
    val sync: () -> Unit,
)

fun KineticColors.of(s: Signal): Color = when (s) {
    Signal.RECOVERY -> recovery; Signal.SLEEP -> sleep; Signal.STRAIN -> strain; Signal.FOOD -> food; Signal.NEUTRAL -> textDim
}

fun KineticColors.of(l: Lane): Color = when (l) {
    Lane.SLEEP -> sleep; Lane.ACTIVITY -> strain; Lane.RIDE -> text.copy(alpha = 0.6f); Lane.CALENDAR -> textDim; Lane.FOOD -> food
}

@Composable
fun TodayRoute(nav: TodayNav, vm: TodayViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    when (val u = ui) {
        TodayUi.Loading -> LoadingState("Opening encrypted store…")
        is TodayUi.Empty -> EmptyToday(u.fake, nav)
        is TodayUi.Ready -> TodayScreen(u, nav)
    }
}

@Composable
fun LoadingState(text: String) {
    val c = Kinetic.colors
    Box(Modifier.fillMaxSize().background(c.base), contentAlignment = Alignment.Center) { Text(text, style = KineticType.figure, color = c.textDim) }
}

@Composable
private fun EmptyToday(fake: Boolean, nav: TodayNav) {
    val c = Kinetic.colors
    Column(Modifier.fillMaxSize().background(c.base).padding(Space.xl), verticalArrangement = Arrangement.Center) {
        Text("No telemetry yet", style = KineticType.title, color = c.text)
        Spacer(Modifier.height(Space.s))
        Text(if (fake) "Fake mode is on. The first sync is still generating data."
             else "Kinetic has nothing from Google Health yet. Sign in on System, or switch on fake data to explore.", style = KineticType.body, color = c.textDim)
        Spacer(Modifier.height(Space.xl))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            TactileButton("Open System", nav.system, Modifier.weight(1f))
            TactileGhost("Sync now", nav.sync, Modifier.weight(1f))
        }
    }
}

@Composable
fun TodayScreen(u: TodayUi.Ready, nav: TodayNav) {
    val c = Kinetic.colors
    val f = u.facts
    Column(Modifier.fillMaxSize().background(c.base).verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
        Spacer(Modifier.height(Space.l))
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(u.date.format(DateTimeFormatter.ofPattern("EEEE")), style = KineticType.title, color = c.text, modifier = Modifier.semantics { heading() })
                Text(u.date.format(DateTimeFormatter.ofPattern("d MMM yyyy")).uppercase(), style = KineticType.micro, color = c.textDim)
            }
            if (u.fake) Chip("Fake data", Tone.WARN) else Chip(syncAge(u.lastSyncMs, u.nowMs), if (u.lastSyncMs != null && u.nowMs - u.lastSyncMs < 2 * 3_600_000) Tone.OK else Tone.WARN)
        }
        Spacer(Modifier.height(Space.l))

        // Hero: recovery gauge + key figures
        Row(verticalAlignment = Alignment.CenterVertically) {
            RecoveryGauge(f.recovery, Modifier.clickable(onClickLabel = "Explain recovery") { nav.recovery() })
            Column(Modifier.padding(start = Space.l).weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                Kv("SLEEP", f.sleep?.asleepMin?.let(::hm), c.sleep, "no main sleep yet") { nav.sleep() }
                Kv("DEBT 7 D", f.sleepDebtMin?.let(::hm), c.sleep, "need ${Baseline.MIN_N} nights") { nav.sleep() }
                val hrv = f.tiles.first { it.def.key == "hrv" }
                Kv("HRV", hrv.today?.let { "${fmt(it, 0)} ms" }, c.recovery, "not published yet") { nav.metric("hrv") }
            }
        }
        Spacer(Modifier.height(Space.m))
        // Brief: facts only
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                f.brief.forEach { Text(it, style = KineticType.body, color = c.text) }
            }
        }
        Spacer(Modifier.height(Space.l))
        // Tactile actions (direction A)
        Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            TactileButton("+ Log", nav.log, Modifier.weight(1.2f))
            TactileGhost("Trace", nav.timeline, Modifier.weight(1f))
            TactileGhost("Sync", nav.sync, Modifier.weight(1f))
        }

        // Trace (direction C)
        SectionLabel("Trace · today", trailing = "00 → 24")
        Spacer(Modifier.height(Space.s))
        Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Open timeline") { nav.timeline() }) {
            DayTraceView(f.trace, u.hr, u.dayStartMs, u.nowMs)
        }

        // Vitals
        SectionLabel("Vitals vs your 60-day baseline")
        Spacer(Modifier.height(Space.s))
        f.tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(bottom = Space.s)) {
                row.forEach { VitalTile(it, Modifier.weight(1f)) { nav.metric(it.def.key) } }
                if (row.size == 1) VitalTile(f.steps, Modifier.weight(1f)) { nav.metric("steps") }
            }
        }
        if (f.tiles.size % 2 == 0) VitalTile(f.steps, Modifier.fillMaxWidth()) { nav.metric("steps") }

        Spacer(Modifier.height(Space.l))
        Text("Recovery v${Recovery.VERSION} · Baseline v${Baseline.VERSION} · How is this calculated? ›", style = KineticType.micro, color = c.textDim,
            modifier = Modifier.clickable { nav.recovery() }.padding(vertical = Space.s))
        Spacer(Modifier.height(Space.xxl))
    }
}

@Composable
fun RecoveryGauge(r: RecoveryResult, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 156.dp) {
    val c = Kinetic.colors
    val desc = when (r) { is RecoveryResult.Score -> "Recovery ${r.value} of 100, ${Recovery.band(r.value)}"; is RecoveryResult.Building -> "Recovery not available yet, baseline building" }
    Box(modifier.size(size).semantics(mergeDescendants = true) { contentDescription = desc }, contentAlignment = Alignment.Center) {
        ArcGauge((r as? RecoveryResult.Score)?.value, c.recovery, Modifier.size(size))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            when (r) {
                is RecoveryResult.Score -> {
                    Text("${r.value}", style = KineticType.hero.copy(fontSize = KineticType.hero.fontSize * 1.15f), color = c.text)
                    Text("RECOVERY", style = KineticType.label, color = c.recovery)
                    if (r.lowConfidence) Text("low confidence", style = KineticType.micro, color = c.warn)
                }
                is RecoveryResult.Building -> {
                    Text("—", style = KineticType.hero, color = c.textFaint)
                    Text("BASELINE", style = KineticType.label, color = c.textDim)
                    Text("${r.progress.values.maxOrNull() ?: 0}/${Baseline.MIN_N} nights", style = KineticType.micro, color = c.textDim)
                }
            }
        }
    }
}

@Composable
private fun Kv(k: String, v: String?, color: Color, missing: String, onClick: () -> Unit) {
    val c = Kinetic.colors
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Text(k, style = KineticType.label, color = color)
        if (v != null) Text(v, style = KineticType.figureLarge.copy(fontSize = KineticType.figureLarge.fontSize * 0.8f), color = c.text)
        else Text("— $missing", style = KineticType.figure, color = c.textFaint)
    }
}

@Composable
fun DayTraceView(spans: List<TraceSpan>, hr: List<Pair<Long, Double>>, dayStartMs: Long, nowMs: Long?, laneHeight: androidx.compose.ui.unit.Dp = 18.dp) {
    val c = Kinetic.colors
    val end = dayStartMs + 86_400_000L
    Row(Modifier.fillMaxWidth().padding(start = 64.dp)) {
        listOf("00", "06", "12", "18", "24").forEachIndexed { i, t ->
            Text(t, style = KineticType.micro, color = c.textFaint, modifier = if (i < 4) Modifier.weight(1f) else Modifier)
        }
    }
    val lanes = spans.groupBy { it.lane }
    if (lanes.isEmpty()) Text("No sessions recorded today yet.", style = KineticType.figure, color = c.textFaint, modifier = Modifier.padding(vertical = Space.s))
    Lane.entries.filter { it in lanes }.forEach { lane ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
            Text(lane.name.lowercase(), style = KineticType.micro, color = c.textDim, modifier = Modifier.width(64.dp))
            TraceLane(lanes.getValue(lane).map { LaneSpan(it.startMs, it.endMs, c.of(lane), hollow = it.auto && lane == Lane.RIDE) }, dayStartMs, end, nowMs, Modifier.weight(1f).height(laneHeight))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Text("hr", style = KineticType.micro, color = c.textDim, modifier = Modifier.width(64.dp))
        if (hr.isEmpty()) Text("no heart-rate samples (missing, not zero)", style = KineticType.micro, color = c.textFaint)
        else HrStrip(hr, dayStartMs, end, c.bad.copy(alpha = 0.85f), Modifier.weight(1f).height(laneHeight * 2.4f))
    }
    if (spans.isNotEmpty()) {
        Spacer(Modifier.height(Space.xs))
        Text(spans.filter { it.lane != Lane.SLEEP }.joinToString("   ") { (if (it.auto) "◌ " else "● ") + it.label + " " + hm(it.minutes) }.ifEmpty { "◌ auto-detected  ● logged" },
            style = KineticType.micro, color = c.textDim)
    }
}

@Composable
private fun VitalTile(t: Tile, modifier: Modifier, onClick: () -> Unit) {
    val c = Kinetic.colors
    val col = c.of(t.def.signal)
    val b = t.baseline
    Column(modifier.background(c.surface).clickable(onClickLabel = "Open ${t.def.label}", onClick = onClick).padding(Space.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t.def.label.uppercase(), style = KineticType.label, color = c.textDim, modifier = Modifier.weight(1f))
            when {
                t.def.key == "steps" -> {}
                b == null || !b.ready -> Text("BASELINE ${b?.n ?: 0}/${Baseline.MIN_N}", style = KineticType.micro, color = c.warn)
            }
        }
        Figure(fmt(t.today, t.def.decimals)?.let { if (t.def.key == "steps") "%,d".format(t.today!!.toLong()) else it }, t.def.unit,
            missingReason = if (t.def.key == "steps") "no step records today" else "not published yet")
        Sparkline(t.spark, col, Modifier.fillMaxWidth().height(24.dp).padding(vertical = 3.dp))
        val d = t.delta
        Text(if (d != null) "${fmtDelta(d, t.def.decimals)} ${t.def.unit} vs median" else "14 days", style = KineticType.micro,
            color = when { d == null || t.def.direction == 0 -> c.textDim; d * t.def.direction >= 0 -> c.ok; else -> c.bad })
    }
}

fun syncAge(ms: Long?, now: Long): String {
    if (ms == null) return "never synced"
    val m = (now - ms) / 60_000
    return when { m < 1 -> "synced now"; m < 60 -> "synced ${m} m ago"; m < 48 * 60 -> "synced ${m / 60} h ago"; else -> "synced ${m / 1440} d ago" }
}
