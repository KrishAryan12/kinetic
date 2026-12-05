package dev.kinetic.feature.log

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.Pace
import dev.kinetic.analytics.Sport
import dev.kinetic.analytics.Track
import dev.kinetic.analytics.TrackCodec
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Eyebrow
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.RouteCanvas
import dev.kinetic.designsystem.ScreenHeader
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SelectChip
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.pressable
import dev.kinetic.local.HealthRepository
import dev.kinetic.local.TrackEntity
import dev.kinetic.local.TrackRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RecordViewModel @Inject constructor(
    val session: RecordSession,
    private val tracks: TrackRepository,
    private val trips: dev.kinetic.local.TripRepository,
    repo: HealthRepository,
) : ViewModel() {
    val state: StateFlow<RecState> = session.state

    /** The live route, recomputed off the main thread at most once per new fix. */
    val route: StateFlow<RouteView?> = session.state.map { it.version to it.route }.distinctUntilChanged { a, b -> a.first == b.first }
        .conflate()
        .onEach { (_, pts) -> if (pts.size > 1500) kotlinx.coroutines.delay(3_000) }
        .map { (_, pts) -> if (pts.size < 2) null else liveRoute(pts, Track.analyze(pts, session.state.value.sport, session.state.value.baro)) }
        .flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Latest heart rate from the band (via Google Health) since the recording started. */
    val heart: StateFlow<Pair<Long, Double>?> = session.state.map { it.startMs }.distinctUntilChanged().flatMapLatest { s ->
        if (s == null) flowOf(null) else repo.heartRate(s - 5 * 60_000L, s + 12 * 3_600_000L).map { it.lastOrNull() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The road trip new rides join, if one is on. */
    val activeTrip: StateFlow<dev.kinetic.local.TripEntity?> = trips.active.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** An unfinished recording left by a crash or a killed app. */
    val draft = MutableStateFlow<TrackEntity?>(null)

    init {
        viewModelScope.launch { if (!session.state.value.active) draft.value = tracks.draft() }
    }

    fun saveDraft(onSaved: (String) -> Unit) {
        val d = draft.value ?: return
        viewModelScope.launch {
            val sport = Sport.of(d.sport) ?: Sport.RUN
            val pts = runCatching { TrackCodec.decode(d.points) }.getOrNull()
            val id = if (pts != null && pts.size >= 2) runCatching { tracks.finish(d.id, sport, d.baro, pts, null, null, null) }.getOrNull() else null
            if (id == null) tracks.discard(d.id) else runCatching { trips.attachToActive(d.id) }
            draft.value = null
            id?.let(onSaved)
        }
    }

    fun discardDraft() { val d = draft.value ?: return; viewModelScope.launch { tracks.discard(d.id); draft.value = null } }
}

@Composable
fun RecordRoute(onBack: () -> Unit, onSaved: (logId: String) -> Unit, onTrips: () -> Unit = {}, vm: RecordViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    fun granted() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var hasLocation by remember { mutableStateOf(granted()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { hasLocation = granted() }
    val perms = remember {
        buildList { add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION); if (android.os.Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS) }.toTypedArray()
    }

    // GPS warms up as soon as the screen opens (with permission), so it's usually locked by the time you press Start.
    LaunchedEffect(hasLocation) { if (hasLocation && s.phase == RecPhase.IDLE) vm.session.prepare(s.sport) }
    DisposableEffect(Unit) { onDispose { vm.session.cancelPrepare() } }
    // Keep the screen on while recording so a glance shows your numbers.
    val view = LocalView.current
    DisposableEffect(s.active) { view.keepScreenOn = s.active; onDispose { view.keepScreenOn = false } }

    val c = Kinetic.colors
    Box(Modifier.fillMaxSize().background(c.base)) {
        AnimatedContent(s.active || s.phase == RecPhase.SAVING, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) }, label = "rec") { recording ->
            if (recording) Recording(vm, onSaved) else Setup(vm, s, hasLocation, onBack, { ask.launch(perms) }, onSaved, onTrips)
        }
    }
}

@Composable
private fun Setup(vm: RecordViewModel, s: RecState, hasLocation: Boolean, onBack: () -> Unit, askPermission: () -> Unit, onSaved: (String) -> Unit, onTrips: () -> Unit) {
    val c = Kinetic.colors
    val draft by vm.draft.collectAsStateWithLifecycle()
    var waitedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(s.phase) { val t0 = System.currentTimeMillis(); while (true) { kotlinx.coroutines.delay(1000); waitedMs = System.currentTimeMillis() - t0 } }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
        ScreenHeader("Record", onBack, eyebrow = "GPS · on this phone only")

        draft?.let { d ->
            val sport = Sport.of(d.sport) ?: Sport.RUN
            Card(Modifier.fillMaxWidth().padding(top = Space.m), tint = c.warn) {
                Column {
                    Text("Unfinished ${sport.label.lowercase()}", style = KineticType.bodyStrong, color = c.text)
                    Text("${Pace.km(d.distanceM)} km · ${Pace.clock(d.movingMs)} moving. Kinetic was closed before it was saved.", style = KineticType.label, color = c.textDim)
                    Spacer(Modifier.height(Space.m))
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        PrimaryButton("Save it", { vm.saveDraft(onSaved) }, Modifier.weight(1f))
                        SecondaryButton("Discard", { vm.discardDraft() }, Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(Modifier.height(Space.xl))
        GpsRadar(s, hasLocation, Modifier.fillMaxWidth().height(230.dp))
        Spacer(Modifier.height(Space.l))
        Text(
            when {
                !hasLocation -> "Kinetic needs your location while you record. Only while you record, and your routes never leave this phone."
                s.error?.isNotBlank() == true -> s.error
                s.gpsReady -> "GPS locked · ±${s.accuracyM?.toInt()} m"
                s.accuracyM != null -> "Finding GPS · ±${s.accuracyM.toInt()} m"
                else -> "Finding GPS… a clear view of the sky helps"
            },
            style = KineticType.label, color = if (s.gpsReady) c.ok else c.textDim, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(Space.xl))
        Eyebrow("Activity")
        Spacer(Modifier.height(Space.s))
        // Two rows: on foot, then on wheels (a bicycle and a motorcycle are clearly different choices).
        listOf(listOf(Sport.RUN, Sport.WALK, Sport.HIKE), listOf(Sport.RIDE, Sport.MOTO)).forEachIndexed { i, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.fillMaxWidth().padding(top = if (i == 0) 0.dp else Space.s)) {
                row.forEach { sp -> SelectChip(sp.label, s.sport == sp, { vm.session.setSport(sp) }, Modifier.weight(1f), color = c.accent) }
            }
        }
        if (s.sport.motor) Text("Speed, lean, corners, climbs and stops. Not counted as exercise.", style = KineticType.micro, color = c.textFaint, modifier = Modifier.padding(top = Space.s))
        if (s.sport == Sport.RIDE || s.sport == Sport.MOTO) {
            val trip by vm.activeTrip.collectAsStateWithLifecycle()
            Spacer(Modifier.height(Space.m))
            dev.kinetic.designsystem.Card(Modifier.fillMaxWidth(), onClick = onTrips, label = "Road trips", padding = Space.m, tint = if (trip != null) c.accent else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(trip?.let { "Joins road trip: ${it.name}" } ?: "Road trip", style = KineticType.bodyStrong, color = c.text)
                        Text(if (trip != null) "This ride is added when you save it" else "Group rides across days into one map", style = KineticType.micro, color = c.textFaint)
                    }
                    Text("›", style = KineticType.headline, color = c.textDim)
                }
            }
        }
        Spacer(Modifier.height(Space.xxl))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (!hasLocation) PrimaryButton("Allow location", askPermission, Modifier.fillMaxWidth())
            else {
                val ready = s.gpsReady || waitedMs > 25_000
                StartButton(ready) { vm.session.start() }
            }
        }
        if (hasLocation && !s.gpsReady && waitedMs > 25_000) Text("Starting without a lock: the first few hundred metres may be rough.", style = KineticType.micro, color = c.textFaint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = Space.m))
        Spacer(Modifier.height(Space.xxl))
    }
}

