package dev.kinetic.feature.explore

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kinetic.analytics.Confidence
import dev.kinetic.analytics.ExploreResult
import dev.kinetic.analytics.FGroup
import dev.kinetic.analytics.Feature
import dev.kinetic.analytics.Insight
import dev.kinetic.analytics.Load
import dev.kinetic.analytics.Phase
import dev.kinetic.analytics.Relationship
import dev.kinetic.analytics.Weekday
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Chip
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Segmented
import dev.kinetic.designsystem.SelectChip
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.Sparkline
import dev.kinetic.designsystem.Tone
import dev.kinetic.designsystem.pressable
import dev.kinetic.designsystem.reveal
import dev.kinetic.feature.today.Ambient
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val dFmt = DateTimeFormatter.ofPattern("d MMM")
private fun day(d: Long) = LocalDate.ofEpochDay(d).format(dFmt)

data class ExploreNav(val relation: (x: String, y: String, lag: Int) -> Unit)

@Composable
fun ExploreRoute(nav: ExploreNav, vm: ExploreViewModel = hiltViewModel()) {
    val r by vm.result.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    Ambient(c.sleep) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
            Spacer(Modifier.height(Space.xl))
            dev.kinetic.designsystem.Eyebrow("Patterns in your data", Modifier.reveal(0))
            Spacer(Modifier.height(6.dp))
            Text("Explore", style = KineticType.title, color = c.text, modifier = Modifier.semantics { heading() }.reveal(0))
            Text(r?.let { "${it.matrix.n} days · ${it.matrix.features.size} signals · ${it.relations.size} relationships tested" } ?: "Analysing your data…",
                style = KineticType.label, color = c.textDim, modifier = Modifier.reveal(0))
            Spacer(Modifier.height(Space.l))
            Segmented(listOf("Insights", "Links", "Trends", "Tests", "Records"), tab, { vm.tab.value = it }, Modifier.fillMaxWidth().reveal(1))
            val res = r
            if (res == null) {
                Spacer(Modifier.height(Space.xxl))
                Text("Crunching up to ${dev.kinetic.local.ExploreRepository.DAYS} days of data on the phone…", style = KineticType.body, color = c.textDim)
            } else when (tab) {
                0 -> InsightsTab(res, nav, vm)
                1 -> LinksTab(res, nav, vm)
                2 -> TrendsTab(res, vm)
                3 -> ExperimentsTab(res, vm)
                else -> RecordsTab(res)
            }
            Spacer(Modifier.height(110.dp))
        }
    }
}

// ---------------- Insights ----------------

@Composable
private fun InsightsTab(r: ExploreResult, nav: ExploreNav, vm: ExploreViewModel) {
    val c = Kinetic.colors
    SectionLabel("Today", trailing = "at most 3 a day")
    if (r.insights.isEmpty()) Text("Nothing stands out today. That's a valid answer.", style = KineticType.body, color = c.textDim)
    r.insights.forEach { InsightCard(it, vm) }

    SectionLabel("Strongest links", trailing = "${r.findings.size} clear")
    if (r.findings.isEmpty()) Card(Modifier.fillMaxWidth()) {
        Text("No clear link yet. A finding has to hold after removing weekday patterns and slow trends, show up in both halves of your history, and have an effect range that doesn't cross zero. That needs at least ${dev.kinetic.analytics.Relations.MIN_N} days of overlap. Log tags to give it more to work with.",
            style = KineticType.body, color = c.textDim)
    }
    r.findings.forEach { f -> FindingCard(f) { nav.relation(f.x.key, f.y.key, f.lag) } }

    val tags = r.relations.filter { it.x.binary && it.lag == 1 && it.y.phase == Phase.MORNING }.groupBy { it.x.key }
    if (tags.isNotEmpty()) {
        SectionLabel("Tags, the morning after")
        tags.forEach { (_, rs) -> TagCard(rs, nav) }
    }

    SectionLabel("Training load", trailing = "TRIMP · 7 vs 28 days")
    Card(Modifier.fillMaxWidth()) {
        Column {
            val a = r.acwr
            Row(verticalAlignment = Alignment.Bottom) {
                Text(a?.ratio?.let { "%.2f".format(it) } ?: "—", style = KineticType.hero, color = c.text)
                Text("  " + Load.ratioBand(a?.ratio), style = KineticType.bodyStrong, color = if ((a?.ratio ?: 1.0) > 1.5) c.warn else c.textDim, modifier = Modifier.padding(bottom = 8.dp))
            }
            a?.let { Text("7-day ${"%.0f".format(it.acute)} vs 28-day ${"%.0f".format(it.chronic)} per day", style = KineticType.label, color = c.textDim) }
                ?: Text("Needs 21 days with heart-rate-measured activity or rest days.", style = KineticType.label, color = c.textFaint)
            Spacer(Modifier.height(Space.m))
            LoadChart(r.load)
            Text("Bars: daily load (Banister TRIMP). Bright line: 7-day average. Dim line: 28-day.", style = KineticType.micro, color = c.textFaint)
        }
    }

    SectionLabel("Sleep regularity")
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        MiniStat("Regularity", r.sri?.let { "${it.first}" }, r.sri?.let { "SRI · ${it.second} day pairs" } ?: "needs 5 night pairs", Modifier.weight(1f))
        MiniStat("Social jetlag", r.jetlagMin?.let { "${it.toInt()} min" }, "weekend vs weekday", Modifier.weight(1f))
    }
    Spacer(Modifier.height(Space.s))
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        MiniStat("Bedtime spread", r.bedSdMin?.let { "± ${it.toInt()} min" }, "last 4 weeks", Modifier.weight(1f))
        MiniStat("Wake spread", r.wakeSdMin?.let { "± ${it.toInt()} min" }, "last 4 weeks", Modifier.weight(1f))
    }
}

