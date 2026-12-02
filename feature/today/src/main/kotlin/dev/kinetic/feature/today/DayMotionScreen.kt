package dev.kinetic.feature.today

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.DayMotion
import dev.kinetic.analytics.DayMotionBuilder
import dev.kinetic.analytics.Moment
import dev.kinetic.analytics.MomentKind
import dev.kinetic.analytics.RouteShape
import dev.kinetic.analytics.Stage
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticColors
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.RouteCanvas
import dev.kinetic.designsystem.RouteData
import dev.kinetic.designsystem.RoundButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.reveal
import dev.kinetic.local.HealthRepository
import dev.kinetic.local.Settings
import dev.kinetic.local.TrackRepository
import dev.kinetic.model.HealthType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** A recorded route from that day, ready to draw. */
data class DayRoute(val logId: String, val title: String, val line: String, val data: RouteData)

data class DayUi(val date: LocalDate, val motion: DayMotion, val routes: List<DayRoute>, val isToday: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DayViewModel @Inject constructor(private val repo: HealthRepository, tracks: TrackRepository, settings: Settings) : ViewModel() {
    val date = MutableStateFlow(repo.today())
    private val minute = flow { while (true) { emit(System.currentTimeMillis()); delay(60_000) } }

    val ui: StateFlow<DayUi?> = date.flatMapLatest { d ->
        val s = repo.dayStartMs(d); val e = repo.dayStartMs(d.plusDays(1))
        val core = combine(repo.heartRate(s, e), repo.hourly(HealthType.STEPS, s), repo.nights(2, d.plusDays(1)), repo.sessions(s, e)) { hr, st, n, ses -> Core(hr, st, n, ses) }
        combine(core, repo.loadBaselines(), settings.stepGoal, tracks.between(s, e), minute) { c, b, goal, tr, now ->
            val m = DayMotionBuilder.build(s, e, now.coerceIn(s, e), c.hr, c.steps, c.nights, c.sessions, b.first, b.second, goal, ::clock)
            val routes = tr.mapNotNull { t ->
                val shape = RouteShape.of(t.analysis.points, 3.0) ?: return@mapNotNull null
                val col = Kinetic_strain
                val t0 = t.analysis.points.firstOrNull()?.t ?: s
                DayRoute(t.logId, dev.kinetic.analytics.Track.title(t.analysis.sport, Instant.ofEpochMilli(t0).atZone(ZoneId.systemDefault()).hour),
                    dev.kinetic.feature.today.trackLine(t.analysis.sport.label, t.analysis.distanceM, t.analysis.movingMs),
                    RouteData(shape.xs, shape.ys, shape.segStart, List(shape.xs.size) { col }))
            }
            DayUi(d, m, routes, d == repo.today())
        }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun shift(days: Long) { val n = date.value.plusDays(days); if (!n.isAfter(repo.today())) date.value = n }

    private data class Core(val hr: List<Pair<Long, Double>>, val steps: List<Double?>, val nights: List<dev.kinetic.analytics.SleepNight>, val sessions: List<dev.kinetic.analytics.RawSession>)

    companion object {
        private val Kinetic_strain = Color(0xFFC9A27E)
        fun clock(t: Long): String = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("H:mm"))
    }
}

fun trackLine(sport: String, distanceM: Double, movingMs: Long): String =
    "$sport · ${"%.2f".format(distanceM / 1000)} km · ${DayMotionBuilder.hm((movingMs / 60_000).toInt())}"

/** Zone colours, shared by the dial, legends and moments. Cool to hot. */
fun KineticColors.zone(z: Int): Color = when (z) { 0 -> sleep.copy(alpha = 0.55f); 1 -> sleep; 2 -> ok; 3 -> warn; 4 -> strain; 5 -> heart; else -> line }

fun KineticColors.stage(s: Stage): Color = when (s) { Stage.AWAKE -> stageAwake; Stage.REM -> stageRem; Stage.DEEP -> stageDeep; else -> stageLight }

// ---------- The dial ----------

/**
 * 24 hours as one ring, midnight at the top, clockwise. Outside: heart rate every 5 minutes as rays coloured by zone.
 * Middle: sleep stages, activities and meals. Inside: steps per hour. Sweeps in from midnight; drag to scrub.
 */
@Composable
fun DayDial(m: DayMotion, modifier: Modifier = Modifier, interactive: Boolean = true, selected: Long? = null, onSelect: (Long?) -> Unit = {}) {
    val c = Kinetic.colors
    val reduced = Kinetic.reducedMotion
    val sweep = remember(m.startMs) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(m.startMs) { if (!reduced) sweep.animateTo(1f, tween(1500, easing = FastOutSlowInEasing)) }
    val pulse by rememberInfiniteTransition(label = "now").animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "p")
    val haptic = LocalHapticFeedback.current
    val span = (m.endMs - m.startMs).toFloat()
    val nowF = ((m.nowMs - m.startMs) / span).coerceIn(0f, 1f)
    val hrMaxShown = m.hr.filterNotNull().maxOrNull()?.coerceAtLeast(120.0) ?: 160.0
    val stepMax = m.steps.filterNotNull().maxOrNull()?.coerceAtLeast(500.0) ?: 1000.0

    var lastHour by remember { mutableStateOf(-1) }
    fun pick(o: Offset, w: Float, h: Float) {
        val a = atan2(o.y - h / 2, o.x - w / 2) + PI / 2
        val f = (((a / (2 * PI)) % 1.0) + 1.0) % 1.0
        val t = m.startMs + (f * span).toLong()
        if (t > m.nowMs) return
        val hour = (f * 96).toInt() // tick every 15 min
        if (hour != lastHour) { lastHour = hour; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        onSelect(t)
    }

    Canvas(
        modifier.aspectRatio(1f)
            .semantics { contentDescription = "Your day as a 24-hour dial: heart rate, sleep, activities and steps" }
            .then(if (interactive) Modifier
                .pointerInput(m.startMs) { detectTapGestures(onTap = { o -> pick(o, size.width.toFloat(), size.height.toFloat()) }) }
                .pointerInput(m.startMs) { detectDragGestures(onDragEnd = { onSelect(null) }, onDragCancel = { onSelect(null) }) { ch, _ -> pick(ch.position, size.width.toFloat(), size.height.toFloat()) } }
            else Modifier)
    ) {
        val R = size.minDimension / 2
        val ctr = center
        val shown = sweep.value * nowF
        fun ang(f: Float) = (f * 360f) - 90f
        fun pt(f: Float, r: Float): Offset { val a = Math.toRadians(ang(f).toDouble()); return Offset(ctr.x + r * cos(a).toFloat(), ctr.y + r * sin(a).toFloat()) }

        // Faint ground: three guide rings and hour ticks.
        listOf(0.91f, 0.68f, 0.42f).forEach { drawCircle(c.line, R * it, ctr, style = Stroke(1f)) }
        for (h in 0 until 24) {
            val major = h % 6 == 0
            drawLine(if (major) c.lineStrong else c.line, pt(h / 24f, R * 0.385f), pt(h / 24f, R * (if (major) 0.42f else 0.405f)), 1.5f)
        }
        // Future part of today: a dashed hint.
        if (nowF < 1f) drawArc(c.line, ang(nowF), (1 - nowF) * 360f, false, Offset(ctr.x - R * 0.80f, ctr.y - R * 0.80f), Size(R * 1.60f, R * 1.60f),
            style = Stroke(1.5f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4f, 8f))))

        // Heart-rate rays (outer band 0.72R..0.90R).
        val ray = (2 * PI * R * 0.8f / DayMotion.BINS).toFloat() * 0.62f
        m.hr.forEachIndexed { i, v ->
            val f = (i + 0.5f) / DayMotion.BINS
            if (v == null || f > shown) return@forEachIndexed
            val k = ((v - 40) / (hrMaxShown - 40)).toFloat().coerceIn(0.04f, 1f)
            val col = c.zone(m.zone[i])
            drawLine(col.copy(alpha = 0.95f), pt(f, R * 0.72f), pt(f, R * (0.72f + 0.18f * k)), ray, StrokeCap.Round)
        }

        // Sleep, sessions (middle band ~0.62R).
        val box = { r: Float -> Offset(ctr.x - r, ctr.y - r) to Size(r * 2, r * 2) }
        val (o1, s1) = box(R * 0.60f)
        fun arc(a: Long, b: Long, col: Color, w: Float) {
            val fa = ((a - m.startMs) / span).coerceIn(0f, 1f); val fb = ((b - m.startMs) / span).coerceIn(0f, 1f).coerceAtMost(shown)
            if (fb > fa) drawArc(col, ang(fa), (fb - fa) * 360f, false, o1, s1, style = Stroke(w, cap = StrokeCap.Butt))
        }
        m.sleep.forEach { arc(it.startMs, it.endMs, c.stage(it.stage), R * 0.09f) }
        m.sessions.filter { it.kind == "exercise" }.forEach { arc(it.startMs, it.endMs, c.strain, R * 0.12f) }
        m.sessions.filter { it.kind == "nutrition-log" }.forEach { s ->
            val f = ((s.startMs - m.startMs) / span); if (f <= shown) { drawCircle(c.base, R * 0.05f, pt(f, R * 0.60f)); drawCircle(c.food, R * 0.035f, pt(f, R * 0.60f)) }
        }

        // Steps per hour (inner band 0.44R..0.56R), bars growing outward.
        m.steps.forEachIndexed { h, v ->
            val f0 = h / 24f + 0.004f; val f1 = (h + 1) / 24f - 0.004f
            if (v == null || f0 > shown) return@forEachIndexed
            val k = (v / stepMax).toFloat().coerceIn(0f, 1f)
            val r = R * (0.44f + 0.12f * k)
            val (o, sz) = box(R * 0.44f + (r - R * 0.44f) / 2)
            if (k > 0.01f) drawArc(Brush.sweepGradient(listOf(c.accentDeep, c.accent, c.accentHi), ctr), ang(f0), (minOf(f1, shown) - f0) * 360f, false, o, sz,
                style = Stroke((r - R * 0.44f).coerceAtLeast(1f)))
        }

        // Now: a hand and a pulse.
        if (sweep.value >= 0.999f && nowF < 1f) {
            val p = pt(nowF, R * 0.91f)
            drawLine(c.text.copy(alpha = 0.5f), pt(nowF, R * 0.40f), p, 1.5f)
            drawCircle(c.accent.copy(alpha = (1 - pulse) * 0.5f), R * (0.03f + 0.05f * pulse), p)
            drawCircle(c.accentHi, R * 0.022f, p)
        }
        // Scrubbed time.
        selected?.let { t ->
            val f = ((t - m.startMs) / span).coerceIn(0f, 1f)
            drawLine(c.accentHi, pt(f, R * 0.40f), pt(f, R * 0.91f), 2.5f, StrokeCap.Round)
            drawCircle(c.accentHi, R * 0.025f, pt(f, R * 0.91f))
        }
        dialLabels(ctr, R, c)
    }
}