/** Concentric rings that sweep while searching and settle into a steady glow once GPS locks. */
@Composable
private fun GpsRadar(s: RecState, enabled: Boolean, modifier: Modifier) {
    val c = Kinetic.colors
    val t = rememberInfiniteTransition(label = "radar")
    val k by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "k")
    val ready = s.gpsReady
    Canvas(modifier.semantics { contentDescription = if (ready) "GPS locked" else "Finding GPS" }) {
        val center = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension / 2 * 0.92f
        for (i in 1..4) drawCircle(c.line, r * i / 4, center, style = Stroke(1.dp.toPx()))
        if (!enabled) return@Canvas
        val col = if (ready) c.ok else c.accent
        if (!ready) for (i in 0..2) {
            val p = (k + i / 3f) % 1f
            drawCircle(col.copy(alpha = (1 - p) * 0.5f), r * p, center, style = Stroke(1.5.dp.toPx()))
        } else drawCircle(col.copy(alpha = 0.12f + 0.06f * kotlin.math.sin(k * 6.283f)), r * 0.55f, center)
        // Accuracy disc: smaller as the fix tightens.
        s.accuracyM?.let { a -> drawCircle(col.copy(alpha = 0.18f), (r * (a / 60f).coerceIn(0.08f, 1f)), center) }
        drawCircle(c.base, 9.dp.toPx(), center); drawCircle(col, 6.dp.toPx(), center)
    }
}