@Composable
private fun InsightCard(i: Insight, vm: ExploreViewModel) {
    val c = Kinetic.colors
    Card(Modifier.fillMaxWidth().padding(bottom = Space.s), tint = if (i.type == dev.kinetic.analytics.InsightType.DRIFT) c.warn else c.sleep) {
        Column {
            Text(i.type.label, style = KineticType.micro, color = c.textDim)
            Text(i.title, style = KineticType.headline, color = c.text, modifier = Modifier.padding(top = 2.dp))
            Text(i.body, style = KineticType.body, color = c.text, modifier = Modifier.padding(top = Space.s))
            Text("Compared with ${i.comparedWith} · ${i.confidence}", style = KineticType.micro, color = c.textDim, modifier = Modifier.padding(top = Space.s))
            i.action?.let { Text(it, style = KineticType.label, color = c.text, modifier = Modifier.padding(top = Space.s)) }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.l), modifier = Modifier.padding(top = Space.s)) {
                Text("Dismiss", style = KineticType.label, color = c.textDim, modifier = Modifier.pressable({ vm.dismiss(i.id) }, "Dismiss").padding(vertical = 6.dp))
                Text("Mute this type", style = KineticType.label, color = c.textDim, modifier = Modifier.pressable({ vm.mute(i.type) }, "Mute ${i.type.label}").padding(vertical = 6.dp))
            }
        }
    }
}

@Composable
fun FindingCard(f: Relationship, onClick: () -> Unit) {
    val c = Kinetic.colors
    val good = when (f.goodness) { 1 -> c.accent; -1 -> c.bad; else -> c.textDim }
    Card(Modifier.fillMaxWidth().padding(bottom = Space.s), onClick = onClick, label = "Open ${f.x.label} and ${f.y.label}") {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${f.x.label} → ${f.y.label}", style = KineticType.bodyStrong, color = c.text, modifier = Modifier.weight(1f))
                Chip(f.confidence.label, if (f.confidence == Confidence.SOLID) Tone.OK else Tone.WARN)
            }
            // The effect in the outcome's own units, with its range: the headline of the card.
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = Space.s)) {
                Text(f.effectText().substringBefore(" ("), style = KineticType.figureLarge, color = good)
                f.effectText().substringAfter(" (", "").takeIf { it.isNotEmpty() }?.let {
                    Text("  range " + it.removeSuffix(")"), style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(bottom = 5.dp))
                }
            }
            Text(f.sentence(), style = KineticType.body, color = c.textDim, modifier = Modifier.padding(top = Space.xs))
            Spacer(Modifier.height(Space.m))
            CompareBars(f.y, f.lowY, f.highY, if (f.x.binary) "Without" else "Low ${f.x.label.lowercase()}", if (f.x.binary) "With" else "High", good)
            Text("ρ ${"%.2f".format(f.rho)} · ${f.strength.label.lowercase()} · ${f.n} days · ${lagText(f)}" +
                (if (f.replicated == true) " · held in both halves" else "") + (if (f.detrended) " · trend-removed" else "") +
                (if (f.adjustedForWeekday) " · weekday-adjusted" else if (f.weekdayBound) " · tied to weekday" else ""),
                style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
        }
    }
}

