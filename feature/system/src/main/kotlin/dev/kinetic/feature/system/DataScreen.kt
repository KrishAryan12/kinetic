package dev.kinetic.feature.system

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kinetic.analytics.Report
import dev.kinetic.analytics.Reports
import dev.kinetic.designsystem.Card as KCard
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Segmented
import dev.kinetic.designsystem.SoftField
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.pressable
import dev.kinetic.local.Backup
import dev.kinetic.local.DatabaseHolder
import dev.kinetic.local.ExploreRepository
import dev.kinetic.local.FoodRepository
import dev.kinetic.local.HealthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject

@HiltViewModel
class DataViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val holder: DatabaseHolder,
    private val repo: HealthRepository,
    explore: ExploreRepository,
    private val food: FoodRepository,
    private val settings: dev.kinetic.local.Settings,
) : ViewModel() {
    val stepGoal: StateFlow<Int> = settings.stepGoal.stateIn(viewModelScope, SharingStarted.Eagerly, 8000)
    fun setStepGoal(v: Int) = viewModelScope.launch { settings.setStepGoal(v) }
    val heartAlerts = settings.heartAlerts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun setHeartAlerts(on: Boolean, high: Int, low: Int) = viewModelScope.launch { settings.setHeartAlerts(on, high, low) }

    private val today = repo.today()
    val reports: StateFlow<Pair<Report, Report>?> = combine(explore.result, repo.activities(repo.dayStartMs(today.minusDays(70)), System.currentTimeMillis())) { r, acts ->
        r ?: return@combine null
        val (wf, wt) = Reports.lastWeek(today); val (mf, mt) = Reports.lastMonth(today)
        Reports.build(r, wf, wt, acts, false) to Reports.build(r, mf, mt, acts, true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val busy = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)

    private fun sql() = holder.db.value?.openHelper?.writableDatabase ?: error("Database not open yet.")

    private fun job(label: String, block: suspend () -> String) = viewModelScope.launch {
        busy.value = label
        message.value = runCatching { withContext(Dispatchers.IO) { block() } }.getOrElse { it.message ?: it.javaClass.simpleName }
        busy.value = null
    }

    fun export(uri: Uri) = job("Exporting…") {
        val bytes = Backup.exportBytes(sql(), System.currentTimeMillis())
        ctx.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
        "Exported every table as CSV plus one JSON file (${bytes.size / 1024} KB). This file isn't encrypted."
    }

    fun backup(uri: Uri, pass: String) = job("Encrypting backup…") {
        val bytes = Backup.backupBytes(sql(), pass.toCharArray(), System.currentTimeMillis())
        ctx.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
        "Encrypted backup saved (${bytes.size / 1024} KB). Without the passphrase it can't be opened, by you or anyone."
    }

    fun restore(uri: Uri, pass: String) = job("Restoring…") {
        val enc = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        val r = Backup.restore(sql(), Backup.decrypt(enc, pass.toCharArray()))
        "Restored ${r.rows} records in ${r.tables} tables." + if (r.skippedTables.isNotEmpty()) " Skipped: ${r.skippedTables.joinToString()}." else ""
    }

    fun pdf(uri: Uri) = job("Making PDF…") {
        val (w, m) = reports.value ?: error("Reports aren't ready yet.")
        ctx.contentResolver.openOutputStream(uri)!!.use { PdfSummary.write(listOf(w, m), it) }
        "PDF summary saved."
    }

    fun deletePhotos() = job("Deleting photos…") { "Deleted ${food.deleteAllPhotos()} meal photos. The meals and their numbers stay." }
}

/** Plain A4 PDF of the weekly and monthly reports. Drawn on device with android.graphics.pdf; nothing uploaded. */
object PdfSummary {
    fun write(reports: List<Report>, out: java.io.OutputStream) {
        val doc = PdfDocument()
        val title = Paint().apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val h = Paint().apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val body = Paint().apply { textSize = 10.5f; isAntiAlias = true }
        val dim = Paint().apply { textSize = 9f; color = 0xFF666666.toInt(); isAntiAlias = true }
        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo).create())
        var y = 56f
        fun ensure(space: Float) { if (y + space > 800) { doc.finishPage(page); pageNo++; page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo).create()); y = 56f } }
        fun line(t: String, p: Paint, x: Float = 48f, gap: Float = 15f) {
            // Simple word wrap at ~95 characters.
            t.chunkedWords(if (p.textSize > 12) 60 else 95).forEach { ensure(gap); page.canvas.drawText(it, x, y, p); y += gap }
        }
        line("Kinetic summary", title, gap = 26f)
        line("Generated on this phone, ${LocalDate.now().format(DateTimeFormatter.ofPattern("d MMMM yyyy"))}. Patterns in your own data; not medical advice.", dim)
        y += 10
        reports.forEach { r ->
            ensure(60f); line(r.title + "  (" + r.from + " to " + r.to + ")", h, gap = 20f)
            r.lines.forEach { l -> line("${l.label}: ${l.now}" + (l.before?.let { " (before: $it, ${l.change})" } ?: "") + "  · ${l.n} days", body) }
            if (r.sessions > 0) line("Workouts: ${r.sessions}, ${r.sessionMinutes} min (rides excluded)", body)
            if (r.highlights.isNotEmpty()) { y += 4; r.highlights.forEach { line("• $it", body) } }
            y += 14
        }
        line("Missing days are left out, never counted as zero. Methods: docs/METRICS.md in the Kinetic source.", dim)
        doc.finishPage(page); doc.writeTo(out); doc.close()
    }

    private fun String.chunkedWords(max: Int): List<String> {
        val out = mutableListOf<String>(); var cur = StringBuilder()
        split(' ').forEach { w -> if (cur.length + w.length + 1 > max && cur.isNotEmpty()) { out += cur.toString(); cur = StringBuilder() }; if (cur.isNotEmpty()) cur.append(' '); cur.append(w) }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }
}