@Composable
private fun StartButton(ready: Boolean, onStart: () -> Unit) {
    val c = Kinetic.colors
    val haptic = LocalHapticFeedback.current
    Box(
        Modifier.size(132.dp).clip(CircleShape)
            .background(if (ready) c.accentBrush else androidx.compose.ui.graphics.SolidColor(c.surfaceHigh))
            .pressable({ if (ready) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onStart() } }, "Start recording", enabled = ready),
        contentAlignment = Alignment.Center,
    ) { Text("Start", style = KineticType.headline, color = if (ready) c.base else c.textFaint) }
}

@Composable
private fun Recording(vm: RecordViewModel, onSaved: (String) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val route by vm.route.collectAsStateWithLifecycle()
    val heart by vm.heart.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(250) } }
    val paused = s.phase == RecPhase.PAUSED
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = Space.gutter)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Space.l)) {
            val dot = if (paused) c.warn else if (s.gpsReady) c.ok else c.bad
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(Space.s))
            Text(
                when { s.phase == RecPhase.SAVING -> "Saving…"; paused -> "Paused"; s.autoPaused -> "Auto-paused"; else -> s.sport.verb },
                style = KineticType.eyebrow, color = c.textDim, modifier = Modifier.weight(1f),
            )
            Text(Pace.clock(s.elapsedMs(now)), style = KineticType.figure, color = c.textDim)
        }

        if (s.sport.motor) MotoLive(s, paused) else {
        // Hero: distance.
        Column(Modifier.fillMaxWidth().padding(top = Space.l), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Pace.km(s.distanceM), style = KineticType.display, color = if (paused) c.textDim else c.text)
            Text("kilometres", style = KineticType.eyebrow, color = c.textFaint)
        }

        Spacer(Modifier.height(Space.l))
        Row(Modifier.fillMaxWidth()) {
            val pace = s.sport.usesPace
            BigStat(if (pace) "Pace" else "Speed", if (pace) Pace.paceOf(s.speedMps) else Pace.speed(s.speedMps), if (pace) "/km now" else "km/h now", Modifier.weight(1f))
            BigStat("Average", if (pace) Pace.paceOf(s.avgSpeedMps) else Pace.speed(s.avgSpeedMps), if (pace) "/km" else "km/h", Modifier.weight(1f))
        }
        Spacer(Modifier.height(Space.m))
        Row(Modifier.fillMaxWidth()) {
            BigStat("Moving", Pace.clock(s.movingMs), "time", Modifier.weight(1f))
            BigStat("Climb", s.gainM.toInt().toString(), "m up", Modifier.weight(1f))
            val hr = heart?.takeIf { now - it.first < 10 * 60_000L }
            BigStat("Heart", hr?.second?.toInt()?.toString() ?: "–", hr?.let { "bpm · ${((now - it.first) / 60_000).coerceAtLeast(0)} min ago" } ?: "from your band", Modifier.weight(1f), c.heart)
        }
        }

        Spacer(Modifier.height(Space.l))
        Card(Modifier.fillMaxWidth().weight(1f), padding = 0.dp) {
            RouteCanvas(route?.data, Modifier.fillMaxSize(), route?.marks.orEmpty(), animate = false, live = !paused, dim = paused, description = "Your route so far")
        }
        s.splits.lastOrNull()?.let { sp ->
            Text("Km ${sp.index} " + (if (s.sport.usesPace) "in ${Pace.pace(sp.paceSecPerKm)}" else "at ${Pace.speed(sp.distanceM / (sp.movingMs / 1000.0).coerceAtLeast(1.0))} km/h") + (sp.elevDeltaM?.let { "  ·  ${if (it >= 0) "+" else ""}${it.toInt()} m" } ?: ""), style = KineticType.label, color = c.textDim, modifier = Modifier.padding(top = Space.s))
        }

        Spacer(Modifier.height(Space.l))
        AnimatedContent(paused, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "controls") { p ->
            Row(Modifier.fillMaxWidth().padding(bottom = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.m, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                if (!p) RoundControl("Pause", c.surfaceHigh, c.text) { vm.session.pause() }
                else {
                    RoundControl("Resume", c.accent, c.base) { vm.session.resume() }
                    HoldToFinish { scope.launch { vm.session.finish()?.let(onSaved) } }
                }
            }
        }
    }
}

