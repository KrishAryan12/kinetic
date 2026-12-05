package dev.kinetic.feature.log

import dev.kinetic.analytics.Fix
import dev.kinetic.analytics.Split
import dev.kinetic.analytics.Sport
import dev.kinetic.analytics.TrackBuilder
import dev.kinetic.local.TrackRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Starts and stops the location service that feeds [RecordSession]. Implemented in the app module. */
interface RecordControl {
    fun startService()
    fun stopService()
}

enum class RecPhase { IDLE, ACQUIRING, RECORDING, PAUSED, SAVING }

data class RecState(
    val phase: RecPhase = RecPhase.IDLE,
    val sport: Sport = Sport.RUN,
    /** Last fix's accuracy (m), or null before the first fix. */
    val accuracyM: Float? = null,
    val lastFixMs: Long? = null,
    val startMs: Long? = null,
    /** Paused time so far, plus the start of the current pause. Elapsed = now - start - paused. */
    val pausedMs: Long = 0,
    val pausedAt: Long? = null,
    val distanceM: Double = 0.0,
    val movingMs: Long = 0,
    val gainM: Double = 0.0,
    val speedMps: Double? = null,
    val topSpeedMps: Double? = null,
    /** Current altitude above sea level (m), when known. */
    val altitudeM: Double? = null,
    val autoPaused: Boolean = false,
    val splits: List<Split> = emptyList(),
    /** The route so far (same list instance grows; [version] changes when it does). */
    val route: List<Fix> = emptyList(),
    val version: Int = 0,
    val baro: Boolean = false,
    val error: String? = null,
) {
    /** GPS good enough to start: a fix in the last 10 s within 20 m. */
    val gpsReady: Boolean get() = accuracyM != null && accuracyM <= 20f && lastFixMs != null && System.currentTimeMillis() - lastFixMs < 10_000
    val active: Boolean get() = phase == RecPhase.RECORDING || phase == RecPhase.PAUSED
    fun elapsedMs(now: Long): Long = startMs?.let { now - it - pausedMs - (pausedAt?.let { p -> now - p } ?: 0) }?.coerceAtLeast(0) ?: 0
    val avgSpeedMps: Double? get() = if (movingMs < 5_000 || distanceM < 20) null else distanceM / (movingMs / 1000.0)
}

/**
 * The recording in progress. Lives for the whole process (the service and the screen share it) and keeps a draft in
 * the database every 15 s, so a crash or a killed app never loses a run.
 */