@Composable
fun DataRoute(onBack: () -> Unit, vm: DataViewModel = hiltViewModel()) {
    val c = Kinetic.colors
    val reports by vm.reports.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    var which by rememberSaveable { mutableStateOf(0) }
    var pass by rememberSaveable { mutableStateOf("") }
    val stamp = LocalDate.now().toString()
    val exportL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(vm::export) }
    val backupL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u -> u?.let { vm.backup(it, pass) } }
    val restoreL = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> u?.let { vm.restore(it, pass) } }
    val pdfL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { it?.let(vm::pdf) }

    Column(Modifier.fillMaxSize().background(c.base).verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
        dev.kinetic.designsystem.ScreenHeader("Reports & your data", onBack, eyebrow = "Data")
        msg?.let {
            KCard(Modifier.fillMaxWidth().padding(top = Space.m), tint = c.recovery) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(it, style = KineticType.label, color = c.text, modifier = Modifier.weight(1f))
                    Text("OK", style = KineticType.label, color = c.textDim, modifier = Modifier.pressable({ vm.message.value = null }, "Dismiss").padding(8.dp))
                }
            }
        }
        busy?.let { Text(it, style = KineticType.label, color = c.textDim, modifier = Modifier.padding(top = Space.m)) }

        SectionLabel("Daily step goal")
        val goal by vm.stepGoal.collectAsStateWithLifecycle()
        KCard(Modifier.fillMaxWidth()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("%,d steps".format(goal), style = KineticType.headline.copy(fontFeatureSettings = "tnum"), color = c.text, modifier = Modifier.weight(1f))
                    listOf(-1000 to "−", 1000 to "+").forEach { (d, t) ->
                        Box(Modifier.padding(start = Space.s).size(44.dp).clip(dev.kinetic.designsystem.Radius.pill).background(c.surfaceHigh)
                            .pressable({ vm.setStepGoal(goal + d) }, if (d > 0) "Raise goal" else "Lower goal", scale = 0.9f), contentAlignment = Alignment.Center) {
                            Text(t, style = KineticType.headline, color = c.text)
                        }
                    }
                }
                Text("Fills the step ring on the home-screen widget. Pick something you hit on a normal day, then nudge it.", style = KineticType.micro, color = c.textDim, modifier = Modifier.padding(top = Space.s))
            }
        }

        SectionLabel("Heart rate alerts")
        val ha by vm.heartAlerts.collectAsStateWithLifecycle()
        ha?.let { h ->
            KCard(Modifier.fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Notify me", style = KineticType.bodyStrong, color = c.text)
                            Text("Above ${h.high} or below ${h.low} bpm for 10 min while inactive", style = KineticType.micro, color = c.textDim)
                        }
                        dev.kinetic.designsystem.SoftSwitch(h.on, { vm.setHeartAlerts(it, h.high, h.low) })
                    }
                    if (h.on) listOf(Triple("High", h.high, 10), Triple("Low", h.low, 5)).forEach { (label, v, step) ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Space.s)) {
                            Text("$label · $v bpm", style = KineticType.body, color = c.text, modifier = Modifier.weight(1f))
                            listOf(-step to "−", step to "+").forEach { (d, t) ->
                                Box(Modifier.padding(start = Space.s).size(40.dp).clip(dev.kinetic.designsystem.Radius.pill).background(c.surfaceHigh)
                                    .pressable({ if (label == "High") vm.setHeartAlerts(true, v + d, h.low) else vm.setHeartAlerts(true, h.high, v + d) }, "$label limit $t", scale = 0.9f), contentAlignment = Alignment.Center) {
                                    Text(t, style = KineticType.headline, color = c.text)
                                }
                            }
                        }
                    }
                    Text("Checked on the phone after each sync; workouts, recordings, sleep and walking about are left out. A notice, not a diagnosis.", style = KineticType.micro, color = c.textDim, modifier = Modifier.padding(top = Space.s))
                }
            }
        }

        SectionLabel("Reports")
        Segmented(listOf("Last week", "Last month"), which, { which = it }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.m))
        val rep = reports?.let { if (which == 0) it.first else it.second }
        if (rep == null) Text("Building from your data…", style = KineticType.body, color = c.textDim)
        else KCard(Modifier.fillMaxWidth()) {
            Column {
                Text(rep.title, style = KineticType.headline, color = c.text)
                if (rep.highlights.isEmpty()) Text("Nothing stood out. Steady is a result too.", style = KineticType.body, color = c.textDim, modifier = Modifier.padding(top = Space.s))
                rep.highlights.forEach { Text("• $it", style = KineticType.body, color = c.text, modifier = Modifier.padding(top = Space.s)) }
                Spacer(Modifier.height(Space.m))
                rep.lines.forEach { l ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(l.label, style = KineticType.label, color = c.textDim, modifier = Modifier.weight(1f))
                        Text(l.now, style = KineticType.label.copy(fontFeatureSettings = "tnum"), color = c.text)
                        Text(l.change ?: "", style = KineticType.micro, color = when (l.tone) { 1 -> c.ok; -1 -> c.bad; else -> c.textFaint }, modifier = Modifier.width(80.dp), textAlign = TextAlign.End)
                    }
                }
                if (rep.sessions > 0) Text("${rep.sessions} workouts · ${rep.sessionMinutes} min (rides excluded)", style = KineticType.micro, color = c.textDim, modifier = Modifier.padding(top = Space.s))
                Text("Change vs the ${if (which == 0) "week" else "month"} before. Signals with fewer than 3 days of data are left out.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
            }
        }
        SecondaryButton("Save as PDF", { pdfL.launch("kinetic-summary-$stamp.pdf") }, Modifier.fillMaxWidth().padding(top = Space.s))

        SectionLabel("Export")
        Text("Every record from every table as CSV, plus one JSON file. You choose where it's saved. The file is not encrypted.", style = KineticType.label, color = c.textDim)
        PrimaryButton("Export CSV + JSON", { exportL.launch("kinetic-export-$stamp.zip") }, Modifier.fillMaxWidth().padding(top = Space.s), enabled = busy == null)

        SectionLabel("Encrypted backup")
        Text("Your passphrase encrypts the backup on this phone (AES-256-GCM). Kinetic never stores it. If you forget it, the backup can't be opened.",
            style = KineticType.label, color = c.textDim)
        Spacer(Modifier.height(Space.s))
        SoftField(pass, { pass = it }, "Passphrase (at least 8 characters)")
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(top = Space.s)) {
            PrimaryButton("Back up", { backupL.launch("kinetic-$stamp.kbackup") }, Modifier.weight(1f), enabled = pass.length >= 8 && busy == null)
            SecondaryButton("Restore", { if (pass.length >= 8) restoreL.launch(arrayOf("*/*")) else vm.message.value = "Enter the backup's passphrase first." }, Modifier.weight(1f))
        }
        Text("Restore replaces everything currently in Kinetic with the backup.", style = KineticType.micro, color = c.warn, modifier = Modifier.padding(top = Space.s))

        SectionLabel("Meal photos")
        SecondaryButton("Delete all meal photos", { vm.deletePhotos() }, Modifier.fillMaxWidth())
        Text("Photos only. Meals and their numbers stay.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
        Spacer(Modifier.height(110.dp))
    }
}