private fun DrawScope.dialLabels(ctr: Offset, R: Float, c: KineticColors) {
    val paint = android.graphics.Paint().apply { color = android.graphics.Color.argb(150, 168, 164, 156); textSize = R * 0.058f; textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true }
    for (h in 0 until 24 step 3) {
        val s = if (h == 0) "00" else "$h"
        paint.alpha = if (h % 6 == 0) 170 else 90
        val a = Math.toRadians(h / 24.0 * 360 - 90); val r = R * 0.97f
        drawContext.canvas.nativeCanvas.drawText(s, ctr.x + r * cos(a).toFloat(), ctr.y + r * sin(a).toFloat() + paint.textSize / 3, paint)
    }
}

/** What the middle of the dial says: the scrubbed moment, or the day's headline. */
@Composable
fun DialCenter(m: DayMotion, selected: Long?, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    AnimatedContent(selected == null, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) }, modifier = modifier, label = "center") { idle ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (idle || selected == null) {
                Text("STEPS", style = KineticType.eyebrow, color = c.textFaint)
                Text(m.totalSteps?.let { "%,d".format(it.roundToInt()) } ?: "—", style = KineticType.figureLarge, color = c.text)
                Text(m.peakHr?.let { "peak ${it.second.roundToInt()} bpm" } ?: "drag the ring", style = KineticType.micro, color = c.textDim)
            } else {
                val i = m.binAt(selected)
                val hr = m.hr[i]
                Text(DayViewModel.clock(selected), style = KineticType.eyebrow, color = c.accent)
                Text(hr?.let { "${it.roundToInt()}" } ?: "—", style = KineticType.figureLarge, color = if (hr != null) c.zone(m.zone[i]) else c.textFaint)
                Text(if (hr != null) "bpm · " + zoneName(m.zone[i]) else "no heart rate", style = KineticType.micro, color = c.textDim)
                m.activityAt(selected)?.let { Text(it, style = KineticType.micro, color = c.text, maxLines = 1) }
            }
        }
    }
}

