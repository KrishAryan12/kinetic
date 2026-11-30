package dev.kinetic.feature.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kinetic.analytics.Confidence
import dev.kinetic.analytics.Relations
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Chip
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.Tone
import dev.kinetic.designsystem.reveal
import dev.kinetic.feature.today.DetailScaffold
import kotlin.math.abs

@Composable
fun RelationRoute(onBack: () -> Unit, vm: RelationViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    val u = ui
    DetailScaffold(u?.let { "${it.x.label} → ${it.y.label}" } ?: "Relationship", onBack, c.sleep) {
        if (u == null) { Text("Loading…", style = KineticType.label, color = c.textDim); return@DetailScaffold }
        val r = u.rel
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.reveal(1)) {
            r?.let {
                Chip(it.confidence.label, if (it.confidence == Confidence.SOLID) Tone.OK else if (it.confidence == Confidence.SUGGESTIVE) Tone.WARN else Tone.NEUTRAL)
                Chip(it.strength.label)
            }
            Chip(lagLabel(u.lag))
        }
        Spacer(Modifier.height(Space.m))
        if (r == null) {
            Card(Modifier.fillMaxWidth()) { Text("Not enough overlapping days at this lag (needs ${Relations.MIN_N}).", style = KineticType.body, color = c.textDim) }
        } else {
            Text(r.sentence(), style = KineticType.headline, color = c.text, modifier = Modifier.reveal(1))
            Spacer(Modifier.height(Space.l))
            Card(Modifier.fillMaxWidth().reveal(2)) {
                Column {
                    Scatter(u.points, c.sleep, r.lowY, r.highY, desc = "${u.points.size} days plotted")
                    Row(Modifier.fillMaxWidth()) {
                        Text(u.x.label + " →", style = KineticType.micro, color = c.textDim, modifier = Modifier.weight(1f))
                        Text("↑ " + u.y.label + if (u.lag > 0) " (+${u.lag} d)" else "", style = KineticType.micro, color = c.textDim)
                    }
                    Spacer(Modifier.height(Space.m))
                    CompareBars(u.y, r.lowY, r.highY, if (u.x.binary) "Without (${r.nLow})" else "Low third (${r.nLow})", if (u.x.binary) "With (${r.nHigh})" else "High third (${r.nHigh})",
                        when (r.goodness) { 1 -> c.ok; -1 -> c.bad; else -> c.sleep })
                }
            }
        }
        SectionLabel("By lag", trailing = "tap a bar")
        Card(Modifier.fillMaxWidth()) {
            Column {
                LagBars(u.lagRhos, u.lag) { vm.lag.value = it }
                Row(Modifier.fillMaxWidth()) { (0..7).forEach { Text("$it", style = KineticType.micro, color = if (it == u.lag) c.text else c.textFaint, modifier = Modifier.weight(1f), textAlign = TextAlign.Center) } }
                Text("Days between ${u.x.label.lowercase()} and ${u.y.label.lowercase()}. Above the line: they rise together.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
            }
        }
        if (r != null) {
            SectionLabel("Numbers")
            Card(Modifier.fillMaxWidth()) {
                Column {
                    Line("Spearman ρ (weekday-adjusted)", "%.3f".format(r.rho))
                    u.raw?.let { Line("Spearman ρ (raw)", "%.3f".format(it.rho)) }
                    Line("Days compared", "${r.n}")
                    Line("p-value", "%.4f".format(r.p))
                    Line("q-value (false-discovery rate)", if (r.q < 1.0) "%.4f".format(r.q) else "not in the main run")
                    Line("Pairs tested together", "${u.testedPairs}")
                    u.priorLoad?.let { (pr, n) -> Line("ρ controlling for prior-day load", "%.3f (%d days)".format(pr, n)) }
                    Line("Difference", (if (r.diff >= 0) "+" else "−") + u.y.fmt(abs(r.diff)))
                }
            }
        }
        u.priorLoad?.let { (pr, _) ->
            val r0 = u.rel?.rho ?: 0.0
            val held = kotlin.math.abs(pr) >= 0.2 && kotlin.math.sign(pr) == kotlin.math.sign(r0)
            Text(if (held) "It still holds after accounting for the previous day's training load (ρ ${"%.2f".format(pr)})."
                else "Much of this disappears once the previous day's training load is accounted for (ρ ${"%.2f".format(pr)}), so load may be the real driver.",
                style = KineticType.label, color = if (held) c.textDim else c.warn, modifier = Modifier.padding(top = Space.m))
        }
        SectionLabel("How this is calculated")
        Card(Modifier.fillMaxWidth()) {
            Text(
                "Each day's ${u.x.label.lowercase()} is paired with ${u.y.label.lowercase()} ${lagLabel(u.lag)}. Both are first adjusted for weekday (each value minus its weekday average), then ranked, and Spearman's ρ is computed. " +
                    "The p-value uses the t approximation; the q-value applies Benjamini–Hochberg across every pair and lag tested, which is why weak patterns rarely show as clear. " +
                    "\"Low\" and \"high\" are the bottom and top thirds of ${u.x.label.lowercase()} days (or days without/with the tag). Relations engine v${Relations.VERSION}. " +
                    "A correlation in your data doesn't show that one causes the other.",
                style = KineticType.body, color = c.textDim,
            )
        }
    }
}

private fun lagLabel(l: Int) = when (l) { 0 -> "same day"; 1 -> "next day"; else -> "$l days later" }

@Composable
private fun Line(k: String, v: String) {
    val c = Kinetic.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(k, style = KineticType.label, color = c.textDim, modifier = Modifier.weight(1f))
        Text(v, style = KineticType.label.copy(fontFeatureSettings = "tnum"), color = c.text)
    }
}
