package dev.kinetic.feature.today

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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Figure
import dev.kinetic.designsystem.HypnoSpan
import dev.kinetic.designsystem.HypnoStage
import dev.kinetic.designsystem.Hypnogram
import dev.kinetic.designsystem.KIcons
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.RoundButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Segmented
import dev.kinetic.designsystem.SeriesPoint
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.TimeSeriesChart
import dev.kinetic.designsystem.ZBar
import dev.kinetic.designsystem.pressable
import dev.kinetic.designsystem.reveal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.exp

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM")
private fun hhmm(ms: Long, off: Int) = Instant.ofEpochMilli(ms).atOffset(ZoneOffset.ofTotalSeconds(off)).toLocalTime().toString().take(5)

@Composable
fun DetailScaffold(title: String, onBack: () -> Unit, glow: Color = Kinetic.colors.textDim, eyebrow: String? = null, content: @Composable () -> Unit) {
    val c = Kinetic.colors
    val scroll = rememberScrollState()
    // A compact bar fades in once the large title has scrolled away, so you always know where you are.
    val barAlpha by androidx.compose.animation.core.animateFloatAsState(if (scroll.value > 180) 1f else 0f, androidx.compose.animation.core.tween(dev.kinetic.designsystem.Motion.FAST), label = "bar")
    Ambient(glow) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = Space.gutter)) {
                dev.kinetic.designsystem.ScreenHeader(title, onBack, eyebrow = eyebrow)
                Spacer(Modifier.height(Space.l))
                content()
                Spacer(Modifier.height(96.dp))
            }
            if (barAlpha > 0.01f) Row(
                Modifier.fillMaxWidth().graphicsLayer { alpha = barAlpha }.background(Brush.verticalGradient(listOf(c.base, c.base.copy(alpha = 0.92f), Color.Transparent)))
                    .padding(horizontal = Space.gutter).padding(top = Space.m, bottom = Space.xl),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dev.kinetic.designsystem.BackButton(onBack)
                Text(title, style = KineticType.bodyStrong, color = c.text, maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = Space.m))
            }
        }
    }
}

@Composable
private fun Explain(text: String) {
    Card(Modifier.fillMaxWidth()) { Text(text, style = KineticType.body, color = Kinetic.colors.textDim) }
}