fun zoneName(z: Int): String = when (z) { 0 -> "resting"; 1 -> "zone 1 · easy"; 2 -> "zone 2 · fat burn"; 3 -> "zone 3 · aerobic"; 4 -> "zone 4 · threshold"; 5 -> "zone 5 · max"; else -> "" }

// ---------- Screen ----------

@Composable
fun DayMotionRoute(onBack: () -> Unit, onActivity: (String) -> Unit, vm: DayViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    val u = ui ?: return LoadingState("Drawing your day…")
    var sel by remember { mutableStateOf<Long?>(null) }
    DetailScaffold("Day in motion", onBack, glow = c.heart, eyebrow = u.date.format(DateTimeFormatter.ofPattern("EEEE · d MMMM"))) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().reveal(0)) {
            RoundButton("‹", "Previous day", { sel = null; vm.shift(-1) })
            Text(if (u.isToday) "Today so far" else u.date.format(DateTimeFormatter.ofPattern("d MMM yyyy")), style = KineticType.bodyStrong, color = c.text,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            RoundButton("›", "Next day", { sel = null; vm.shift(1) }, enabled = !u.isToday)
        }
        Spacer(Modifier.height(Space.m))
        Box(Modifier.fillMaxWidth().reveal(1), contentAlignment = Alignment.Center) {
            DayDial(u.motion, Modifier.fillMaxWidth(), selected = sel, onSelect = { sel = it })
            DialCenter(u.motion, sel, Modifier.width(150.dp))
        }
        Spacer(Modifier.height(Space.m))
        DialLegend(Modifier.reveal(2))
        Spacer(Modifier.height(Space.m))
        ZoneStrip(u.motion, Modifier.reveal(2))

        if (u.routes.isNotEmpty()) {
            SectionLabel("Where you went", Modifier.reveal(3), trailing = "Drawn on this phone, no map service")
            u.routes.forEach { r ->
                Card(Modifier.fillMaxWidth().padding(bottom = Space.s).reveal(3), onClick = { onActivity("l:${r.logId}") }, label = r.title, padding = 0.dp) {
                    Column {
                        RouteCanvas(r.data, Modifier.fillMaxWidth().height(180.dp), animate = true, description = r.title)
                        Column(Modifier.padding(Space.m)) {
                            Text(r.title, style = KineticType.bodyStrong, color = c.text)
                            Text(r.line, style = KineticType.micro, color = c.textDim)
                        }
                    }
                }
            }
        }

        SectionLabel("Moments", Modifier.reveal(4), trailing = if (u.motion.moments.isEmpty()) null else "${u.motion.moments.size} today")
        if (u.motion.moments.isEmpty()) Text("Nothing notable yet. Moments appear as your band syncs: waking, workouts, meals, your peak heart rate.",
            style = KineticType.body, color = c.textDim, modifier = Modifier.reveal(4))
        Moments(u.motion.moments, onActivity)
    }
}

