package dev.kinetic.feature.log

import android.Manifest
import android.content.pm.PackageManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.Live
import dev.kinetic.ble.FoundDevice
import dev.kinetic.ble.HeartRateBle
import dev.kinetic.ble.HrParser
import dev.kinetic.ble.Link
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.pressable
import dev.kinetic.local.HealthRepository
import dev.kinetic.local.LogRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LiveUi(
    val devices: List<FoundDevice> = emptyList(), val scanning: Boolean = false,
    val link: Link = Link.Idle, val bpm: Int? = null, val contact: Boolean? = null,
    val recent: List<Int> = emptyList(), val session: Live.Session? = null,
    val rest: Double? = null, val max: Double? = null, val saved: String? = null,
)

@HiltViewModel
class LiveViewModel @Inject constructor(private val ble: HeartRateBle, private val repo: HealthRepository, private val logs: LogRepository) : ViewModel() {
    val ui = MutableStateFlow(LiveUi())
    private var scanJob: Job? = null
    private var linkJob: Job? = null

    init { viewModelScope.launch { val (r, m) = repo.loadBaselines().first(); ui.value = ui.value.copy(rest = r, max = m) } }

    /**
     * Heart rate synced from Google Health over the last 3 hours, re-read every minute. Shown when the band isn't
     * streaming over Bluetooth (the Fitbit Air may not offer the standard heart-rate service), so this screen always
     * has a number. Kinetic syncs it every minute while open.
     */
    val synced: kotlinx.coroutines.flow.StateFlow<List<Pair<Long, Double>>> =
        kotlinx.coroutines.flow.flow { while (true) { emit(System.currentTimeMillis()); kotlinx.coroutines.delay(60_000) } }
            .let { tick -> @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class) tick.flatMapLatest { now -> repo.heartRate(now - 3 * 3_600_000L, now + 60_000) } }
            .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptyList())

    fun bluetoothOn() = ble.available()

    fun scan() {
        scanJob?.cancel()
        ui.value = ui.value.copy(scanning = true, devices = emptyList())
        scanJob = viewModelScope.launch {
            ble.scan().catch { ui.value = ui.value.copy(scanning = false, link = Link.Failed(it.message ?: "Scan failed")) }
                .collect { ui.value = ui.value.copy(devices = it) }
        }
        viewModelScope.launch { kotlinx.coroutines.delay(20_000); if (ui.value.scanning) stopScan() }
    }

    private fun stopScan() { scanJob?.cancel(); ui.value = ui.value.copy(scanning = false) }

    fun connect(address: String) {
        stopScan(); linkJob?.cancel()
        linkJob = viewModelScope.launch {
            ble.connect(address).collect { (link, m) ->
                val u = ui.value
                if (m == null) { ui.value = u.copy(link = link); return@collect }
                val s = u.session?.let { Live.add(it, m.bpm, m.atMs, m.rrMs, u.rest, u.max) }
                ui.value = u.copy(link = link, bpm = m.bpm, contact = m.contact, recent = (u.recent + m.bpm).takeLast(120), session = s)
            }
        }
    }

    fun disconnect() { linkJob?.cancel(); ui.value = ui.value.copy(link = Link.Idle, bpm = null) }
    fun startSession() { ui.value = ui.value.copy(session = Live.start(System.currentTimeMillis()), saved = null) }
    fun discard() { ui.value = ui.value.copy(session = null) }

    /** Saves the session as an activity log with a summary in its notes. The raw readings aren't kept. */
    fun save(type: String) = viewModelScope.launch {
        val s = ui.value.session ?: return@launch
        val end = s.lastMs ?: System.currentTimeMillis()
        if (end - s.startMs < 60_000) { ui.value = ui.value.copy(saved = "Too short to save (under a minute)."); return@launch }
        val zones = s.zoneMs.mapIndexed { i, ms -> "Z${i + 1} ${ms / 60_000}m" }.joinToString(" · ")
        val hrv = HrParser.rmssd(s.rr)?.let { " · RMSSD ${it.toInt()} ms" } ?: ""
        val note = "Live HR: avg ${s.avg?.toInt()} bpm, peak ${s.peak} bpm$hrv\n$zones"
        logs.save(null, dev.kinetic.health.LogKind.ACTIVITY, type, null, s.startMs, end, notes = note)
        ui.value = ui.value.copy(session = null, saved = "Saved as an activity. $note")
    }

    override fun onCleared() { scanJob?.cancel(); linkJob?.cancel() }
}