fun lagText(f: Relationship) = when (f.lag) { 0 -> "same day"; 1 -> "next day"; else -> "${f.lag} days later" }

@Composable
fun CompareBars(y: Feature, low: Double, high: Double, lowLabel: String, highLabel: String, color: Color) {
    val c = Kinetic.colors
    val clock = y.unit == "clock"
    val lo = if (clock) 0.0 else minOf(low, high, 0.0); val hi = maxOf(low, high).let { if (it == lo) lo + 1 else it }
    listOf(Triple(lowLabel, low, c.textDim), Triple(highLabel, high, color)).forEach { (label, v, col) ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
            Text(label, style = KineticType.micro, color = c.textDim, modifier = Modifier.width(96.dp), maxLines = 1)
            Box(Modifier.weight(1f).height(10.dp).clip(Radius.pill).background(c.surfaceHigh)) {
                val frac = if (clock) 0.5f + ((v - (low + high) / 2) / (abs(high - low).coerceAtLeast(1.0) * 2)).toFloat() else ((v - lo) / (hi - lo)).toFloat()
                Box(Modifier.fillMaxWidth(frac.coerceIn(0.04f, 1f)).height(10.dp).clip(Radius.pill).background(col))
            }
            Text(y.fmt(v), style = KineticType.micro, color = c.text, textAlign = TextAlign.End, modifier = Modifier.width(84.dp))
        }
    }
}

@Composable
private fun TagCard(rs: List<Relationship>, nav: ExploreNav) {
    val c = Kinetic.colors
    val tag = rs.first().x
    val shown = rs.filter { it.y.key in setOf("recovery", "hrv", "rhr", "sleep_min", "deep_min", "sleep_eff") }.sortedByDescending { abs(it.rho) }
    Card(Modifier.fillMaxWidth().padding(bottom = Space.s)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tag.label, style = KineticType.bodyStrong, color = c.text, modifier = Modifier.weight(1f))
                Text("${shown.firstOrNull()?.nHigh ?: 0} tagged days", style = KineticType.micro, color = c.textDim)
            }
            Spacer(Modifier.height(Space.s))
            shown.forEach { r ->
                val d = r.diff
                val col = when { r.confidence == Confidence.UNCLEAR -> c.textFaint; r.goodness > 0 -> c.ok; r.goodness < 0 -> c.bad; else -> c.textDim }
                Row(Modifier.fillMaxWidth().pressable({ nav.relation(r.x.key, r.y.key, r.lag) }, "Open ${r.y.label}").padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(r.y.label, style = KineticType.label, color = c.text, modifier = Modifier.weight(1f))
                    Text((if (d >= 0) "+" else "−") + r.y.fmt(abs(d)).removePrefix("-"), style = KineticType.label, color = col)
                    Text(if (r.confidence == Confidence.UNCLEAR) "  unclear" else "  " + r.confidence.label.lowercase(), style = KineticType.micro, color = c.textFaint, modifier = Modifier.width(80.dp), textAlign = TextAlign.End)
                }
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String?, sub: String, modifier: Modifier) {
    val c = Kinetic.colors
    Card(modifier, padding = Space.m, shape = Radius.tile) {
        Column {
            Text(label, style = KineticType.micro, color = c.textDim)
            Text(value ?: "—", style = KineticType.headline.copy(fontFeatureSettings = "tnum"), color = if (value == null) c.textFaint else c.text, modifier = Modifier.padding(vertical = 2.dp))
            Text(sub, style = KineticType.micro, color = c.textFaint)
        }
    }
}

// ---------------- Links ----------------

private val outcomes = listOf("recovery", "hrv", "rhr", "sleep_min", "deep_min", "rem_min", "sleep_eff", "bedtime", "steps", "load")