@Composable
private fun DialLegend(modifier: Modifier) {
    val c = Kinetic.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        listOf("Heart" to c.heart, "Sleep" to c.stageLight, "Workout" to c.strain, "Meal" to c.food, "Steps" to c.accent).forEach { (k, col) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(Radius.pill).background(col))
                Text(" $k", style = KineticType.micro, color = c.textDim)
            }
        }
    }
}

/** Minutes in each zone as one proportional bar. */
@Composable
private fun ZoneStrip(m: DayMotion, modifier: Modifier) {
    val c = Kinetic.colors
    val total = m.zoneMinutes.sum()
    if (total == 0) return
    Card(modifier.fillMaxWidth(), padding = Space.m) {
        Column {
            Text("TIME IN HEART-RATE ZONES", style = KineticType.eyebrow, color = c.textFaint)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(10.dp).clip(Radius.pill)) {
                m.zoneMinutes.forEachIndexed { z, min -> if (min > 0) Box(Modifier.weight(min.toFloat()).fillMaxSize().background(c.zone(z))) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                m.zoneMinutes.forEachIndexed { z, min ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (z == 0) "Rest" else "Z$z", style = KineticType.micro, color = c.zone(z))
                        Text(DayMotionBuilder.hm(min).replace(" min", "m").replace(" h ", "h "), style = KineticType.micro, color = c.textDim)
                    }
                }
            }
        }
    }
}

