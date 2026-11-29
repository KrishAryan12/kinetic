package dev.kinetic.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType

/**
 * Direction A, "SLAB": NeoPOP boldness. Huge type, flat colour slabs with physical depth edges, tactile
 * press with haptics. One idea per block; drill-down by tapping a slab.
 */
@Composable
fun DirectionSlab(d: SampleDay) {
    val c = Kinetic.colors
    val giant = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 112.sp, lineHeight = 104.sp, letterSpacing = (-6).sp)
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(d.date.uppercase(), style = KineticType.label, color = c.textDim, modifier = Modifier.weight(1f))
            SampleTag()
        }
        Slab(face = c.recovery, edge = c.recovery.copy(alpha = 0.35f), modifier = Modifier.fillMaxWidth(), depth = 8.dp, onClick = {}) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text("RECOVERY", style = KineticType.label, color = c.base)
                Text("${d.recovery}", style = giant, color = c.base)
                Text(d.recoveryBand.uppercase() + "  ·  TAP FOR WHY", style = KineticType.label, color = c.base.copy(alpha = 0.7f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Slab(face = c.surfaceRaised, edge = c.sleep.copy(alpha = 0.55f), modifier = Modifier.weight(1f), onClick = {}) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("SLEEP", style = KineticType.label, color = c.sleep)
                    Text(hm(d.sleepMin), style = KineticType.figureLarge, color = c.text)
                    Text("need ${hm(d.sleepNeedMin)}", style = KineticType.figure, color = c.textDim)
                }
            }
            Slab(face = c.surfaceRaised, edge = c.strain.copy(alpha = 0.55f), modifier = Modifier.weight(1f), onClick = {}) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("LOAD 7:28", style = KineticType.label, color = c.strain)
                    Text("%.2f".format(d.load7v28), style = KineticType.figureLarge, color = c.text)
                    Text("strain ${d.strain}", style = KineticType.figure, color = c.textDim)
                }
            }
        }
        Slab(face = c.surface, edge = c.line, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("TODAY", style = KineticType.label, color = c.textDim)
                Spacer(Modifier.height(6.dp))
                Text(d.brief, color = c.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp)
            }
        }
        d.incident?.let {
            Slab(face = c.bad, edge = c.bad.copy(alpha = 0.4f), modifier = Modifier.fillMaxWidth(), depth = 4.dp, onClick = {}) {
                Text("● OPEN  " + it.uppercase(), style = KineticType.label, color = c.base, modifier = Modifier.padding(12.dp))
            }
        }
        Text("WHAT MOVED RECOVERY", style = KineticType.label, color = c.textDim)
        d.contributions.forEach { k ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(k.label, style = KineticType.figure, color = c.text, modifier = Modifier.width(96.dp))
                ZBar(k.z, c.recovery, Modifier.weight(1f).height(14.dp))
                Text("%+.1fσ".format(k.z), style = KineticType.figure, color = c.textDim, modifier = Modifier.width(56.dp).padding(start = 8.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            listOf("+ LOG", "TAG", "LIVE HR").forEach { label ->
                Slab(face = c.text, edge = c.textDim, modifier = Modifier.weight(1f), depth = 5.dp, onClick = {}) {
                    Text(label, style = KineticType.label.copy(fontWeight = FontWeight.Black), color = c.base,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        Text("synced ${d.lastSync}", style = KineticType.figure, color = c.textDim, modifier = Modifier.background(c.base))
    }
}
