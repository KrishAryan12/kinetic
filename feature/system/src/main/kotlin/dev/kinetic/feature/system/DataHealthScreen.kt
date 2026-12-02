package dev.kinetic.feature.system

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.pressable
import androidx.compose.ui.draw.clip
import dev.kinetic.feature.system.DataHealthViewModel.Companion.fmtTime

@Composable
fun DataHealthRoute(onData: () -> Unit = {}, onGuide: () -> Unit = {}, onProfile: () -> Unit = {}, vm: DataHealthViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    DataHealthScreen(ui, onSync = vm::syncNow, onSignIn = { vm.signIn() }, onFake = { vm.setFake(it) }, onData = onData, onGuide = onGuide, onProfile = onProfile)
}

@Composable
fun DataHealthScreen(ui: DataHealthUi, onSync: () -> Unit, onSignIn: () -> Unit, onFake: (Boolean) -> Unit, onData: () -> Unit = {}, onGuide: () -> Unit = {}, onProfile: () -> Unit = {}) {
    val c = Kinetic.colors
    LazyColumn(
        Modifier.fillMaxSize().background(c.base).padding(horizontal = Space.gutter),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(24.dp))
            dev.kinetic.designsystem.Eyebrow("Sync · health · storage")
            Spacer(Modifier.height(6.dp))
            Text("Data", style = KineticType.title, color = c.text)
        }
        if (ui.fake) item { Banner("Sample data is on. Everything you see is generated and kept in a separate database.", c.warn) }

        item {
            Card("YOU") {
                Line("Profile", "height, weight, age, heart rate")
                Line("Account", ui.auth)
                SecondaryButton("Open profile", onProfile, Modifier.fillMaxWidth().padding(top = 12.dp))
            }
        }
        item {
            Card("YOUR DATA") {
                Line("Reports", "weekly, monthly, PDF")
                Line("Export", "CSV + JSON, encrypted backup")
                PrimaryButton("Reports, export & backup", onData, Modifier.fillMaxWidth().padding(top = 12.dp))
                SecondaryButton("Guide, widget & Quick Settings tile", onGuide, Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        item {
            Card("SIGN-IN") {
                Line("Google Health", ui.auth)
                if (!ui.fake) Line("Testing-mode expiry", ui.consentExpiryMs?.let { "≈ ${fmtTime(it)} (estimate: consent + 7 d)" } ?: "unknown until first consent")
                if (ui.needsSignIn && !ui.fake) PrimaryButton("Connect Google Health", onSignIn, Modifier.fillMaxWidth().padding(top = 12.dp))
            }
        }
        item {
            Card("SYNC") {
                Line("Last run", if (ui.syncing) "running…" else fmtTime(ui.lastRunMs))
                ui.lastRunSummary?.let { Line("Result", it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    SecondaryButton(if (ui.syncing) "Syncing…" else "Sync now", onSync)
                    Spacer(Modifier.weight(1f))
                    Text("Fake data", style = KineticType.label, color = c.textDim)
                    Switch(ui.fake, onFake, Modifier.semantics { contentDescription = "Fake data mode" })
                }
            }
        }
        item {
            Card("BAND WORN · LAST 24 H") {
                when {
                    ui.hrCount24h == 0 -> Line("Heart rate", "no data in last 24 h (missing, not zero)")
                    ui.notWorn24h.isEmpty() -> Line("Gaps ≥ 2 h", "none")
                    else -> ui.notWorn24h.forEach { g -> Line("Gap", "${fmtTime(g.startMs).takeLast(5)} → ${fmtTime(g.endMs).takeLast(5)}  (${g.durationMs / 3_600_000} h ${(g.durationMs / 60_000) % 60} m)") }
                }
            }
        }
        item {
            Card("STORAGE") {
                Line("Database (encrypted)", "%.1f MB".format(ui.dbBytes / 1_048_576.0))
                Line("Raw pages kept (3 d TTL)", ui.rawPages.toString())
            }
        }
        item { dev.kinetic.designsystem.SectionLabel("Data types", trailing = "Tap a row for details") }
        items(ui.rows, key = { it.type.id }) { TypeRowView(it, ui.nowMs) }
        item { Spacer(Modifier.height(110.dp)) }
    }
}

@Composable
private fun TypeRowView(r: TypeRow, now: Long) {
    val c = Kinetic.colors
    var open by remember { mutableStateOf(false) }
    val color = when (r.status) {
        Status.OK -> c.ok; Status.STALE, Status.NO_DATA -> c.warn; Status.ERROR -> c.bad; Status.PENDING, Status.UNSUPPORTED -> c.textDim
    }
    Column(Modifier.fillMaxWidth().clip(Radius.tile).background(c.surface).border(1.dp, c.line, Radius.tile).pressable({ open = !open }, r.type.id, scale = 0.985f).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.type.id, style = KineticType.figure, color = c.text, modifier = Modifier.weight(1f))
            // Status is text plus colour, never colour alone.
            Text(r.status.label, style = KineticType.micro, color = color, modifier = Modifier.clip(Radius.pill).background(color.copy(alpha = 0.10f)).border(1.dp, color.copy(alpha = 0.3f), Radius.pill).padding(horizontal = 8.dp, vertical = 3.dp))
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${r.count}${if (r.compacted > 0) " +${r.compacted}m" else ""} rec", style = KineticType.figure, color = c.textDim, modifier = Modifier.width(120.dp))
            Text("newest ${age(r.newestMs, now)}", style = KineticType.figure, color = c.textDim, modifier = Modifier.weight(1f))
            WeekStrip(r.week)
        }
        if (open) {
            Spacer(Modifier.height(6.dp))
            Line("Last success", fmtTime(r.lastSuccessMs))
            Line("Oldest", fmtTime(r.oldestMs))
            Line("Backfill", r.backfill)
            Line("Filter", r.filter ?: "—")
            Line("Verified shape", if (r.type.verified) "yes (Phase 0)" else "from docs; unverified")
            r.lastError?.let { Line("Last error", it) }
        }
    }
}

