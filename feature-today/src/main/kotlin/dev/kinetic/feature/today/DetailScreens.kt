package dev.kinetic.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kinetic.analytics.Baseline
import dev.kinetic.analytics.Lane
import dev.kinetic.analytics.Recovery
import dev.kinetic.analytics.RecoveryResult
import dev.kinetic.analytics.SleepCalc
import dev.kinetic.analytics.Stage
import dev.kinetic.designsystem.Band
import dev.kinetic.designsystem.Figure
import dev.kinetic.designsystem.HypnoSpan
import dev.kinetic.designsystem.HypnoStage
import dev.kinetic.designsystem.Hypnogram
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.Panel
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.SeriesPoint
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.TactileGhost
import dev.kinetic.designsystem.TimeSeriesChart
import dev.kinetic.designsystem.ZBar
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.exp

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM")
private fun hhmm(ms: Long, off: Int) = Instant.ofEpochMilli(ms).atOffset(ZoneOffset.ofTotalSeconds(off)).toLocalTime().toString().take(5)

@Composable
fun DetailScaffold(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val c = Kinetic.colors
    Column(Modifier.fillMaxSize().background(c.base).verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
        Spacer(Modifier.height(Space.m))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹ back", style = KineticType.figure, color = c.textDim, modifier = Modifier.clickable(onClick = onBack).padding(vertical = Space.s, horizontal = 2.dp))
        }
        Text(title, style = KineticType.title, color = c.text, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(Space.m))
        content()
        Spacer(Modifier.height(Space.xxl))
    }
}

@Composable
private fun RangePicker(selected: Int, options: List<Int>, onPick: (Int) -> Unit) {
    val c = Kinetic.colors
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        options.forEach { d ->
            val on = d == selected
            Text("${d} D", style = KineticType.label, color = if (on) c.base else c.textDim,
                modifier = Modifier.background(if (on) c.text else c.base).border(1.dp, c.line).clickable { onPick(d) }.padding(horizontal = Space.m, vertical = Space.s))
        }
    }
}

@Composable
fun MetricRoute(onBack: () -> Unit, vm: MetricViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    val def = vm.def
    DetailScaffold(def.label, onBack) {
        val u = ui ?: run { Text("Loading…", style = KineticType.figure, color = c.textDim); return@DetailScaffold }
        val scale: (Double) -> Double = { if (def.key == "sleep") it / 60.0 else it }
        val unit = if (def.key == "sleep") "h" else def.unit
        Figure(fmt(u.todayValue?.let(scale), def.decimals), unit, missingReason = "no value today", style = KineticType.display)
        val b = u.baseline?.takeIf { it.ready }
        val med = b?.let { if (def.logScale) exp(it.median) else it.median }
        Text(when {
            b == null -> "Baseline building: ${u.baseline?.n ?: 0}/${Baseline.MIN_N} days with data in the last ${Baseline.WINDOW_DAYS}."
            else -> "60-day median ${fmt(scale(med!!), def.decimals)} $unit · n = ${b.n}"
        }, style = KineticType.figure, color = c.textDim)
        Spacer(Modifier.height(Space.m))
        RangePicker(u.days, listOf(14, 30, 90)) { vm.range.value = it }
        Spacer(Modifier.height(Space.m))
        val band = b?.let { if (def.logScale) Band(exp(it.median - it.sigma), exp(it.median + it.sigma)) else Band(it.median - it.sigma, it.median + it.sigma) }
        TimeSeriesChart(
            points = u.series.map { SeriesPoint(it.epochDay, it.value?.let(scale)) },
            color = c.of(def.signal),
            band = band?.let { Band(scale(it.lo), scale(it.hi)) },
            label = { p -> LocalDate.ofEpochDay(p.x).format(dayFmt) + "   " + (p.y?.let { "${fmt(it, def.decimals)} $unit" } ?: "missing") },
            bars = def.key == "steps" || def.key == "sleep",
        )
        Text("Shaded band: your median ± 1 robust σ. Scrub to read days; pinch to zoom. Gaps are missing days.", style = KineticType.micro, color = c.textFaint)
        SectionLabel("Days with data")
        val n = u.series.count { it.value != null }
        Text("$n of ${u.days} (${u.days - n} missing)", style = KineticType.figure, color = c.text)
        SectionLabel("How is this calculated?")
        Text(def.explain, style = KineticType.body, color = c.textDim)
        Text("Baseline v${Baseline.VERSION}: median and 1.4826 × MAD of the previous ${Baseline.WINDOW_DAYS} days, today excluded; needs ${Baseline.MIN_N} days.",
            style = KineticType.figure, color = c.textDim, modifier = Modifier.padding(top = Space.s))
    }
}

