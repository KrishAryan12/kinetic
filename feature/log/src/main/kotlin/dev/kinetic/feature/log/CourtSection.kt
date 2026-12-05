package dev.kinetic.feature.log

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.kinetic.analytics.CourtAnalysis
import dev.kinetic.analytics.Pace
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.RouteRamp
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.reveal

/** Games, breaks, intensity and what to work on, from heart rate. */
@Composable
fun CourtSection(a: CourtAnalysis, startMs: Long, endMs: Long) {
    val c = Kinetic.colors
    SectionLabel("Your game", trailing = "from heart rate")
    Card(Modifier.fillMaxWidth().reveal(3)) {
        Column {
            Text("${a.games.size} game${if (a.games.size == 1) "" else "s"} · ${(a.playShare * 100).toInt()}% playing", style = KineticType.bodyStrong, color = c.text)
            Spacer(Modifier.height(Space.s))
            // Timeline: games as blocks coloured by average intensity, breaks as gaps.
            val span = (endMs - startMs).coerceAtLeast(1).toFloat()
            val lo = a.games.minOf { it.avgHr }; val hi = a.games.maxOf { it.avgHr }.coerceAtLeast(lo + 1)
            Canvas(Modifier.fillMaxWidth().height(28.dp).semantics { contentDescription = "${a.games.size} games across the session" }) {
                drawRoundRect(c.text.copy(alpha = 0.05f), cornerRadius = CornerRadius(8f, 8f))
                a.games.forEach { g ->
                    val x0 = (g.startMs - startMs) / span * size.width; val x1 = (g.endMs - startMs) / span * size.width
                    drawRoundRect(RouteRamp.at(RouteRamp.heart, (0.3f + 0.7f * ((g.avgHr - lo) / (hi - lo)).toFloat())), Offset(x0, 0f), Size((x1 - x0).coerceAtLeast(3f), size.height), CornerRadius(8f, 8f))
                }
            }
            Spacer(Modifier.height(Space.s))
            a.games.forEachIndexed { i, g ->
                Row(Modifier.padding(vertical = 2.dp)) {
                    Text("Game ${i + 1}", style = KineticType.label, color = c.textDim, modifier = Modifier.weight(1f))
                    Text("${Pace.clock(g.ms)} · avg ${g.avgHr.toInt()} · peak ${g.peakHr.toInt()} bpm", style = KineticType.label, color = c.text)
                }
            }
        }
    }
    val cells = listOfNotNull(
        a.avgRecoveryDrop?.let { "Recovery, 1 min" to "−${it.toInt()} bpm" },
        a.driftBpm?.let { "Late vs early" to "%+d bpm".format(it.toInt()) },
        a.peakFadeBpm?.let { "Peak fade" to "%+d bpm".format(it.toInt()) },
        "Zones 4–5" to "${(a.zoneMin[3] + a.zoneMin[4]).toInt()} min",
        a.breaks.takeIf { it.isNotEmpty() }?.let { b -> "Avg break" to Pace.clock(b.map { it.ms }.average().toLong()) },
    )
    Spacer(Modifier.height(Space.s))
    cells.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(bottom = Space.s)) {
            row.forEach { (k, v) ->
                Card(Modifier.weight(1f), padding = Space.m) {
                    Column { Text(k, style = KineticType.micro, color = c.textFaint, maxLines = 1); Text(v, style = KineticType.headline, color = c.text, maxLines = 1) }
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    if (a.tips.isNotEmpty()) Card(Modifier.fillMaxWidth().padding(bottom = Space.s)) {
        Column {
            Text("What to work on", style = KineticType.bodyStrong, color = c.text)
            a.tips.forEach { Text("· $it", style = KineticType.label, color = c.textDim, modifier = Modifier.padding(top = Space.s)) }
        }
    }
    Text("A wrist band can't see shots or footwork; this reads your effort and recovery from heart rate.", style = KineticType.micro, color = c.textFaint)
}