@Composable
fun MetricRoute(onBack: () -> Unit, vm: MetricViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    val def = vm.def
    val col = c.of(def.signal).let { if (def.key == "rhr") c.heart else it }
    val periods = Period.entries.filter { it != Period.DAY || def.intraday }
    DetailScaffold(def.label, onBack, col) {
        val u = ui ?: run { Text("Loading…", style = KineticType.label, color = c.textDim); return@DetailScaffold }
        val k = def.scale
        val unit = def.unit
        fun f(v: Double?) = fmt(v?.times(k), def.decimals)

        Segmented(periods.map { it.short }, periods.indexOf(u.period).coerceAtLeast(0), { vm.setPeriod(periods[it]) }, Modifier.fillMaxWidth().reveal(0))
        Spacer(Modifier.height(Space.m))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.reveal(0)) {
            RoundButton("‹", "Earlier", { vm.shift(1) })
            androidx.compose.animation.AnimatedContent(u.window.title, label = "title", modifier = Modifier.weight(1f)) { t ->
                Text(t, style = KineticType.bodyStrong, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            RoundButton("›", "Later", { vm.shift(-1) }, enabled = u.offset > 0)
        }
        Spacer(Modifier.height(Space.l))

        // Headline: the period's story in one number.
        val heart = u.heartDay
        val (head, sub) = when {
            u.period == Period.DAY && heart -> u.dayValue to "resting · ${u.cur.min?.value?.let { "${it.toInt()}–${u.cur.max!!.value!!.toInt()} bpm through the day" } ?: "no heart rate yet"}"
            u.period == Period.DAY -> u.dayValue to (if (def.sum) "total" else "")
            def.sum -> u.cur.avg to "daily average"
            else -> u.cur.avg to "average"
        }
        Figure(f(head), unit, missingReason = "Nothing recorded in this period", style = KineticType.display, modifier = Modifier.reveal(1))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.reveal(1)) {
            if (sub.isNotEmpty()) Text(sub, style = KineticType.label, color = c.textDim)
            val prevHead = if (u.period == Period.DAY) u.prev.total ?: u.prev.avg else u.prev.avg
            if (head != null && prevHead != null && prevHead != 0.0) {
                val d = head - prevHead
                val better = when { def.direction == 0 -> null; d == 0.0 -> null; else -> (d > 0) == (def.direction > 0) }
                val pct = d / kotlin.math.abs(prevHead) * 100
                Spacer(Modifier.width(Space.s))
                Text((if (d >= 0) "▲ " else "▼ ") + (if (kotlin.math.abs(pct) < 100 && def.key != "temp") "${kotlin.math.abs(pct).toInt()}%" else f(kotlin.math.abs(d)) + " $unit") +
                    " vs " + when (u.period) { Period.DAY -> "day before"; Period.WEEK -> "week before"; Period.MONTH -> "month before"; Period.HALF -> "6 months before"; Period.YEAR -> "year before" },
                    style = KineticType.micro, color = when (better) { true -> c.ok; false -> c.warn; null -> c.textDim },
                    modifier = Modifier.clip(Radius.pill).background(c.surfaceHigh).padding(horizontal = 8.dp, vertical = 3.dp))
            }
        }
        Spacer(Modifier.height(Space.l))

        val b = u.baseline?.takeIf { it.ready && (u.period == Period.WEEK || u.period == Period.MONTH) }
        val band = b?.let { if (def.logScale) Band(exp(it.median - it.sigma), exp(it.median + it.sigma)) else Band(it.median - it.sigma, it.median + it.sigma) }
        Card(Modifier.fillMaxWidth().reveal(2)) {
            androidx.compose.animation.Crossfade(u.period to u.offset, label = "chart") { _ ->
                TimeSeriesChart(
                    points = u.points.map { SeriesPoint(it.epochDay, it.value?.times(k)) },
                    color = col,
                    band = band?.let { Band(it.lo * k, it.hi * k) },
                    label = { p ->
                        val y = p.y?.let { "${fmt(it, def.decimals)} $unit".trim() } ?: "no reading"
                        when {
                            u.period == Period.DAY && heart -> "%d:%02d".format(p.x / 12, (p.x % 12) * 5) + " · " + y
                            u.period == Period.DAY -> "${p.x}:00–${p.x + 1}:00 · " + y
                            else -> Periods.bucketLabel(u.period, Bucket(p.x, p.y)) + " · " + y + if (u.period == Period.HALF || u.period == Period.YEAR) " a day" else ""
                        }
                    },
                    bars = def.sum || def.key == "sleep",
                )
            }
        }
        Text(when {
            band != null -> "Shaded: your usual range. Slide across to read a value."
            u.period == Period.HALF -> "Each bar is a week's daily average. Slide across to read one."
            u.period == Period.YEAR -> "Each bar is a month's daily average. Slide across to read one."
            else -> "Slide across to read a value."
        }, style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))

        // Stats row.
        Spacer(Modifier.height(Space.m))
        val stats = if (u.period == Period.DAY) listOfNotNull(
            if (heart) "Lowest" to f(u.cur.min?.value) else null,
            if (heart) "Highest" to f(u.cur.max?.value) else "Busiest hour" to f(u.cur.max?.value),
            "Day before" to f(u.prev.total ?: u.prev.avg),
        ) else listOfNotNull(
            if (def.sum) "Total" to f(u.cur.total) else null,
            (if (def.sum) "Best day" else "Highest") to f(u.cur.max?.value),
            (if (def.sum) "Lowest day" else "Lowest") to f(u.cur.min?.value),
            if (!def.sum) "Days" to "${u.cur.n}" else null,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.reveal(3)) {
            stats.forEach { (label, v) ->
                Card(Modifier.weight(1f), padding = Space.m) {
                    Column {
                        Text(label.uppercase(), style = KineticType.eyebrow, color = c.textFaint, maxLines = 1)
                        Spacer(Modifier.height(4.dp))
                        Text(v ?: "—", style = KineticType.figure, color = if (v == null) c.textFaint else c.text, maxLines = 1)
                    }
                }
            }
        }

        if (u.period != Period.DAY) {
            val days = minOf(u.window.days, (minOf(u.window.to, LocalDate.now()).toEpochDay() - u.window.from.toEpochDay() + 1).toInt())
            SectionLabel("Coverage")
            Text("${u.cur.n} of $days days have a reading" + if (days > u.cur.n) " · ${days - u.cur.n} missing (not counted as zero)" else "", style = KineticType.body, color = c.text)
        }
        b?.let {
            val med = if (def.logScale) exp(it.median) else it.median
            SectionLabel("Your usual")
            Text("Usually ${fmt(med * k, def.decimals)} $unit, based on ${it.n} days", style = KineticType.body, color = c.text)
        }
        SectionLabel("How it's calculated")
        Explain(def.explain + "\n\nYour usual range is the median of the previous ${Baseline.WINDOW_DAYS} days ± a robust spread (1.4826 × MAD), and needs ${Baseline.MIN_N} days. Baseline v${Baseline.VERSION}.")
    }
}

