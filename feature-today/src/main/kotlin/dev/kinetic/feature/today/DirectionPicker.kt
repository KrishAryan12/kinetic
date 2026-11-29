package dev.kinetic.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticTheme
import dev.kinetic.designsystem.KineticType

private val names = listOf("A · SLAB", "B · CONSOLE", "C · TRACE")

/** Phase 2 step 1: three directions for Today, switchable on the phone. Removed once one is picked. */
@Composable
fun DirectionPicker() {
    val c = Kinetic.colors
    var pick by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(c.base)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            names.forEachIndexed { i, n ->
                val on = i == pick
                Text(n, style = KineticType.label, color = if (on) c.base else c.textDim, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).background(if (on) c.text else c.base).border(1.dp, c.line)
                        .clickable { pick = i }.padding(vertical = 10.dp))
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            when (pick) {
                0 -> DirectionSlab(sampleDay)
                1 -> DirectionConsole(sampleDay)
                else -> DirectionTrace(sampleDay)
            }
        }
    }
}

@Preview(widthDp = 412, heightDp = 1200, backgroundColor = 0xFF0A0A0B, showBackground = true)
@Composable private fun PreviewSlab() = KineticTheme { DirectionSlab(sampleDay) }

@Preview(widthDp = 412, heightDp = 1200, backgroundColor = 0xFF0A0A0B, showBackground = true)
@Composable private fun PreviewConsole() = KineticTheme { DirectionConsole(sampleDay) }

@Preview(widthDp = 412, heightDp = 1200, backgroundColor = 0xFF0A0A0B, showBackground = true)
@Composable private fun PreviewTrace() = KineticTheme { DirectionTrace(sampleDay) }
