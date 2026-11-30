package dev.kinetic.feature.today

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.kinetic.analytics.Live
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Eyebrow
import dev.kinetic.designsystem.HrTrace
import dev.kinetic.designsystem.ageText
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.Space
import kotlin.math.roundToInt

/** How a heart rate reads against your own resting and maximum (heart-rate reserve), in words. */
fun hrLabel(bpm: Int, rest: Double?, max: Double?): String? {
    if (rest == null) return null
    if (bpm <= rest + 6) return "At rest"
    return when (Live.zone(bpm, rest, max)) {
        null -> if (bpm < rest + 25) "Light" else null
        0 -> "Light"; 1 -> "Moderate"; 2 -> "Aerobic"; 3 -> "Threshold"; else -> "Peak"
    }
}

/**
 * Heart now: the latest reading Google Health has from your band, its age, how it sits against your resting rate,
 * and the last three hours as a trace. Refreshed every minute while Kinetic is open. Tap for Live.
 */
@Composable
fun HeartNowCard(u: TodayUi.Ready, onLive: () -> Unit, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    val last = u.hr.lastOrNull()
    val age = last?.let { u.nowMs - it.first }
    val fresh = age != null && age < 2 * 3_600_000L
    val bpm = last?.second?.roundToInt()
    val since = u.nowMs - 3 * 3_600_000L
    val recent = u.hr.filter { it.first >= since }
    val today = u.hr.map { it.second }
    Card(modifier.fillMaxWidth(), onClick = onLive, label = "Open live heart rate") {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pulse(active = fresh && (age ?: Long.MAX_VALUE) < 20 * 60_000L)
                Eyebrow("Heart now", Modifier.padding(start = Space.s).weight(1f))
                Text(if (fresh) ageText(age!!) else "No reading in 2 h", style = KineticType.micro, color = c.textFaint)
            }
            Spacer(Modifier.height(Space.m))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(if (fresh) "$bpm" else "—", style = KineticType.hero, color = if (fresh) c.text else c.textFaint)
                Column(Modifier.padding(start = Space.s, bottom = 6.dp)) {
                    Text("bpm", style = KineticType.micro, color = c.textDim)
                    if (fresh) hrLabel(bpm!!, u.rhrBase, u.hrMax)?.let { Text(it, style = KineticType.label, color = c.accent) }
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 6.dp)) {
                    if (today.isNotEmpty()) Text("${today.min().roundToInt()}–${today.max().roundToInt()} today", style = KineticType.micro, color = c.textDim)
                    u.rhrBase?.let { Text("resting ${it.roundToInt()}", style = KineticType.micro, color = c.textFaint) }
                }
            }
            Spacer(Modifier.height(Space.m))
            HrTrace(recent, since, u.nowMs, u.rhrBase, Modifier.fillMaxWidth().height(64.dp))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text("3 h ago", style = KineticType.micro, color = c.textFaint, modifier = Modifier.weight(1f))
                Text("Live over Bluetooth ›", style = KineticType.micro, color = c.textDim)
            }
        }
    }
}

@Composable
private fun Pulse(active: Boolean) {
    val c = Kinetic.colors
    val reduced = Kinetic.reducedMotion
    val t = rememberInfiniteTransition(label = "pulse")
    val k by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Restart), label = "k")
    Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) {
        if (active && !reduced) Box(Modifier.size(14.dp).graphicsLayer { scaleX = 0.4f + k * 0.9f; scaleY = scaleX; alpha = (1 - k) * 0.5f }.clip(Radius.pill).background(c.heart))
        Box(Modifier.size(6.dp).clip(Radius.pill).background(if (active) c.heart else c.textFaint))
    }
}

/** Food in vs energy out today, as two quiet bars. Missing stays missing. */
@Composable
fun EnergyCard(e: Energy?, onMeal: () -> Unit, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    val eaten = e?.eatenKcal; val burned = e?.burnedKcal
    Card(modifier.fillMaxWidth(), onClick = onMeal, label = "Log a meal") {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Energy", Modifier.weight(1f))
                Text(if ((e?.meals ?: 0) == 0) "No meals logged" else "${e!!.meals} meal${if (e.meals == 1) "" else "s"}", style = KineticType.micro, color = c.textFaint)
            }
            Spacer(Modifier.height(Space.m))
            val top = maxOf(eaten ?: 0.0, burned ?: 0.0, 1.0)
            EnergyRow("In", eaten, top, c.accent)
            Spacer(Modifier.height(Space.s))
            EnergyRow("Out", burned, top, c.textDim)
            Spacer(Modifier.height(Space.m))
            Text(
                when {
                    eaten != null && burned != null -> "Balance so far: " + (if (eaten - burned >= 0) "+" else "−") + "%,d kcal".format(kotlin.math.abs((eaten - burned).roundToInt()))
                    burned != null -> "Snap a meal to see your balance ›"
                    else -> "Energy out appears after the next sync"
                },
                style = KineticType.label, color = c.textDim,
            )
        }
    }
}

@Composable
private fun EnergyRow(label: String, v: Double?, top: Double, color: Color) {
    val c = Kinetic.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = KineticType.micro, color = c.textFaint, modifier = Modifier.width(32.dp))
        Box(Modifier.weight(1f).height(6.dp).clip(Radius.pill).background(c.line)) {
            if (v != null) Box(Modifier.fillMaxWidth((v / top).toFloat().coerceIn(0.02f, 1f)).height(6.dp).clip(Radius.pill).background(color))
        }
        Text(v?.let { "%,d".format(it.roundToInt()) } ?: "—", style = KineticType.figure, color = if (v == null) c.textFaint else c.text,
            modifier = Modifier.width(64.dp).padding(start = Space.s), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}