@Composable
fun SleepRoute(onBack: () -> Unit, vm: SleepViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    DetailScaffold("Sleep", onBack) {
        val u = ui ?: run { Text("Loading…", style = KineticType.figure, color = c.textDim); return@DetailScaffold }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TactileGhost("‹", { vm.shift(-1) }, Modifier.width(64.dp))
            Text("Night to " + u.wake.format(dayFmt), style = KineticType.bodyStrong, color = c.text, modifier = Modifier.weight(1f).padding(horizontal = Space.s))
            TactileGhost("›", { vm.shift(1) }, Modifier.width(64.dp))
        }
        Spacer(Modifier.height(Space.m))
        val n = u.night; val s = u.stats
        if (n == null || s == null) {
            Panel { Text("No main sleep recorded for this night. Band not worn, or not synced yet.", style = KineticType.body, color = c.textDim) }
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Figure(hm(s.asleepMin), style = KineticType.display.copy(fontSize = KineticType.hero.fontSize))
                Spacer(Modifier.width(Space.m))
                Text("${hhmm(n.startMs, n.offsetSec)} → ${hhmm(n.endMs, n.offsetSec)}", style = KineticType.figure, color = c.textDim, modifier = Modifier.padding(bottom = 6.dp))
            }
            Text("in bed ${hm(s.inBedMin)} · efficiency ${"%.0f".format(s.efficiency * 100)}% · ${s.awakenings} awakenings", style = KineticType.figure, color = c.textDim)
            Spacer(Modifier.height(Space.m))
            if (n.stages.isNotEmpty()) {
                Row {
                    Column(Modifier.width(44.dp).height(140.dp), verticalArrangement = Arrangement.SpaceEvenly) {
                        listOf("wake", "rem", "light", "deep").forEach { Text(it, style = KineticType.micro, color = c.textFaint) }
                    }
                    Hypnogram(n.stages.mapNotNull { st ->
                        val hs = when (st.stage) { Stage.AWAKE -> HypnoStage.AWAKE; Stage.REM -> HypnoStage.REM; Stage.LIGHT, Stage.ASLEEP -> HypnoStage.LIGHT; Stage.DEEP -> HypnoStage.DEEP; Stage.UNKNOWN -> null }
                        hs?.let { HypnoSpan(st.startMs, st.endMs, it) }
                    }, Modifier.weight(1f).height(140.dp))
                }
                Spacer(Modifier.height(Space.m))
                val total = s.byStage.values.sum().coerceAtLeast(1)
                listOf(Stage.AWAKE to c.stageAwake, Stage.REM to c.stageRem, Stage.LIGHT to c.stageLight, Stage.DEEP to c.stageDeep).forEach { (st, col) ->
                    val m = s.byStage[st] ?: 0
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                        Box(Modifier.size(10.dp).background(col))
                        Text("  " + st.name.lowercase(), style = KineticType.figure, color = c.text, modifier = Modifier.width(80.dp))
                        Box(Modifier.weight(1f).height(8.dp).background(c.line)) { Box(Modifier.fillMaxWidth(m / total.toFloat()).height(8.dp).background(col)) }
                        Text("  ${hm(m)} · ${m * 100 / total}%", style = KineticType.figure, color = c.textDim, modifier = Modifier.width(120.dp))
                    }
                }
            } else Text("No stage data for this night.", style = KineticType.figure, color = c.textFaint)
            Text("Source: ${s.source}", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
        }
        SectionLabel("Last 30 nights", trailing = u.needMin?.let { "need ${hm(it)}" })
        Spacer(Modifier.height(Space.s))
        TimeSeriesChart(
            points = u.history.map { SeriesPoint(it.epochDay, it.value?.div(60.0)) },
            color = c.sleep, band = u.needMin?.let { Band(it / 60.0 - 0.02, it / 60.0 + 0.02) },
            label = { p -> LocalDate.ofEpochDay(p.x).format(dayFmt) + "   " + (p.y?.let { hm((it * 60).toInt()) } ?: "no night recorded") },
            bars = true, height = 160.dp,
        )
        SectionLabel("Debt & need")
        Text(when {
            u.needMin == null -> "Sleep need appears after ${Baseline.MIN_N} recorded nights."
            else -> "Need ${hm(u.needMin)} (v${SleepCalc.VERSION}: your 60-night median, at least 7 h). 7-night debt ${hm(u.debtMin ?: 0)}, counted only on nights with data."
        }, style = KineticType.body, color = c.textDim)
    }
}