@Composable
fun SleepRoute(onBack: () -> Unit, onProfile: () -> Unit = {}, vm: SleepViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    DetailScaffold("Sleep", onBack, c.sleep) {
        val u = ui ?: run { Text("Loading…", style = KineticType.label, color = c.textDim); return@DetailScaffold }
        Card(Modifier.fillMaxWidth().padding(bottom = Space.m).reveal(0), onClick = onProfile, label = "Open your monthly sleep profile", padding = Space.m, tint = c.sleep) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Sleep profile", style = KineticType.bodyStrong, color = c.text)
                    Text("Your last 30 days: chronotype, consistency, stages and what changed", style = KineticType.micro, color = c.textFaint)
                }
                Text("›", style = KineticType.headline, color = c.textDim)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.reveal(1)) {
            RoundButton("‹", "Previous night", { vm.shift(-1) })
            Text("Night before " + u.wake.format(dayFmt), style = KineticType.bodyStrong, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            RoundButton("›", "Next night", { vm.shift(1) }, enabled = u.wake.isBefore(LocalDate.now()))
        }
        Spacer(Modifier.height(Space.l))
        val n = u.night; val s = u.stats
        if (n == null || s == null) {
            Card(Modifier.fillMaxWidth()) { Text("No main sleep recorded this night. The band may not have been worn, or it hasn't synced yet.", style = KineticType.body, color = c.textDim) }
        } else {
            Column(Modifier.reveal(2)) {
                Figure("${s.asleepMin / 60}h ${"%02d".format(s.asleepMin % 60)}m", style = KineticType.display)
                Text("${hhmm(n.startMs, n.offsetSec)} – ${hhmm(n.endMs, n.offsetSec)} · ${"%.0f".format(s.efficiency * 100)}% efficient · woke ${s.awakenings}×",
                    style = KineticType.label, color = c.textDim)
            }
            Spacer(Modifier.height(Space.l))
            if (n.stages.isNotEmpty()) {
                Card(Modifier.fillMaxWidth().reveal(3)) {
                    Column {
                        Row {
                            Column(Modifier.width(52.dp).height(150.dp), verticalArrangement = Arrangement.SpaceEvenly) {
                                listOf("Awake", "REM", "Light", "Deep").forEach { Text(it, style = KineticType.micro, color = c.textFaint) }
                            }
                            Hypnogram(n.stages.mapNotNull { st ->
                                val hs = when (st.stage) { Stage.AWAKE -> HypnoStage.AWAKE; Stage.REM -> HypnoStage.REM; Stage.LIGHT, Stage.ASLEEP -> HypnoStage.LIGHT; Stage.DEEP -> HypnoStage.DEEP; Stage.UNKNOWN -> null }
                                hs?.let { HypnoSpan(st.startMs, st.endMs, it) }
                            }, Modifier.weight(1f).height(150.dp))
                        }
                        Spacer(Modifier.height(Space.l))
                        val total = s.byStage.values.sum().coerceAtLeast(1)
                        listOf(Stage.DEEP to c.stageDeep, Stage.REM to c.stageRem, Stage.LIGHT to c.stageLight, Stage.AWAKE to c.stageAwake).forEach { (st, col) ->
                            val m = s.byStage[st] ?: 0
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 5.dp)) {
                                Text(st.name.lowercase().replaceFirstChar(Char::uppercase).replace("Rem", "REM"), style = KineticType.label, color = c.text, modifier = Modifier.width(64.dp))
                                Box(Modifier.weight(1f).height(8.dp).clip(Radius.pill).background(c.line)) {
                                    Box(Modifier.fillMaxWidth(m / total.toFloat()).height(8.dp).clip(Radius.pill).background(col))
                                }
                                Text(hm(m), style = KineticType.micro, color = c.textDim, textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
                            }
                        }
                    }
                }
            } else Text("No stage breakdown for this night.", style = KineticType.label, color = c.textFaint)
            Text("Time asleep from ${s.source}", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
        }
        SectionLabel("Last 30 nights", trailing = u.needMin?.let { "Your need ≈ ${hm(it)}" })
        Card(Modifier.fillMaxWidth()) {
            TimeSeriesChart(
                points = u.history.map { SeriesPoint(it.epochDay, it.value?.div(60.0)) },
                color = c.sleep, band = u.needMin?.let { Band(it / 60.0 - 0.03, it / 60.0 + 0.03) },
                label = { p -> LocalDate.ofEpochDay(p.x).format(dayFmt) + " · " + (p.y?.let { hm((it * 60).toInt()) } ?: "no night recorded") },
                bars = true, height = 170.dp,
            )
        }
        SectionLabel("Need and debt")
        Explain(when {
            u.needMin == null -> "Your sleep need appears after ${Baseline.MIN_N} recorded nights."
            else -> "Your need is the median of your last 60 nights, never below 7 hours (v${SleepCalc.VERSION}). This week's debt is ${hm(u.debtMin ?: 0)}, counted only on nights that were recorded."
        })
    }
}