@Composable
fun LiveRoute(onBack: () -> Unit, vm: LiveViewModel = hiltViewModel()) {
    val u by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    val ctx = LocalContext.current
    val perms = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    fun granted() = perms.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> if (r.values.all { it }) vm.scan() }
    // Keep the screen on while a session runs.
    val view = LocalView.current
    DisposableEffect(u.session != null) { view.keepScreenOn = u.session != null; onDispose { view.keepScreenOn = false } }
    // Buzz once when entering zone 5.
    val zone = u.bpm?.let { Live.zone(it, u.rest, u.max) }
    DisposableEffect(zone) {
        if (zone == 4 && u.session != null) runCatching { ctx.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)) }
        onDispose { }
    }

    Column(Modifier.fillMaxSize().background(c.base).verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
        dev.kinetic.designsystem.ScreenHeader("Live heart rate", onBack, eyebrow = "Log")
        u.saved?.let { Text(it, style = KineticType.label, color = c.textDim, modifier = Modifier.padding(top = Space.m)) }

        when (val l = u.link) {
            is Link.Connected -> {
                val zoneCol = if (zone == 4) c.accentHi else c.text
                val pulse by animateFloatAsState(if ((u.recent.size % 2) == 0) 1f else 0.96f, tween(180), label = "pulse")
                Box(Modifier.fillMaxWidth().padding(vertical = Space.xl), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // Scale, not font size, so the beat never re-lays out the screen.
                        Text(u.bpm?.toString() ?: "—", style = KineticType.display.copy(fontSize = 104.sp, lineHeight = 104.sp), color = zoneCol,
                            modifier = Modifier.graphicsLayer { scaleX = pulse; scaleY = pulse })
                        dev.kinetic.designsystem.Eyebrow(if (zone != null) "bpm · zone ${zone + 1}" else "bpm")
                        if (u.contact == false) Text("The band reports poor skin contact.", style = KineticType.micro, color = c.warn)
                    }
                }
                Spark(u.recent)
                Text("${l.name ?: "Band"} connected", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
                val s = u.session
                if (s == null) {
                    PrimaryButton("Start session", vm::startSession, Modifier.fillMaxWidth().padding(top = Space.m))
                    SecondaryButton("Disconnect", vm::disconnect, Modifier.fillMaxWidth().padding(top = Space.s))
                } else {
                    SectionLabel("Session", trailing = "%d:%02d".format(s.minutes.toInt(), ((s.minutes % 1) * 60).toInt()))
                    Card(Modifier.fillMaxWidth()) {
                        Column {
                            Row { Stat("Average", s.avg?.let { "${it.toInt()}" } ?: "—", Modifier.weight(1f)); Stat("Peak", "${s.peak}", Modifier.weight(1f)); Stat("RMSSD", HrParser.rmssd(s.rr)?.let { "${it.toInt()} ms" } ?: "—", Modifier.weight(1f)) }
                            Spacer(Modifier.height(Space.m))
                            val total = s.zoneMs.sum().coerceAtLeast(1)
                            s.zoneMs.forEachIndexed { i, ms ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                    Text("Z${i + 1}", style = KineticType.micro, color = c.textDim, modifier = Modifier.width(28.dp))
                                    Box(Modifier.weight(1f).height(8.dp).clip(Radius.pill).background(c.surfaceHigh)) {
                                        Box(Modifier.fillMaxWidth(ms.toFloat() / total).height(8.dp).background(c.accent.copy(alpha = 0.35f + 0.16f * i)))
                                    }
                                    Text("${ms / 60_000}:${"%02d".format((ms / 1000) % 60)}", style = KineticType.micro, color = c.textDim, modifier = Modifier.width(44.dp).padding(start = 6.dp))
                                }
                            }
                            if (u.rest == null || u.max == null) Text("Zones need a few days of synced heart rate first.", style = KineticType.micro, color = c.textFaint)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.padding(top = Space.m)) {
                        PrimaryButton("Save as badminton", { vm.save("BADMINTON") }, Modifier.weight(1f))
                        SecondaryButton("Save as other", { vm.save("OTHER") }, Modifier.weight(1f))
                    }
                    Text("Discard", style = KineticType.label, color = c.textDim, modifier = Modifier.pressable(vm::discard, "Discard session").padding(vertical = Space.m))
                }
            }
            else -> {
                SyncedHeart(vm, u)
                SectionLabel("Real-time over Bluetooth")
                Text("Streams heart rate straight from your band while this screen is open. Turn on heart-rate sharing on the band first, if it offers it. Nothing runs in the background.",
                    style = KineticType.body, color = c.textDim, modifier = Modifier.padding(top = Space.m))
                if (l is Link.Failed) Text(l.reason, style = KineticType.label, color = c.warn, modifier = Modifier.padding(top = Space.s))
                if (l is Link.Connecting) Text("Connecting…", style = KineticType.label, color = c.textDim, modifier = Modifier.padding(top = Space.s))
                PrimaryButton(if (u.scanning) "Looking for bands…" else "Find my band", {
                    when { !vm.bluetoothOn() -> vm.ui.value = u.copy(link = Link.Failed("Bluetooth is off.")); granted() -> vm.scan(); else -> ask.launch(perms) }
                }, Modifier.fillMaxWidth().padding(top = Space.m))
                u.devices.forEach { d ->
                    Card(Modifier.fillMaxWidth().padding(top = Space.s).pressable({ vm.connect(d.address) }, "Connect ${d.name ?: d.address}")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.name ?: "Unnamed heart-rate device", style = KineticType.bodyStrong, color = c.text, modifier = Modifier.weight(1f))
                            Text("${d.rssi} dBm", style = KineticType.micro, color = c.textFaint)
                        }
                    }
                }
                if (u.scanning && u.devices.isEmpty()) Text("Only devices that advertise the standard heart-rate service show up.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
            }
        }
        SectionLabel("One tap from anywhere")
        Text("Add Live HR to Quick Settings: swipe down from the top of the screen and it's there, even from the lock screen.", style = KineticType.label, color = c.textDim)
        var tileNote by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
        SecondaryButton("Add to Quick Settings", {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                val sbm = ctx.getSystemService(android.app.StatusBarManager::class.java)
                sbm?.requestAddTileService(android.content.ComponentName(ctx.packageName, "dev.kinetic.app.LiveTile"), "Live HR",
                    android.graphics.drawable.Icon.createWithResource(ctx.packageName, ctx.resources.getIdentifier("ic_tile_heart", "drawable", ctx.packageName)), ctx.mainExecutor) { r ->
                    tileNote = when (r) {
                        android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Added. Swipe down twice to see it."
                        android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "It's already in Quick Settings."
                        else -> "Not added. You can also tap the pencil in Quick Settings and drag \"Live HR\" in."
                    }
                }
            } else tileNote = "Open Quick Settings, tap the pencil and drag \"Live HR\" in."
        }, Modifier.fillMaxWidth().padding(top = Space.m))
        tileNote?.let { Text(it, style = KineticType.label, color = c.accent, modifier = Modifier.padding(top = Space.s)) }
        SectionLabel("How zones work")
        Text("Zones use your heart-rate reserve: (HR − resting) ÷ (max − resting). Z1 < 60 %, Z2 60–70, Z3 70–80, Z4 80–90, Z5 ≥ 90 %. Resting and max come from your synced data. Gaps over 5 s aren't counted. Live v${Live.VERSION}.",
            style = KineticType.micro, color = c.textFaint)
        Spacer(Modifier.height(110.dp))
    }
}