@Composable
fun RecoveryRoute(onBack: () -> Unit, vm: TodayViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    DetailScaffold("Recovery", onBack) {
        val u = ui as? TodayUi.Ready ?: run { Text("No data yet.", style = KineticType.figure, color = c.textDim); return@DetailScaffold }
        val r = u.facts.recovery
        Row(verticalAlignment = Alignment.CenterVertically) {
            RecoveryGauge(r)
            Text(when (r) { is RecoveryResult.Score -> Recovery.band(r.value).replaceFirstChar(Char::uppercase); is RecoveryResult.Building -> "Building your baseline" },
                style = KineticType.bodyStrong, color = c.text, modifier = Modifier.padding(start = Space.l))
        }
        SectionLabel("Contributions (σ vs your baseline, + = better)")
        when (r) {
            is RecoveryResult.Score -> {
                r.parts.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(p.label, style = KineticType.figure, color = c.text, modifier = Modifier.width(96.dp))
                        ZBar(p.signedZ, c.recovery, Modifier.weight(1f).height(16.dp))
                        Text("%+.1f × %.2f".format(p.signedZ, p.weight), style = KineticType.figure, color = c.textDim, modifier = Modifier.width(96.dp).padding(start = Space.s))
                    }
                }
                if (r.missing.isNotEmpty()) Text("Not used today (missing or baseline < ${Baseline.MIN_N}): ${r.missing.joinToString()}", style = KineticType.figure, color = c.warn, modifier = Modifier.padding(top = Space.s))
            }
            is RecoveryResult.Building -> r.progress.forEach { (k, n) ->
                Text("${Metrics.byKey(k)?.label ?: k}: $n/${Baseline.MIN_N}", style = KineticType.figure, color = c.textDim)
            }
        }
        SectionLabel("How is this calculated?")
        Text(
            "Recovery v${Recovery.VERSION} (my own heuristic). For each input: robust z = (today − 60-day median) ÷ (1.4826 × MAD), " +
                "HRV on a log scale. Signs are flipped where lower is better (resting HR, respiratory rate, skin temperature), each z is " +
                "clamped to ±3, then weighted (HRV 1.5, RHR 1.25, sleep 1.0, resp 0.75, temp 0.75) and averaged. The average goes through " +
                "the normal CDF: 50 = exactly your baseline. Needs at least 2 inputs with ${Baseline.MIN_N}+ days of baseline; fewer than 3 inputs is marked low confidence. " +
                "Reference for the HRV part: Plews et al., 2012 (ln rMSSD vs rolling baseline). Not a medical measure.",
            style = KineticType.body, color = c.textDim,
        )
    }
}

@Composable
fun TimelineRoute(onSleep: () -> Unit, vm: TimelineViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    val u = ui ?: return LoadingState("Loading trace…")
    Column(Modifier.fillMaxSize().background(c.base).verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
        Spacer(Modifier.height(Space.l))
        Text("Timeline", style = KineticType.title, color = c.text, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(Space.m))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TactileGhost("‹", { vm.shift(-1) }, Modifier.width(64.dp))
            Text(u.date.format(DateTimeFormatter.ofPattern("EEEE d MMM")), style = KineticType.bodyStrong, color = c.text, modifier = Modifier.weight(1f).padding(horizontal = Space.s))
            TactileGhost("›", { vm.shift(1) }, Modifier.width(64.dp))
        }
        Spacer(Modifier.height(Space.l))
        DayTraceView(u.spans, u.hr, u.startMs, u.nowMs, laneHeight = 24.dp)
        SectionLabel("Spans", trailing = "${u.spans.size}")
        if (u.spans.isEmpty()) Text("Nothing recorded this day.", style = KineticType.figure, color = c.textFaint)
        u.spans.forEach { s ->
            Row(Modifier.fillMaxWidth().clickable(enabled = s.lane == Lane.SLEEP) { onSleep() }.padding(vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(c.of(s.lane)))
                Text("  " + java.time.Instant.ofEpochMilli(s.startMs).atZone(java.time.ZoneId.systemDefault()).toLocalTime().toString().take(5),
                    style = KineticType.figure, color = c.textDim, modifier = Modifier.width(64.dp))
                Text(s.label, style = KineticType.body, color = c.text, modifier = Modifier.weight(1f))
                Text((if (s.auto) "auto  " else "") + hm(s.minutes), style = KineticType.figure, color = c.textDim)
            }
        }
        val hr = u.hr
        if (hr.isNotEmpty()) {
            SectionLabel("Heart rate")
            Text("min ${hr.minOf { it.second }.toInt()} · max ${hr.maxOf { it.second }.toInt()} bpm · ${hr.size} samples", style = KineticType.figure, color = c.textDim)
        }
        Spacer(Modifier.height(Space.xxl))
    }
}
