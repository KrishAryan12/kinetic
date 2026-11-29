package dev.kinetic.feature.today

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.CalCategory
import dev.kinetic.analytics.CalendarClassifier
import dev.kinetic.analytics.CalendarImpact
import dev.kinetic.analytics.Classified
import dev.kinetic.analytics.ClassSource
import dev.kinetic.calendar.CalInfo
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.SelectChip
import dev.kinetic.designsystem.SoftSwitch
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.pressable
import dev.kinetic.local.CalendarRepository
import dev.kinetic.local.HealthRepository
import dev.kinetic.local.Settings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.math.abs

data class CalendarUi(
    val fake: Boolean, val on: Boolean, val permission: Boolean,
    val calendars: List<CalInfo>, val selected: Set<Long>?,
    val upcoming: List<Classified>, val impact: CalendarImpact.Result?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CalendarViewModel @Inject constructor(private val cal: CalendarRepository, repo: HealthRepository, settings: Settings) : ViewModel() {
    private val start = repo.dayStartMs(repo.today())
    val ui: StateFlow<CalendarUi?> = combine(
        combine(settings.fakeMode, cal.connected, cal.calendars(), cal.selectedIds) { f, on, cs, ids -> listOf(f, on, cs, ids) },
        cal.events(start, start + 7 * 86_400_000L), cal.impact(),
    ) { a, up, imp ->
        @Suppress("UNCHECKED_CAST")
        CalendarUi(a[0] as Boolean, a[1] as Boolean, cal.hasPermission(), a[2] as List<CalInfo>, a[3] as Set<Long>?, up, imp)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setOn(on: Boolean) = viewModelScope.launch { cal.setOn(on) }
    fun permissionResult(granted: Boolean) = viewModelScope.launch { cal.setOn(granted) }
    fun toggle(id: Long) = viewModelScope.launch { cal.toggleCalendar(id, ui.value?.calendars?.map { it.id }.orEmpty()) }
    fun correct(title: String, c: CalCategory?) = viewModelScope.launch { cal.correct(title, c) }
}

private val dayFmt = DateTimeFormatter.ofPattern("EEEE d MMM")
private val hhmm = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalendarRoute(onBack: () -> Unit, vm: CalendarViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.permissionResult(it) }
    DetailScaffold("Calendar", onBack, c.sleep) {
        val u = ui ?: run { Text("Loading…", style = KineticType.label, color = c.textDim); return@DetailScaffold }
        Card(Modifier.fillMaxWidth()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Use my calendar", style = KineticType.bodyStrong, color = c.text)
                        Text(if (u.fake) "Sample calendar while sample data is on." else "Read-only. Kinetic never creates or changes events. Titles stay on this phone.",
                            style = KineticType.label, color = c.textDim)
                    }
                    if (!u.fake) SoftSwitch(u.on, { want -> if (want && !u.permission) launcher.launch(Manifest.permission.READ_CALENDAR) else vm.setOn(want) })
                }
                if (!u.fake && !u.on && !u.permission) Text("Android will ask for calendar access (read only).", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
            }
        }
        if (!u.on) return@DetailScaffold

        if (u.calendars.isNotEmpty()) {
            SectionLabel("Calendars", trailing = "tap to include")
            Card(Modifier.fillMaxWidth()) {
                Column {
                    u.calendars.forEach { ci ->
                        val sel = u.selected?.contains(ci.id) ?: ci.visible
                        Row(Modifier.fillMaxWidth().pressable({ vm.toggle(ci.id) }, ci.name).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(Radius.pill).background(Color(ci.color).copy(alpha = if (sel) 1f else 0.3f)))
                            Column(Modifier.padding(start = Space.m).weight(1f)) {
                                Text(ci.name, style = KineticType.label, color = if (sel) c.text else c.textDim)
                                Text(ci.account, style = KineticType.micro, color = c.textFaint, maxLines = 1)
                            }
                            Text(if (sel) "Included" else "Off", style = KineticType.micro, color = if (sel) c.ok else c.textFaint)
                        }
                    }
                }
            }
        }

        SectionLabel("Next 7 days", trailing = "tap to correct")
        val zone = ZoneId.systemDefault()
        var open by rememberSaveable { mutableStateOf<String?>(null) }
        if (u.upcoming.isEmpty()) Text("No events in the selected calendars.", style = KineticType.body, color = c.textDim)
        u.upcoming.groupBy { Instant.ofEpochMilli(it.event.startMs).atZone(zone).toLocalDate() }.forEach { (d, evs) ->
            Text(d.format(dayFmt), style = KineticType.micro, color = c.textDim, modifier = Modifier.padding(top = Space.m, bottom = 4.dp))
            Card(Modifier.fillMaxWidth(), padding = Space.m) {
                Column {
                    evs.forEach { e ->
                        Row(Modifier.fillMaxWidth().pressable({ open = if (open == e.event.id) null else e.event.id }, e.event.title).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (e.event.allDay) "all day" else Instant.ofEpochMilli(e.event.startMs).atZone(zone).format(hhmm), style = KineticType.micro.copy(fontFeatureSettings = "tnum"), color = c.textDim, modifier = Modifier.width(48.dp))
                            Box(Modifier.size(8.dp).clip(Radius.pill).background(c.of(e.category)))
                            Text(e.event.title, style = KineticType.label, color = c.text, maxLines = 1, modifier = Modifier.padding(start = Space.s).weight(1f))
                            Text(e.category.label + if (e.source == ClassSource.CORRECTION) " ✓" else "", style = KineticType.micro, color = c.textDim)
                        }
                        if (open == e.event.id) {
                            Text(CalendarClassifier.why(e) + ". Your choice applies to every event with this title.", style = KineticType.micro, color = c.textFaint)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(vertical = Space.s)) {
                                CalCategory.entries.forEach { cat -> SelectChip(cat.label, cat == e.category, { vm.correct(e.event.title, cat); open = null }, color = c.of(cat)) }
                                if (e.source == ClassSource.CORRECTION) SelectChip("Use rules", false, { vm.correct(e.event.title, null); open = null })
                            }
                        }
                    }
                }
            }
        }

        SectionLabel("After the fact", trailing = "last 60 days")
        val imp = u.impact
        if (imp == null || imp.events == 0) {
            Card(Modifier.fillMaxWidth()) { Text("Needs past events with heart-rate readings.", style = KineticType.body, color = c.textDim) }
        } else {
            Card(Modifier.fillMaxWidth()) {
                Column {
                    Text("Heart rate during events, above your resting heart rate that day", style = KineticType.label, color = c.textDim)
                    Spacer(Modifier.height(Space.s))
                    imp.byCategory.forEach { ImpactRow(it) }
                    if (imp.byTime.isNotEmpty()) { Spacer(Modifier.height(Space.m)); Text("By time of day", style = KineticType.micro, color = c.textDim); imp.byTime.forEach { ImpactRow(it) } }
                    if (imp.recurring.isNotEmpty()) { Spacer(Modifier.height(Space.m)); Text("Recurring events", style = KineticType.micro, color = c.textDim); imp.recurring.forEach { ImpactRow(it) } }
                    Text("Sport is left out. Time inside a recorded workout is skipped. Not adjusted for walking between rooms, coffee or posture, so read this as a pattern, not a stress measure.",
                        style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
                }
            }
            if (imp.sleep.isNotEmpty()) {
                Spacer(Modifier.height(Space.s))
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        Text("Sleep the night after", style = KineticType.label, color = c.textDim)
                        Spacer(Modifier.height(Space.s))
                        imp.sleep.forEach { s ->
                            val d = s.withMin - s.withoutMin
                            val clear = s.p < 0.05
                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Days with ${s.category.label.lowercase()}", style = KineticType.label, color = c.text)
                                    Text("${s.nWith} vs ${s.nWithout} nights · p ${"%.2f".format(s.p)}", style = KineticType.micro, color = c.textFaint)
                                }
                                Text((if (d >= 0) "+" else "−") + "${abs(d).toInt()} min", style = KineticType.label, color = when { !clear -> c.textDim; d < 0 -> c.bad; else -> c.ok })
                            }
                        }
                        Text("Coloured only when p < 0.05. Correlation is not causation: busy days can differ in many ways.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
                    }
                }
            }
        }
        SectionLabel("How events are sorted")
        Card(Modifier.fillMaxWidth()) {
            Text(
                "Your correction always wins and is remembered for that title. Otherwise keyword rules run in this order: travel, sport, social, focus, meeting. " +
                    "An event with two or more other attendees counts as a meeting, and anything else is Other. Classifier v${CalendarClassifier.VERSION}. " +
                    "Bedtime: tomorrow's first event before 13:00, minus 60 min to get ready (90 for travel), minus your sleep need and 15 min to fall asleep. " +
                    "With no early event, your usual wake time (median of the last 14 nights) is used instead.",
                style = KineticType.body, color = c.textDim,
            )
        }
    }
}

@Composable
private fun ImpactRow(g: CalendarImpact.Group) {
    val c = Kinetic.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(g.label, style = KineticType.label, color = c.text, modifier = Modifier.weight(1f), maxLines = 1)
        Text("${g.nHr} of ${g.n}", style = KineticType.micro, color = c.textFaint, modifier = Modifier.width(64.dp), textAlign = TextAlign.End)
        Text(g.hrDelta?.let { (if (it >= 0) "+" else "−") + "${abs(it).toInt()} bpm" } ?: "—", style = KineticType.label.copy(fontFeatureSettings = "tnum"), color = c.text, modifier = Modifier.width(72.dp), textAlign = TextAlign.End)
    }
}