/** The latest synced reading, big, with its age and the last 3 hours. Always available, even without Bluetooth. */
@Composable
private fun SyncedHeart(vm: LiveViewModel, u: LiveUi) {
    val c = Kinetic.colors
    val pts by vm.synced.collectAsStateWithLifecycle()
    val now = System.currentTimeMillis()
    val last = pts.lastOrNull()
    val fresh = last != null && now - last.first < 2 * 3_600_000L
    Box(Modifier.fillMaxWidth().padding(top = Space.xl, bottom = Space.m), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (fresh) "${last!!.second.toInt()}" else "—", style = KineticType.display.copy(fontSize = 96.sp, lineHeight = 96.sp), color = if (fresh) c.text else c.textFaint)
            dev.kinetic.designsystem.Eyebrow(if (fresh) "bpm · synced " + dev.kinetic.designsystem.ageText(now - last!!.first) else "No synced reading in 2 h")
        }
    }
    dev.kinetic.designsystem.HrTrace(pts, now - 3 * 3_600_000L, now, u.rest, Modifier.fillMaxWidth().height(80.dp))
    Text("From Google Health, refreshed every minute while Kinetic is open. How fresh it is depends on how often your band syncs to your phone.",
        style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    val c = Kinetic.colors
    Column(modifier) {
        Text(value, style = KineticType.headline.copy(fontFeatureSettings = "tnum"), color = c.text)
        Text(label, style = KineticType.micro, color = c.textDim)
    }
}

@Composable
private fun Spark(v: List<Int>) {
    val c = Kinetic.colors
    Canvas(Modifier.fillMaxWidth().height(64.dp)) {
        if (v.size < 2) return@Canvas
        val lo = (v.min() - 5).toFloat(); val hi = (v.max() + 5).toFloat()
        val dx = size.width / 119f
        val off = 120 - v.size
        for (i in 1 until v.size) {
            fun p(j: Int) = Offset((off + j) * dx, size.height - (v[j] - lo) / (hi - lo) * size.height)
            drawLine(c.accent, p(i - 1), p(i), strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}
