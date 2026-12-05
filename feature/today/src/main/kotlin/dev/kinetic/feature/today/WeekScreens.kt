package dev.kinetic.feature.today

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kinetic.analytics.DayKind
import dev.kinetic.analytics.FitnessPlan
import dev.kinetic.analytics.Goal
import dev.kinetic.analytics.Goals
import dev.kinetic.analytics.PlanStatus
import dev.kinetic.analytics.WeekGoals
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.reveal
import java.time.format.TextStyle
import java.util.Locale

@Composable
private fun goalColor(key: String): Color = Kinetic.colors.let { c ->
    when (key) { "zone" -> c.strain; "exdays" -> c.accent; "steps" -> c.recovery; "sleep" -> c.sleep; else -> c.heart }
}

/** A progress ring that fills on first show; past 100 % it laps itself in a brighter stroke. */
@Composable
fun GoalRing(fraction: Double, color: Color, size: Dp, stroke: Dp, modifier: Modifier = Modifier, label: String = "") {
    val c = Kinetic.colors
    val reduced = Kinetic.reducedMotion
    val p = remember { Animatable(if (reduced) fraction.toFloat() else 0f) }
    LaunchedEffect(fraction) { p.animateTo(fraction.toFloat().coerceAtMost(2f), tween(900)) }
    Canvas(modifier.size(size).semantics { contentDescription = label }) {
        val sw = stroke.toPx(); val d = this.size.minDimension - sw
        val tl = Offset(sw / 2, sw / 2); val sz = Size(d, d)
        drawArc(c.text.copy(alpha = 0.07f), 0f, 360f, false, tl, sz, style = Stroke(sw))
        val v = p.value
        drawArc(color, -90f, 360f * v.coerceAtMost(1f), false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        if (v > 1f) drawArc(Color.White.copy(alpha = 0.55f), -90f, 360f * (v - 1f), false, tl, sz, style = Stroke(sw * 0.45f, cap = StrokeCap.Round))
    }
}

/** Today's card: the week's overall percentage, each goal as a small ring, and one line on what to do next. */
@Composable
fun WeekGoalsCard(w: WeekGoals, date: java.time.LocalDate, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    Card(modifier.fillMaxWidth(), onClick = onOpen, label = "Weekly goals, ${w.weekPct} percent") {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    GoalRing(w.weekPct / 100.0, c.accent, 76.dp, 8.dp)
                    Text("${w.weekPct}%", style = KineticType.headline, color = c.text)
                }
                Spacer(Modifier.width(Space.l))
                Column(Modifier.weight(1f)) {
                    Text("This week", style = KineticType.bodyStrong, color = c.text)
                    val ahead = w.weekPct / 100.0 >= w.paceFraction
                    Text(if (ahead) "On pace for your goals" else "A little behind the week's pace", style = KineticType.label, color = if (ahead) c.recovery else c.textDim)
                    Goals.nudge(w, date)?.let {
                        Text(it, style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
            Spacer(Modifier.height(Space.m))
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                w.goals.forEach { g ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        Box(contentAlignment = Alignment.Center) {
                            GoalRing(g.value / g.target, goalColor(g.key), 44.dp, 5.dp, label = "${g.label} ${g.pct} percent")
                            Text("${g.pct}", style = KineticType.micro, color = c.text)
                        }
                        Text(shortLabel(g), style = KineticType.micro, color = c.textFaint, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

private fun shortLabel(g: Goal) = when (g.key) { "zone" -> "Zone min"; "exdays" -> "Ex. days"; "steps" -> "Steps"; "sleep" -> "Sleep"; else -> "Active h" }

private fun valueText(g: Goal): String = when (g.key) {
    "steps" -> "%,d of %,d".format(g.value.toLong(), g.target.toLong())
    "zone" -> "${g.value.toInt()} of ${g.target.toInt()} min"
    "hours" -> "${g.value.toInt()} of ${g.target.toInt()} hours (9–6)"
    else -> "${g.value.toInt()} of ${g.target.toInt()}"
}

/** Weekly goals in full and this week's training plan. */
@Composable
fun WeekRoute(onBack: () -> Unit, vm: TodayViewModel = hiltViewModel()) {
    val c = Kinetic.colors
    val ui by vm.ui.collectAsStateWithLifecycle()
    val u = ui as? TodayUi.Ready
    DetailScaffold("Your week", onBack, c.accent, eyebrow = "Goals and plan") {
        val w = u?.goals
        if (u == null || w == null) { Text("Adding up your week…", style = KineticType.label, color = c.textDim); return@DetailScaffold }
        Box(Modifier.fillMaxWidth().reveal(0), contentAlignment = Alignment.Center) {
            GoalRing(w.weekPct / 100.0, c.accent, 168.dp, 14.dp, label = "Week ${w.weekPct} percent")
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${w.weekPct}%", style = KineticType.figureLarge, color = c.text)
                Text("of this week's goals", style = KineticType.micro, color = c.textDim)
            }
        }
        Spacer(Modifier.height(Space.l))
        w.goals.forEachIndexed { i, g ->
            Card(Modifier.fillMaxWidth().padding(bottom = Space.s).reveal(1 + i), padding = Space.m) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center) {
                        GoalRing(g.value / g.target, goalColor(g.key), 52.dp, 6.dp)
                        Text("${g.pct}%", style = KineticType.micro, color = c.text)
                    }
                    Spacer(Modifier.width(Space.m))
                    Column(Modifier.weight(1f)) {
                        Text(g.label, style = KineticType.bodyStrong, color = c.text)
                        Text(valueText(g), style = KineticType.label, color = c.textDim)
                    }
                    if (g.met) Text("Met", style = KineticType.micro, color = c.recovery)
                }
            }
        }
        Text("The week runs Monday to Sunday. The overall figure averages the weekly goals, each counted up to 100 %, so going over on one doesn't hide another.",
            style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(bottom = Space.m))
        u.fitness?.let { PlanSection(it) }
    }
}

@Composable
private fun PlanSection(p: FitnessPlan) {
    val c = Kinetic.colors
    SectionLabel("Training plan", trailing = "${p.doneZoneMin} of ${p.targetZoneMin} zone min")
    Card(Modifier.fillMaxWidth().padding(bottom = Space.s)) {
        Column {
            Text("This week: ${p.targetZoneMin} zone minutes", style = KineticType.bodyStrong, color = c.text)
            Text(p.targetWhy, style = KineticType.label, color = c.textDim)
            p.note?.let { Text(it, style = KineticType.label, color = c.accentHi, modifier = Modifier.padding(top = Space.s)) }
        }
    }
    p.days.forEach { d ->
        val today = d.status == PlanStatus.TODAY
        Card(Modifier.fillMaxWidth().padding(bottom = Space.s), padding = Space.m, tint = if (today) c.accent else null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(46.dp)) {
                    Text(d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = KineticType.bodyStrong, color = if (today) c.accentHi else c.text)
                    Text("${d.date.dayOfMonth}", style = KineticType.micro, color = c.textFaint)
                }
                Box(Modifier.size(8.dp).clip(CircleShape).background(kindColor(d.kind)))
                Spacer(Modifier.width(Space.s))
                Column(Modifier.weight(1f)) {
                    Text(if (d.kind == DayKind.REST) "Rest" else "${d.kind.label} · ${d.activity}", style = KineticType.label, color = c.text, maxLines = 1)
                    Text(if (today) d.kind.line else statusText(d.status, d.actualZoneMin, d.zoneMin, d.kind), style = KineticType.micro, color = c.textFaint, maxLines = 2)
                }
                if (d.kind != DayKind.REST) Text(
                    if (today) "${d.actualZoneMin ?: 0}/${d.zoneMin}" else "${d.zoneMin} min",
                    style = KineticType.figure, color = if (d.status == PlanStatus.DONE) c.recovery else c.textDim,
                )
            }
        }
    }
    Text("Zone minutes are Google's active zone minutes (vigorous counts double). The plan resets each Monday and adapts as the week goes; it's a guide, not medical advice.",
        style = KineticType.micro, color = c.textFaint)
}

private fun statusText(s: PlanStatus, actual: Int?, planned: Int, k: DayKind): String = when (s) {
    PlanStatus.DONE -> if (k == DayKind.REST) "Rested" else "Done · ${actual ?: 0} zone min"
    PlanStatus.PARTIAL -> "Partly done · ${actual ?: 0} of $planned"
    PlanStatus.MISSED -> "Missed · moved into the days ahead"
    PlanStatus.AHEAD -> k.line
    PlanStatus.TODAY -> k.line
}

@Composable
private fun kindColor(k: DayKind): Color = Kinetic.colors.let { c ->
    when (k) { DayKind.REST -> c.textFaint; DayKind.EASY -> c.recovery; DayKind.MODERATE -> c.accent; DayKind.HARD -> c.strain; DayKind.LONG -> c.sleep }
}
