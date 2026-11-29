package dev.kinetic.feature.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType

/**
 * Direction C, "TRACE": the day is a distributed trace. A calm hero gauge with one restrained glow, then a
 * waterfall of spans (sleep, rides, meetings, badminton, meals) on a shared 24 h axis with a "now" cursor.
 */
@Composable
fun DirectionTrace(d: SampleDay) {
    val c = Kinetic.colors
    val nowMin = 9 * 60 + 40
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(d.date, style = KineticType.title, color = c.text, modifier = Modifier.weight(1f))
            SampleTag()
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
                ArcGauge(d.recovery, c.recovery, Modifier.size(150.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${d.recovery}", style = KineticType.figureLarge.copy(fontSize = 44.sp), color = c.text)
                    Text("RECOVERY", style = KineticType.label, color = c.recovery)
                }
            }
            Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Kv("sleep", hm(d.sleepMin), c.sleep)
                Kv("debt", hm(d.sleepNeedMin - d.sleepMin), c.sleep)
                Kv("load 7:28", "%.2f".format(d.load7v28), c.strain)
                Kv("hrv", "38 ms  −1.1σ", c.recovery)
            }
        }
        Text(d.brief, color = c.text, fontSize = 15.sp, lineHeight = 21.sp)
        Text("TRACE · 00:00 → 24:00", style = KineticType.label, color = c.textDim)
        Axis()
        d.spans.forEach { s -> SpanRow(s, nowMin) }
        Row { Text("● auto-detected   ", style = KineticType.figure, color = c.textDim); Text("now 09:40", style = KineticType.figure, color = c.text) }
        d.incident?.let {
            Row(Modifier.fillMaxWidth().background(c.surface).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(c.bad))
                Text("  $it", style = KineticType.figure, color = c.text)
            }
        }
    }
}

@Composable
private fun Kv(k: String, v: String, color: androidx.compose.ui.graphics.Color) {
    val c = Kinetic.colors
    Column {
        Text(k.uppercase(), style = KineticType.label, color = color)
        Text(v, style = KineticType.figure.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = c.text)
    }
}

@Composable
private fun Axis() {
    val c = Kinetic.colors
    Row(Modifier.fillMaxWidth().padding(start = 84.dp)) {
        listOf("00", "06", "12", "18", "24").forEachIndexed { i, t ->
            Text(t, style = KineticType.figure.copy(fontSize = 10.sp), color = c.textDim, modifier = if (i < 4) Modifier.weight(1f) else Modifier)
        }
    }
}

@Composable
private fun SpanRow(s: Span, nowMin: Int) {
    val c = Kinetic.colors
    val col = c.of(s.kind).let { if (s.kind == Domain.NEUTRAL) c.text.copy(alpha = 0.55f) else it }
    val line = c.line
    val future = s.startMin > nowMin
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text((if (s.auto) "● " else "  ") + s.label, style = KineticType.figure.copy(fontSize = 12.sp), color = if (future) c.textDim else c.text, modifier = Modifier.width(84.dp))
        Canvas(Modifier.weight(1f).height(16.dp)) {
            val day = 1440f
            for (h in 0..4) drawLine(line, Offset(size.width * h / 4f, 0f), Offset(size.width * h / 4f, size.height), 0.5.dp.toPx())
            val a = (s.startMin.coerceAtLeast(0) / day) * size.width
            val b = (s.endMin.coerceAtMost(1440) / day) * size.width
            val fill = if (future) col.copy(alpha = 0.25f) else col
            drawRoundRect(fill, Offset(a, size.height * 0.2f), Size((b - a).coerceAtLeast(3f), size.height * 0.6f), CornerRadius(2.dp.toPx()))
            val nx = nowMin / day * size.width
            drawLine(c.text, Offset(nx, 0f), Offset(nx, size.height), 1.dp.toPx())
        }
        Text(" ${(s.endMin - s.startMin) / 60}h${"%02d".format((s.endMin - s.startMin) % 60)}", style = KineticType.figure.copy(fontSize = 11.sp), color = c.textDim)
    }
}
