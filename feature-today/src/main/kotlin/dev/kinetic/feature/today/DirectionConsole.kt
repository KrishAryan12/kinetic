package dev.kinetic.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType

/**
 * Direction B, "CONSOLE": observability density (ClickStack principles). Hairline grid, every tile is a
 * metric with value, delta, 7-day spark and a status glyph. SLO error budgets and incidents up front.
 */
@Composable
fun DirectionConsole(d: SampleDay) {
    val c = Kinetic.colors
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("kinetic://today", style = KineticType.figure, color = c.textDim, modifier = Modifier.weight(1f))
            Text("sync ${d.lastSync}  ", style = KineticType.figure, color = c.ok)
            SampleTag()
        }
        // Header strip: three primaries in one row.
        Row(Modifier.fillMaxWidth().border(1.dp, c.line)) {
            Primary("RECOVERY", "${d.recovery}", "/100", c.recovery, Modifier.weight(1f))
            Primary("SLEEP", hm(d.sleepMin).replace(" h ", ":").replace(" m", ""), "−${(d.sleepNeedMin - d.sleepMin)}m debt", c.sleep, Modifier.weight(1f))
            Primary("ACWR", "%.2f".format(d.load7v28), "7d:28d", c.strain, Modifier.weight(1f))
        }
        d.incident?.let {
            Row(Modifier.fillMaxWidth().border(1.dp, c.bad).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("SEV3 ", style = KineticType.figure, color = c.bad)
                Text(it, style = KineticType.figure, color = c.text, modifier = Modifier.weight(1f))
                Text("›", style = KineticType.figure, color = c.textDim)
            }
        }
        // Metric grid, 2 columns.
        d.metrics.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { MetricTile(it, Modifier.weight(1f)) } }
        }
        Header("SLO · ERROR BUDGET (7 D)")
        d.slos.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                val ok = s.met >= s.target
                Text(if (ok) "✓" else "✗", style = KineticType.figure, color = if (ok) c.ok else c.bad, modifier = Modifier.width(16.dp))
                Text(s.name, style = KineticType.figure, color = c.text, modifier = Modifier.width(132.dp))
                Row(Modifier.weight(1f).height(10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(s.of) { i -> Box(Modifier.weight(1f).height(10.dp).background(if (i < s.met) (if (ok) c.ok else c.warn) else c.line)) }
                }
                Text(" ${s.met}/${s.of}", style = KineticType.figure, color = c.textDim)
            }
        }
        Header("UPCOMING")
        d.events.forEach { e ->
            Row(Modifier.padding(vertical = 2.dp)) {
                Text(e.time, style = KineticType.figure, color = c.textDim, modifier = Modifier.width(52.dp))
                Text(e.title, style = KineticType.figure, color = c.text, modifier = Modifier.weight(1f))
                Text(e.kind, style = KineticType.figure, color = c.textDim)
            }
        }
        Header("BRIEF")
        Text(d.brief, style = KineticType.figure, color = c.text)
    }
}

@Composable
private fun Primary(label: String, value: String, sub: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    val c = Kinetic.colors
    Column(modifier.border(0.5.dp, c.line).padding(10.dp)) {
        Text(label, style = KineticType.label, color = color)
        Text(value, style = KineticType.figureLarge.copy(fontSize = 30.sp), color = c.text)
        Text(sub, style = KineticType.figure.copy(fontSize = 11.sp), color = c.textDim)
    }
}

@Composable
private fun MetricTile(m: Metric, modifier: Modifier) {
    val c = Kinetic.colors
    val col = c.of(m.domain)
    Column(modifier.border(1.dp, c.line).background(c.surface).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(m.label, style = KineticType.label, color = c.textDim, modifier = Modifier.weight(1f))
            when {
                m.value == null -> Text("MISSING", style = KineticType.label, color = c.warn)
                m.lowConfidence -> Text("LOW CONF", style = KineticType.label, color = c.warn)
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(m.value ?: "—", style = KineticType.figureLarge.copy(fontSize = 24.sp), color = if (m.value == null) c.textDim else c.text)
            Text(" ${m.unit}", style = KineticType.figure, color = c.textDim, modifier = Modifier.padding(bottom = 3.dp))
        }
        Sparkline(m.spark, if (m.lowConfidence) col.copy(alpha = 0.5f) else col, Modifier.fillMaxWidth().height(26.dp).padding(vertical = 3.dp))
        Text(m.delta ?: "no reading today", style = KineticType.figure.copy(fontSize = 11.sp), color = c.textDim)
    }
}

@Composable
private fun Header(t: String) {
    val c = Kinetic.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        Text(t, style = KineticType.label, color = c.textDim)
        Box(Modifier.weight(1f).padding(start = 8.dp).height(1.dp).background(c.line))
    }
}