@Composable
fun RecoveryRoute(onBack: () -> Unit, vm: TodayViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    DetailScaffold("Recovery", onBack, c.recovery) {
        val u = ui as? TodayUi.Ready ?: run {
            Text(if (ui is TodayUi.Loading) "Working out today's recovery…" else "No recovery data yet. It needs a synced night of sleep and vitals.",
                style = KineticType.label, color = c.textDim)
            return@DetailScaffold
        }
        val r = u.facts.recovery
        Column(Modifier.fillMaxWidth().reveal(1), horizontalAlignment = Alignment.CenterHorizontally) {
            RecoveryGauge(r, size = 200.dp)
            Text(when (r) { is RecoveryResult.Score -> Recovery.band(r.value).replaceFirstChar(Char::uppercase); is RecoveryResult.Building -> "Learning your baseline" },
                style = KineticType.bodyStrong, color = c.text)
        }
        SectionLabel("What moved it", trailing = "vs your usual")
        Card(Modifier.fillMaxWidth().reveal(2)) {
            Column {
                when (r) {
                    is RecoveryResult.Score -> {
                        r.parts.forEach { p ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                                Text(p.label, style = KineticType.label, color = c.text, modifier = Modifier.width(96.dp))
                                ZBar(p.signedZ, c.recovery, Modifier.weight(1f).height(18.dp))
                                Text(if (p.signedZ >= 0) "better" else "worse", style = KineticType.micro, color = if (p.signedZ >= 0) c.ok else c.bad,
                                    textAlign = TextAlign.End, modifier = Modifier.width(56.dp))
                            }
                        }
                        if (r.missing.isNotEmpty()) Text("Not used today: ${r.missing.joinToString()}", style = KineticType.micro, color = c.warn, modifier = Modifier.padding(top = Space.s))
                    }
                    is RecoveryResult.Building -> r.progress.forEach { (k, n) ->
                        Row(Modifier.padding(vertical = 6.dp)) {
                            Text(Metrics.byKey(k)?.label ?: k, style = KineticType.label, color = c.text, modifier = Modifier.weight(1f))
                            Text("$n of ${Baseline.MIN_N} days", style = KineticType.label, color = c.textDim)
                        }
                    }
                }
            }
        }
        SectionLabel("How it's calculated")
        Explain(
            "Each input is compared with your own last 60 days: how many robust standard deviations today sits from your median " +
                "(HRV on a log scale). Lower is treated as better for resting heart rate, breathing rate and skin temperature. " +
                "Each comparison is capped at ±3, weighted (HRV 1.5, resting HR 1.25, sleep 1.0, breathing 0.75, temperature 0.75) " +
                "and averaged, then mapped onto 0–100 so that 50 means a typical day for you. It needs at least two inputs with " +
                "${Baseline.MIN_N} days of history. Recovery v${Recovery.VERSION}, my own heuristic; the HRV approach follows Plews et al., 2012. " +
                "It describes your data, it is not a medical measure."
        )
    }
}