@Singleton
class RecordSession @Inject constructor(
    private val tracks: TrackRepository,
    private val trips: dev.kinetic.local.TripRepository,
    private val control: RecordControl,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val _state = MutableStateFlow(RecState())
    val state: StateFlow<RecState> = _state.asStateFlow()

    private val fixLock = Any()
    private var builder: TrackBuilder? = null
    private var id: String = UUID.randomUUID().toString()
    private var draftJob: Job? = null
    @Volatile private var baroAlt: Double? = null
    @Volatile var hasBarometer = false
    /** GPS sea-level altitude minus barometric altitude, sampled on fixes with good vertical accuracy. */
    private val baroOffsets = ArrayList<Double>()

    /** Opens GPS so it can lock on while you pick a sport; nothing is recorded yet. */
    fun prepare(sport: Sport) {
        if (_state.value.active) return
        _state.update { it.copy(phase = RecPhase.ACQUIRING, sport = sport, error = null) }
        control.startService()
    }

    fun setSport(sport: Sport) { if (!_state.value.active) _state.update { it.copy(sport = sport) } }

    /** Leaves the screen without starting: GPS off. */
    fun cancelPrepare() {
        if (_state.value.phase == RecPhase.ACQUIRING) { _state.value = RecState(sport = _state.value.sport); control.stopService() }
    }

    fun start() {
        val s = _state.value
        if (s.active) return
        id = UUID.randomUUID().toString()
        synchronized(fixLock) { builder = TrackBuilder(s.sport, hasBarometer); baroOffsets.clear() }
        _state.update { it.copy(phase = RecPhase.RECORDING, startMs = System.currentTimeMillis(), pausedMs = 0, pausedAt = null, distanceM = 0.0, movingMs = 0, gainM = 0.0, topSpeedMps = null, splits = emptyList(), route = emptyList(), version = 0, baro = hasBarometer) }
        control.startService()
        draftJob?.cancel()
        draftJob = scope.launch { while (isActive) { delay(15_000); saveDraft() } }
    }

    fun pause() {
        _state.update { if (it.phase == RecPhase.RECORDING) it.copy(phase = RecPhase.PAUSED, pausedAt = System.currentTimeMillis(), speedMps = null) else it }
        scope.launch { saveDraft() }
    }

    fun resume() {
        synchronized(fixLock) { builder?.breakSegment() }
        _state.update { s -> if (s.phase == RecPhase.PAUSED) s.copy(phase = RecPhase.RECORDING, pausedMs = s.pausedMs + (s.pausedAt?.let { System.currentTimeMillis() - it } ?: 0), pausedAt = null) else s }
    }

    /** Saves the recording as an activity. Returns its log id, or null if there was nothing to save. */
    suspend fun finish(title: String? = null, rpe: Int? = null, notes: String? = null): String? = lock.withLock {
        val s = _state.value
        _state.update { it.copy(phase = RecPhase.SAVING) }
        draftJob?.cancel()
        control.stopService()
        val (b, offset) = synchronized(fixLock) { (builder to baroOffset()).also { builder = null } }
        if (b == null) { _state.value = RecState(sport = s.sport); return null }
        // The barometer gives clean climbs but drifts in absolute height with the weather; shift the whole ride by
        // one constant (median GPS offset) so heights are above sea level. A constant shift leaves climb unchanged.
        val pts = b.points.toList().let { l -> if (b.baro && offset != null) l.map { f -> f.copy(alt = f.alt?.plus(offset)) } else l }
        val logId = if (pts.size >= 2 && b.stats.distanceM >= 10) runCatching { tracks.finish(id, s.sport, b.baro, pts, title, rpe, notes) }.getOrNull() else null
        if (logId == null) runCatching { tracks.discard(id) } else runCatching { trips.attachToActive(id) }
        _state.value = RecState(sport = s.sport)
        logId
    }

    suspend fun discard() = lock.withLock {
        draftJob?.cancel(); control.stopService()
        runCatching { tracks.discard(id) }
        synchronized(fixLock) { builder = null }
        _state.value = RecState(sport = _state.value.sport)
    }

    private fun baroOffset(): Double? = baroOffsets.takeIf { it.size >= 5 }?.sorted()?.let { it[it.size / 2] }

    /**
     * From the service: a raw location fix. [mslAlt] is GPS height above sea level and [vAcc] its accuracy (m),
     * when the phone reports them.
     */
    fun onFix(t: Long, lat: Double, lon: Double, gpsAlt: Double?, acc: Float, mslAlt: Double? = null, vAcc: Float? = null) {
        _state.update { it.copy(accuracyM = acc, lastFixMs = System.currentTimeMillis()) }
        if (_state.value.phase != RecPhase.RECORDING) return
        synchronized(fixLock) {
            val b = builder ?: return
            val baro = baroAlt
            if (b.baro && baro != null && mslAlt != null && vAcc != null && vAcc <= 12f && baroOffsets.size < 2000) baroOffsets += mslAlt - baro
            val alt = if (b.baro) baro else (mslAlt ?: gpsAlt)
            if (!b.add(Fix(t, lat, lon, alt, acc))) return
            val st = b.stats
            val speed = b.currentSpeed()
            val shown = if (b.baro) baro?.let { a -> baroOffset()?.let { a + it } } ?: mslAlt else mslAlt ?: gpsAlt
            // The screen gets a snapshot: the builder's own list keeps growing on this thread.
            _state.update {
                it.copy(
                    distanceM = st.distanceM, movingMs = st.movingMs, gainM = st.gainM, speedMps = speed,
                    topSpeedMps = listOfNotNull(it.topSpeedMps, speed).maxOrNull(), altitudeM = shown,
                    autoPaused = !st.moving && st.distanceM > 0, splits = st.splits.toList(), route = b.points.toList(), version = it.version + 1,
                )
            }
        }
    }

    /** From the service: barometric altitude (m, relative; only differences matter). */
    fun onPressureAltitude(alt: Double) { baroAlt = baroAlt?.let { it + 0.2 * (alt - it) } ?: alt }

    fun onError(message: String) { _state.update { it.copy(error = message) } }

    private suspend fun saveDraft() {
        if (!_state.value.active) return
        val snap = synchronized(fixLock) { builder?.let { b -> Triple(b, b.points.toList(), Triple(b.stats.distanceM, b.stats.movingMs, b.stats.gainM)) } } ?: return
        val (b, pts, t) = snap
        runCatching { tracks.saveDraft(id, b.sport, b.baro, pts, t.first, t.second, t.third) }
    }
}