@Composable
private fun Moments(ms: List<Moment>, onActivity: (String) -> Unit) {
    val c = Kinetic.colors
    ms.forEachIndexed { i, mo ->
        val col = when (mo.kind) {
            MomentKind.WAKE, MomentKind.SLEEP -> c.sleep; MomentKind.ACTIVITY -> c.strain; MomentKind.MEAL -> c.food
            MomentKind.PEAK -> c.heart; MomentKind.BUSIEST, MomentKind.GOAL -> c.accent; MomentKind.STILL -> c.textDim
        }
        val click = mo.key?.takeIf { mo.kind == MomentKind.ACTIVITY }?.let { k -> { onActivity(k) } }
        Row(Modifier.fillMaxWidth().reveal(4 + minOf(i, 6)).then(if (click != null) Modifier.padding(0.dp) else Modifier), verticalAlignment = Alignment.Top) {
            Text(DayViewModel.clock(mo.t), style = KineticType.label, color = c.textDim, modifier = Modifier.width(52.dp).padding(top = 2.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(20.dp)) {
                Box(Modifier.padding(top = 5.dp).size(10.dp).clip(Radius.pill).background(col))
                if (i < ms.size - 1) Box(Modifier.width(1.5.dp).height(38.dp).background(c.line))
            }
            Column(Modifier.weight(1f).padding(start = Space.s).then(if (click != null) Modifier.pointerInput(mo.key) { detectTapGestures { click() } } else Modifier)) {
                Text(mo.title + if (click != null) "  ›" else "", style = KineticType.bodyStrong, color = c.text)
                mo.detail?.let { Text(it, style = KineticType.micro, color = c.textDim) }
            }
        }
    }
}

/** Today's card: the dial small, the latest moments beside it. Tap for the full day. */
@Composable
fun DayMotionCard(onOpen: () -> Unit, modifier: Modifier = Modifier, vm: DayViewModel = hiltViewModel(key = "day-card")) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Kinetic.colors
    val u = ui ?: return
    Card(modifier.fillMaxWidth(), onClick = onOpen, label = "Open your day in motion", tint = c.heart) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
                DayDial(u.motion, Modifier.fillMaxSize(), interactive = false)
                Text(u.motion.totalSteps?.let { if (it >= 1000) "%.1fk".format(it / 1000) else "${it.roundToInt()}" } ?: "—", style = KineticType.bodyStrong, color = c.text)
            }
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f)) {
                Text("DAY IN MOTION", style = KineticType.eyebrow, color = c.heart)
                Spacer(Modifier.height(4.dp))
                val last = u.motion.moments.takeLast(3)
                if (last.isEmpty()) Text("Your day, drawn as it happens", style = KineticType.label, color = c.textDim)
                last.forEach { mo ->
                    Text("${DayViewModel.clock(mo.t)}  ${mo.title}", style = KineticType.label, color = c.text, maxLines = 1)
                }
                Spacer(Modifier.height(4.dp))
                Text("Tap to explore ›", style = KineticType.micro, color = c.textFaint)
            }
        }
    }
}