@Composable
private fun LinksTab(r: ExploreResult, nav: ExploreNav, vm: ExploreViewModel) {
    val c = Kinetic.colors
    val outcome by vm.outcome.collectAsStateWithLifecycle()
    val m = r.matrix
    SectionLabel("What moves…")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        outcomes.mapNotNull { m.feature(it) }.forEach { f -> SelectChip(f.label, f.key == outcome, { vm.outcome.value = f.key }, color = c.sleep) }
    }
    Spacer(Modifier.height(Space.m))
    val target = m.feature(outcome)
    val rows = r.relations.filter { it.y.key == outcome || (it.x.key == outcome && it.lag == 0) }
        .groupBy { if (it.y.key == outcome) it.x.key else it.y.key }.values.map { g -> g.maxBy { abs(it.rho) } }
        .sortedByDescending { abs(it.rho) }
    Card(Modifier.fillMaxWidth()) {
        Column {
            if (target == null || rows.isEmpty()) Text("Not enough overlapping days for this one yet.", style = KineticType.body, color = c.textDim)
            rows.take(16).forEach { rel ->
                val other = if (rel.y.key == outcome) rel.x else rel.y
                val clear = rel.confidence != Confidence.UNCLEAR
                Row(Modifier.fillMaxWidth().pressable({ nav.relation(rel.x.key, rel.y.key, rel.lag) }, "Open ${other.label}").padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(116.dp)) {
                        Text(other.label, style = KineticType.label, color = if (clear) c.text else c.textDim, maxLines = 1)
                        Text(lagText(rel), style = KineticType.micro, color = c.textFaint)
                    }
                    val col = rhoColor(rel.rho, clear)
                    Canvas(Modifier.weight(1f).height(14.dp)) {
                        val mid = size.width / 2
                        drawLine(c.lineStrong, Offset(mid, 0f), Offset(mid, size.height), 1f)
                        val w = (abs(rel.rho) * mid).toFloat().coerceAtLeast(2f)
                        drawRoundRect(col, Offset(if (rel.rho >= 0) mid else mid - w, 2f), Size(w, size.height - 4), CornerRadius(size.height / 2))
                    }
                    Text("%+.2f".format(rel.rho), style = KineticType.micro, color = if (clear) c.text else c.textFaint, textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
                }
            }
            Text("Bars show Spearman ρ, best lag. Faded = not clear after correcting for ${r.relations.size} tests.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
        }
    }

    SectionLabel("Overview", trailing = "same or next day")
    Heatmap(r, nav)
    Text("Each square is the strongest same/next-day link between two signals. Tap one to open it.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
    SectionLabel("Correlation is not causation")
    Text("These are patterns in your own data. Something else can drive both sides (a busy week, an illness). Values are adjusted for weekday before testing, and q-values control the false-discovery rate across every pair tested.",
        style = KineticType.body, color = c.textDim)
}

@Composable
private fun Heatmap(r: ExploreResult, nav: ExploreNav) {
    val c = Kinetic.colors
    val close = r.relations.filter { it.lag <= 1 }
    val best = close.groupBy { setOf(it.x.key, it.y.key) }.mapValues { (_, g) -> g.maxBy { abs(it.rho) } }
    val keys = best.values.flatMap { listOf(it.x.key, it.y.key) }.groupingBy { it }.eachCount()
        .let { counts -> r.matrix.features.filter { !it.binary && it.key in counts }.sortedByDescending { f -> best.values.filter { it.x.key == f.key || it.y.key == f.key }.sumOf { abs(it.rho) } }.take(12) }
    if (keys.size < 3) { Text("Not enough data for an overview yet.", style = KineticType.body, color = c.textDim); return }
    val n = keys.size
    val cells = keys.map { a -> keys.map { b -> if (a.key == b.key) null else best[setOf(a.key, b.key)] } }
    val colors = cells.map { row -> row.map { rel -> rel?.let { rhoColor(it.rho, it.confidence != Confidence.UNCLEAR) } } }
    Card(Modifier.fillMaxWidth(), padding = Space.m) {
        Row {
            Column(Modifier.width(92.dp)) {
                keys.forEach { f -> Box(Modifier.fillMaxWidth().aspectRatio(92f / 22f).height(22.dp), contentAlignment = Alignment.CenterStart) { Text(f.label, style = KineticType.micro, color = c.textDim, maxLines = 1) } }
            }
            Canvas(Modifier.weight(1f).aspectRatio(1f).semantics { contentDescription = "Correlation heatmap of $n signals" }.pointerInput(keys) {
                detectTapGestures { o ->
                    val i = (o.y / size.height * n).toInt().coerceIn(0, n - 1); val j = (o.x / size.width * n).toInt().coerceIn(0, n - 1)
                    cells[i][j]?.let { nav.relation(it.x.key, it.y.key, it.lag) }
                }
            }) {
                val s = size.width / n; val gap = s * 0.1f
                for (i in 0 until n) for (j in 0 until n) {
                    val col = colors[i][j] ?: c.surfaceHigh.copy(alpha = 0.4f)
                    drawRoundRect(col, Offset(j * s + gap / 2, i * s + gap / 2), Size(s - gap, s - gap), CornerRadius(s * 0.25f))
                }
            }
        }
    }
}

// ---------------- Trends ----------------

@Composable
private fun TrendsTab(r: ExploreResult, vm: ExploreViewModel) {
    val c = Kinetic.colors
    val m = r.matrix
    if (r.changePoints.isNotEmpty()) {
        SectionLabel("Shifts", trailing = "detected change points")
        r.changePoints.forEach { cp ->
            val f = m.feature(cp.key) ?: return@forEach
            Card(Modifier.fillMaxWidth().padding(bottom = Space.s), padding = Space.m, shape = Radius.tile) {
                Column {
                    Text("${f.label} ${if (cp.after > cp.before) "up" else "down"} since ${day(cp.atDay)}", style = KineticType.bodyStrong, color = c.text)
                    Text("${f.fmt(cp.before)} (${cp.nBefore} days) → ${f.fmt(cp.after)} (${cp.nAfter} days) · p ${"%.3f".format(cp.p)}", style = KineticType.label, color = c.textDim)
                }
            }
        }
    }
    SectionLabel("Last 30 days vs the 30 before")
    Card(Modifier.fillMaxWidth()) {
        Column {
            r.periods.sortedByDescending { abs(it.pct ?: 0.0) }.forEach { p ->
                val f = m.feature(p.key) ?: return@forEach
                val up = p.recent > p.previous
                val clear = p.p < 0.05
                val col = when { !clear -> c.textDim; f.higherIsBetter == 0 -> c.sleep; (up && f.higherIsBetter > 0) || (!up && f.higherIsBetter < 0) -> c.ok; else -> c.bad }
                Row(Modifier.fillMaxWidth().pressable({ vm.trendKey.value = p.key }, "Show ${f.label}").padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(f.label, style = KineticType.label, color = c.text, modifier = Modifier.width(112.dp), maxLines = 1)
                    Sparkline(m.col(p.key)!!.takeLast(60), if (clear) col else c.textFaint, Modifier.weight(1f).height(26.dp))
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(92.dp)) {
                        Text(f.fmt(p.recent), style = KineticType.label, color = c.text)
                        Text(if (f.unit == "clock") "${if (up) "+" else "−"}${abs(p.recent - p.previous).toInt()} min" else p.pct?.let { "%+.0f%%".format(it) } ?: "", style = KineticType.micro, color = col)
                    }
                }
            }
            Text("Coloured when the change is clear (Welch t-test p < 0.05).", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
        }
    }
    val key by vm.trendKey.collectAsStateWithLifecycle()
    val f = m.feature(key) ?: m.features.firstOrNull { !it.binary }
    if (f != null) {
        val prof = Weekday.profile(m.days, m.col(f.key)!!)
        SectionLabel("${f.label} by weekday", trailing = "tap a row above")
        Card(Modifier.fillMaxWidth()) {
            Column {
                WeekdayBars(prof.map { it.first }, c.sleep)
                Row(Modifier.fillMaxWidth()) {
                    listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { i, d ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(d, style = KineticType.micro, color = c.textDim)
                            Text(prof[i].first?.let { f.fmt(it).substringBefore(' ') } ?: "—", style = KineticType.micro, color = c.textFaint, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

// ---------------- Records ----------------

@Composable
private fun RecordsTab(r: ExploreResult) {
    val c = Kinetic.colors
    SectionLabel("Personal records", trailing = "last ${r.matrix.n} days")
    if (r.records.isEmpty()) Text("Records appear once a signal has 14 days of data.", style = KineticType.body, color = c.textDim)
    r.records.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(bottom = Space.s)) {
            row.forEach { rec ->
                Card(Modifier.weight(1f), padding = Space.m, shape = Radius.tile, tint = c.food) {
                    Column {
                        Text(rec.title, style = KineticType.micro, color = c.textDim, maxLines = 2)
                        Text(rec.value, style = KineticType.headline.copy(fontFeatureSettings = "tnum"), color = c.text, modifier = Modifier.padding(vertical = 2.dp))
                        Text(day(rec.day), style = KineticType.micro, color = c.textFaint)
                    }
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    SectionLabel("Signals", trailing = "${r.matrix.features.size}")
    FGroup.entries.forEach { g ->
        val fs = r.matrix.features.filter { it.group == g }
        if (fs.isNotEmpty()) Text("${g.label}: " + fs.joinToString { f -> "${f.label} (${r.matrix.col(f.key)!!.count { it != null }})" }, style = KineticType.micro, color = c.textDim, modifier = Modifier.padding(bottom = 6.dp))
    }
    Text("Numbers in brackets: days with a value. Missing days stay missing; they are never filled with zero.", style = KineticType.micro, color = c.textFaint)
}
