package dev.kinetic.feature.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.SleepMeasure
import dev.kinetic.analytics.SleepProfile
import dev.kinetic.analytics.SleepProfiles
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.reveal
import dev.kinetic.local.HealthRepository
import dev.kinetic.model.HealthType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

sealed interface ProfileUi { data object Loading : ProfileUi; data class TooFew(val nights: Int) : ProfileUi; data class Ready(val p: SleepProfile) : ProfileUi }

@HiltViewModel
class SleepProfileViewModel @Inject constructor(repo: HealthRepository) : ViewModel() {
    val ui: StateFlow<ProfileUi> = run {
        val today = repo.today()
        combine(repo.nights(60, today), repo.daily(HealthType.DAILY_RESTING_HR, 30, today)) { ns, rhr ->
            val z = ZoneId.systemDefault()
            val split = today.minusDays(30).atStartOfDay(z).toInstant().toEpochMilli()
            val cur = ns.filter { it.endMs >= split }; val prev = ns.filter { it.endMs < split }
            val naps = cur.count { !it.mainSleep }
            SleepProfiles.build(cur, prev, z, naps, rhr)?.let { ProfileUi.Ready(it) } ?: ProfileUi.TooFew(cur.count { it.mainSleep })
        }.flowOn(Dispatchers.Default)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUi.Loading)
}

private val range = DateTimeFormatter.ofPattern("d MMM")

/** The month of sleep: chronotype, about ten measures against typical ranges and last month, and what stands out. */
@Composable
fun SleepProfileRoute(onBack: () -> Unit, vm: SleepProfileViewModel = hiltViewModel()) {
    val c = Kinetic.colors
    val ui by vm.ui.collectAsStateWithLifecycle()
    DetailScaffold("Sleep profile", onBack, c.sleep, eyebrow = "Your last 30 days") {
        when (val u = ui) {
            ProfileUi.Loading -> Text("Reading a month of nights…", style = KineticType.label, color = c.textDim)
            is ProfileUi.TooFew -> Card(Modifier.fillMaxWidth()) {
                Text("A profile needs at least ${SleepProfiles.MIN_NIGHTS} nights in the last 30 days. You have ${u.nights} so far; wear your band to bed and it fills in.", style = KineticType.label, color = c.textDim)
            }
            is ProfileUi.Ready -> Profile(u.p)
        }
    }
}

@Composable
private fun Profile(p: SleepProfile) {
    val c = Kinetic.colors
    Text("${p.nights} nights · ${LocalDate.ofEpochDay(p.fromDay).format(range)} – ${LocalDate.ofEpochDay(p.toDay).format(range)}", style = KineticType.label, color = c.textDim)
    p.chronotype?.let { ch ->
        Spacer(Modifier.height(Space.m))
        Card(Modifier.fillMaxWidth().reveal(0), tint = c.sleep) {
            Column {
                Text(ch.label, style = KineticType.headline, color = c.text)
                Text(ch.line, style = KineticType.label, color = c.textDim)
                p.midpointMin?.let { Text("Middle of your sleep: %02d:%02d".format(it / 60, it % 60), style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s)) }
            }
        }
    }
    if (p.highlights.isNotEmpty()) {
        SectionLabel("What stands out")
        Card(Modifier.fillMaxWidth().reveal(1)) {
            Column { p.highlights.forEach { Text("· $it", style = KineticType.label, color = c.text, modifier = Modifier.padding(vertical = 2.dp)) } }
        }
    }
    SectionLabel("The month in numbers", trailing = "vs last month")
    p.measures.forEachIndexed { i, m -> MeasureRow(m, Modifier.reveal(2 + i.coerceAtMost(6))) }
    Text("Typical ranges are general adult guidance, not a diagnosis. Stages come from your band and are estimates.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
}

@Composable
private fun MeasureRow(m: SleepMeasure, modifier: Modifier) {
    val c = Kinetic.colors
    Card(modifier.fillMaxWidth().padding(bottom = Space.s), padding = Space.m) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(m.label, style = KineticType.bodyStrong, color = c.text)
                    Text(m.about, style = KineticType.micro, color = c.textFaint)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(m.text, style = KineticType.headline, color = when (m.inRange) { true -> c.recovery; false -> c.strain; null -> c.text })
                    change(m)?.let { Text(it, style = KineticType.micro, color = c.textDim) }
                }
            }
            m.typical?.let { t -> RangeBar(m.value, t, m.typicalText) }
        }
    }
}

private fun change(m: SleepMeasure): String? {
    val p = m.previous ?: return null
    val d = m.value - p
    if (kotlin.math.abs(d) < 1e-6) return "same as last month"
    val unit = when (m.key) { "duration", "bed", "wake", "bedvar", "wakevar", "social" -> " min"; "deep", "rem", "eff", "enough" -> " pts"; "rhr" -> " bpm"; else -> "" }
    val n = if (unit.isEmpty()) "%.1f".format(kotlin.math.abs(d)) else "${kotlin.math.abs(d).toInt()}"
    return "${if (d > 0) "+" else "−"}$n$unit vs last month"
}

/** Where the value sits against the typical range. */
@Composable
private fun RangeBar(v: Double, t: ClosedFloatingPointRange<Double>, label: String?) {
    val c = Kinetic.colors
    val lo = t.start - (t.endInclusive - t.start) * 0.6; val hi = t.endInclusive + (t.endInclusive - t.start) * 0.6
    Spacer(Modifier.height(Space.s))
    Canvas(Modifier.fillMaxWidth().height(14.dp).semantics { contentDescription = "Typical range $label" }) {
        fun x(a: Double) = ((a - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f) * size.width
        val y = size.height / 2
        drawLine(c.text.copy(alpha = 0.08f), Offset(0f, y), Offset(size.width, y), 6.dp.toPx(), StrokeCap.Round)
        drawLine(c.recovery.copy(alpha = 0.45f), Offset(x(t.start), y), Offset(x(t.endInclusive), y), 6.dp.toPx(), StrokeCap.Round)
        drawCircle(c.text, 6.dp.toPx(), Offset(x(v), y))
    }
    label?.let { Text("Typical: $it", style = KineticType.micro, color = c.textFaint) }
}