/** A motorcycle's live view: speed is the hero; distance, top speed, altitude and climb underneath. */
@Composable
private fun MotoLive(s: RecState, paused: Boolean) {
    val c = Kinetic.colors
    Column(Modifier.fillMaxWidth().padding(top = Space.l), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(s.speedMps?.let { "%.0f".format(it * 3.6) } ?: "0", style = KineticType.display, color = if (paused) c.textDim else c.text)
        Text("km/h", style = KineticType.eyebrow, color = c.textFaint)
    }
    Spacer(Modifier.height(Space.l))
    Row(Modifier.fillMaxWidth()) {
        BigStat("Distance", Pace.km(s.distanceM), "km", Modifier.weight(1f))
        BigStat("Top", Pace.speed(s.topSpeedMps).substringBefore('.'), "km/h", Modifier.weight(1f), c.accent)
        BigStat("Average", Pace.speed(s.avgSpeedMps), "km/h moving", Modifier.weight(1f))
    }
    Spacer(Modifier.height(Space.m))
    Row(Modifier.fillMaxWidth()) {
        BigStat("Riding", Pace.clock(s.movingMs), "moving time", Modifier.weight(1f))
        BigStat("Altitude", s.altitudeM?.let { "%,d".format(it.toInt()) } ?: "–", "m above sea", Modifier.weight(1f))
        BigStat("Climb", s.gainM.toInt().toString(), "m up", Modifier.weight(1f))
    }
}

@Composable
private fun BigStat(label: String, value: String, unit: String, modifier: Modifier, color: Color = Kinetic.colors.text) {
    val c = Kinetic.colors
    Column(modifier) {
        Text(label, style = KineticType.eyebrow, color = c.textFaint)
        Text(value, style = KineticType.figureLarge, color = color, maxLines = 1)
        Text(unit, style = KineticType.micro, color = c.textFaint, maxLines = 1)
    }
}

@Composable
private fun RoundControl(label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(Modifier.size(92.dp).clip(CircleShape).background(bg).pressable({ haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick() }, label), contentAlignment = Alignment.Center) {
        Text(label, style = KineticType.button, color = fg)
    }
}

/** Press and hold for a second to finish, so a stray tap in a pocket never ends a run. */
@Composable
private fun HoldToFinish(onFinish: () -> Unit) {
    val c = Kinetic.colors
    val haptic = LocalHapticFeedback.current
    val p = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        Modifier.size(92.dp).clip(CircleShape).background(c.surfaceHigh)
            .semantics { contentDescription = "Hold to finish" }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val job = scope.launch { p.animateTo(1f, tween(900, easing = LinearEasing)); haptic.performHapticFeedback(HapticFeedbackType.LongPress); onFinish() }
                    tryAwaitRelease()
                    if (p.value < 1f) { job.cancel(); scope.launch { p.animateTo(0f, tween(200)) } }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawArc(c.bad, -90f, 360f * p.value, false, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round), topLeft = Offset(3.dp.toPx(), 3.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width - 6.dp.toPx(), size.height - 6.dp.toPx()))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Finish", style = KineticType.button, color = c.text)
            Text("hold", style = KineticType.micro, color = c.textFaint)
        }
    }
}