@Composable
fun TimelineRoute(onSleep: () -> Unit, onActivity: (String) -> Unit = {}, vm: TimelineViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    val u = ui ?: return LoadingState("Loading your day…")
    Ambient(c.sleep) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
            Spacer(Modifier.height(Space.xl))
            dev.kinetic.designsystem.Eyebrow("Hour by hour", Modifier.reveal(0))
            Spacer(Modifier.height(6.dp))
            Text("Timeline", style = KineticType.title, color = c.text, modifier = Modifier.semantics { heading() }.reveal(0))
            Spacer(Modifier.height(Space.m))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.reveal(1)) {
                RoundButton("‹", "Previous day", { vm.shift(-1) })
                Text(u.date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), style = KineticType.bodyStrong, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                RoundButton("›", "Next day", { vm.shift(1) }, enabled = u.date.isBefore(LocalDate.now()))
            }
            Spacer(Modifier.height(Space.l))
            Card(Modifier.fillMaxWidth().reveal(2)) { Column { DayTraceView(u.spans, u.hr, u.startMs, u.nowMs, laneHeight = 24.dp) } }
            SectionLabel("Moments", trailing = "${u.spans.size}")
            if (u.spans.isEmpty()) Text("Nothing recorded this day.", style = KineticType.label, color = c.textFaint)
            u.spans.forEachIndexed { i, s ->
                Card(Modifier.fillMaxWidth().padding(bottom = Space.s).reveal(3 + i), onClick = when (s.lane) { Lane.SLEEP -> onSleep; Lane.ACTIVITY, Lane.RIDE -> ({ onActivity(s.id) }); else -> null }, padding = Space.m, shape = Radius.tile) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(Radius.pill).background(c.of(s.lane)))
                        Column(Modifier.weight(1f).padding(start = Space.m)) {
                            Text(s.label, style = KineticType.bodyStrong, color = c.text)
                            Text(Instant.ofEpochMilli(s.startMs).atZone(java.time.ZoneId.systemDefault()).toLocalTime().toString().take(5) + (if (s.auto) " · detected automatically" else " · logged"),
                                style = KineticType.micro, color = c.textDim)
                        }
                        Text(hm(s.minutes), style = KineticType.label, color = c.text)
                    }
                }
            }
            if (u.hr.isNotEmpty()) {
                SectionLabel("Heart rate")
                Text("Range ${u.hr.minOf { it.second }.toInt()}–${u.hr.maxOf { it.second }.toInt()} bpm across ${u.hr.size} readings", style = KineticType.body, color = c.textDim)
            }
            Spacer(Modifier.height(96.dp))
        }
    }
}