@Composable
private fun WeekStrip(days: List<Boolean>) {
    val c = Kinetic.colors
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.semantics { contentDescription = "${days.count { it }} of 7 days have data" }) {
        days.forEach { has -> Box(Modifier.size(7.dp).clip(Radius.pill).then(if (has) Modifier.background(c.accent) else Modifier.border(1.dp, c.lineStrong, Radius.pill))) }
    }
    Text(" ${days.count { it }}/7", style = KineticType.figure, color = c.textDim)
}

@Composable
private fun Card(title: String, content: @Composable () -> Unit) {
    val c = Kinetic.colors
    dev.kinetic.designsystem.Card(Modifier.fillMaxWidth()) {
        Column {
            dev.kinetic.designsystem.Eyebrow(title)
            Spacer(Modifier.height(Space.s))
            content()
        }
    }
}

@Composable
private fun Line(k: String, v: String) {
    val c = Kinetic.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(k, style = KineticType.figure, color = c.textDim, modifier = Modifier.width(140.dp))
        Text(v, style = KineticType.figure, color = c.text, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Banner(text: String, color: Color) {
    Text(text, color = color, style = KineticType.label,
        modifier = Modifier.fillMaxWidth().clip(Radius.tile).background(color.copy(alpha = 0.08f)).border(1.dp, color.copy(alpha = 0.3f), Radius.tile).padding(14.dp))
}

private fun age(ms: Long?, now: Long): String {
    if (ms == null) return "—"
    val s = (now - ms) / 1000
    return when { s < 120 -> "${s}s"; s < 7200 -> "${s / 60}m"; s < 172_800 -> "${s / 3600}h"; else -> "${s / 86400}d" }
}
