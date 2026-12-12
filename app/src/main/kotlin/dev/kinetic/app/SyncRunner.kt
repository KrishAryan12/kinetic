package dev.kinetic.app

import dev.kinetic.health.AuthManager
import dev.kinetic.health.FakeHealthSource
import dev.kinetic.health.FakeWriter
import dev.kinetic.health.WriteBackEngine
import dev.kinetic.local.RoomWriteStore
import kotlinx.coroutines.flow.first
import android.util.Log
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withLock
import dev.kinetic.health.HealthApi
import dev.kinetic.health.SyncEngine
import dev.kinetic.local.DatabaseHolder
import dev.kinetic.local.RoomSyncStore
import dev.kinetic.local.Settings
import dev.kinetic.local.SyncRunEntity
import dev.kinetic.model.HealthType
import okhttp3.OkHttpClient
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** One sync pass: Google Health (or the fake generator) -> encrypted Room, then tiered retention, then the widget. */
@Singleton
class SyncRunner @Inject constructor(
    private val holder: DatabaseHolder,
    private val settings: Settings,
    private val auth: AuthManager,
    private val http: OkHttpClient,
    private val widget: WidgetUpdater,
    private val heart: HeartWatch,
) {
    /** One pass at a time: the minute pulse, the 15-minute worker and a manual sync never overlap. */
    private val lock = Mutex()

    /** The sync running now, for the "syncing" hint and pull to refresh. */
    private val _busy = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val busy: kotlinx.coroutines.flow.StateFlow<String?> = _busy
    /** New records from the last live pass, for pull to refresh's result line. */
    @Volatile var lastLiveRecords = 0; private set

    /** Types that change through the day; synced every minute while Kinetic is open and every 15 min otherwise. */
    private val liveTypes = listOf(HealthType.HEART_RATE, HealthType.STEPS, HealthType.DISTANCE, HealthType.TOTAL_CALORIES, HealthType.ACTIVE_ZONE_MINUTES)

    /**
     * Light pass over [liveTypes] only: no backfill, no raw payloads, no retention. Signed-out or consent-needed
     * states are left for the full sync (this never prompts). Returns false when it was skipped.
     */
    suspend fun live(trigger: String): Boolean {
        // A full sync already covers these types and refreshes the widget at its end; never queue behind it (queued
        // live jobs used to run past their time limit, and Android then restricts the app's background work).
        if (!lock.tryLock()) { Log.i(TAG, "live:$trigger skipped, full sync running"); return false }
        _busy.value = trigger
        try {
            return withTimeoutOrNull(LIVE_BUDGET_MS) { liveLocked(trigger).ok } ?: false.also { Log.w(TAG, "live:$trigger timed out") }
        } finally { _busy.value = null; lock.unlock() }
    }

    /** What a pull to refresh got. */
    sealed interface Pull {
        data class Done(val records: Int, val failedTypes: Int, val error: String?) : Pull
        data object SignIn : Pull
        data object StillBusy : Pull
        data object TimedOut : Pull
    }

    /**
     * Pull to refresh. Unlike [live], it waits for a pass already running (the minute pulse, or a full sync, which
     * is time-boxed) and then fetches, instead of giving up: pulling while anything else synced used to say
     * "Couldn't reach Google Health" though nothing was wrong.
     */
    suspend fun pull(): Pull {
        val got = withTimeoutOrNull(PULL_WAIT_MS) { lock.lock(); true } ?: return Pull.StillBusy
        check(got)
        _busy.value = "pull"
        try {
            val o = withTimeoutOrNull(LIVE_BUDGET_MS) { liveLocked("pull") } ?: return Pull.TimedOut
            if (o.consent || o.authRequired) return Pull.SignIn
            lastLiveRecords = o.records
            return Pull.Done(o.records, o.failed, o.error)
        } finally { _busy.value = null; lock.unlock() }
    }

    /** When the last full (not live) sync finished. */
    suspend fun lastFullSyncMs(): Long? = runCatching { holder.get(settings.isFake()).dao().lastFullSync() }.getOrNull()

    private data class LiveOutcome(val records: Int, val failed: Int, val error: String?, val authRequired: Boolean, val consent: Boolean) {
        val ok get() = !authRequired && !consent
    }

    private suspend fun liveLocked(trigger: String): LiveOutcome {
        val t0 = System.currentTimeMillis()
        val fake = settings.isFake()
        // A fresh process starts Unknown and signs in silently on the first token; only a pending consent stops us.
        Log.i(TAG, "live:$trigger start")
        if (!fake && auth.state.value is dev.kinetic.health.AuthState.NeedsConsent) { Log.i(TAG, "live:$trigger skipped, consent needed"); return LiveOutcome(0, 0, null, false, true) }
        // In the background Android may stop this job mid-fetch and freeze the process. Repaint the widget from what's
        // already stored first, so it never shows older data than the database has.
        val db = holder.get(fake) // first: every repository flow waits for an open database
        if (trigger != "foreground") runCatching { widget.refresh() }
        val store = RoomSyncStore(db)
        val source = if (fake) FakeHealthSource(ZoneId.systemDefault()) else HealthApi(http, { auth.token() }, onUnauthorized = { auth.invalidate() })
        val engine = SyncEngine(source, store, { ZoneId.systemDefault() }, { System.currentTimeMillis() })
        // 90 minutes, not the full sync's 6 hours: re-fetching 6 h of heart rate every minute was thousands of
        // points parsed and rewritten into the encrypted database each time. The hourly full sync keeps the 6 h net.
        val rep = engine.run(liveTypes, backfillChunks = 0, storeRaw = false, sampleOverlapMs = LIVE_OVERLAP_MS)
        val records = rep.results.sumOf { it.records }
        lastLiveRecords = records
        db.dao().insertRun(SyncRunEntity(startedMs = rep.startedMs, finishedMs = rep.finishedMs, trigger = "live:$trigger", fake = fake,
            records = records, errorCount = rep.errors.size, authRequired = rep.authRequired, summary = "$records records (live)"))
        db.dao().pruneLiveRuns(System.currentTimeMillis() - 86_400_000L)
        val t1 = System.currentTimeMillis()
        runCatching { widget.refresh() }
        heart.check()
        Log.i(TAG, "live:$trigger $records records, fetch ${t1 - t0} ms, widget ${System.currentTimeMillis() - t1} ms" + if (rep.errors.isNotEmpty()) ", errors: ${rep.errors.joinToString { "${it.type}: ${it.error}" }}" else "")
        return LiveOutcome(records, rep.errors.size, rep.errors.firstOrNull()?.error, rep.authRequired, false)
    }

    suspend fun run(trigger: String, backfillChunks: Int = 3): Boolean = lock.withLock {
        _busy.value = trigger
        try { runLocked(trigger, backfillChunks) } finally { _busy.value = null }
    }

    private suspend fun runLocked(trigger: String, backfillChunks: Int): Boolean {
        val fake = settings.isFake()
        val db = holder.get(fake)
        val store = RoomSyncStore(db)
        val source = if (fake) FakeHealthSource(ZoneId.systemDefault()) else HealthApi(http, { auth.token() }, onUnauthorized = { auth.invalidate() })
        val engine = SyncEngine(source, store, { ZoneId.systemDefault() }, { System.currentTimeMillis() })
        val t0 = System.currentTimeMillis()
        // Time-boxed under WorkManager's 10-minute limit. Progress is saved per type, so a cut-short run resumes.
        val rep = withTimeoutOrNull(if (trigger in FOREGROUND_TRIGGERS) FULL_BUDGET_MS else BACKGROUND_BUDGET_MS) { engine.run(HealthType.entries.toList(), backfillChunks = backfillChunks, storeRaw = true) }
            ?: dev.kinetic.health.SyncReport(t0, System.currentTimeMillis(), emptyList()).also { Log.w(TAG, "$trigger sync hit its time budget") }
        val wrote = write()
        val compacted = runCatching { store.applyRetention(System.currentTimeMillis()) }.getOrDefault(0)
        val records = rep.results.sumOf { it.records }
        val summary = buildString {
            append("$records records")
            if (rep.errors.isNotEmpty()) append(" · ${rep.errors.size} type errors")
            if (rep.authRequired) append(" · sign-in needed")
            if (compacted > 0) append(" · $compacted compacted")
            wrote?.let { w -> if (w.written + w.deleted + w.failed > 0) append(" · wrote ${w.written}, removed ${w.deleted}" + if (w.failed > 0) ", ${w.failed} failed" else "") }
        }
        db.dao().insertRun(
            SyncRunEntity(
                startedMs = rep.startedMs, finishedMs = rep.finishedMs, trigger = trigger, fake = fake,
                records = records, errorCount = rep.errors.size, authRequired = rep.authRequired, summary = summary,
            )
        )
        runCatching { widget.refresh() }
        heart.check()
        Log.i(TAG, "$trigger sync $records records in ${System.currentTimeMillis() - t0} ms")
        return !rep.authRequired
    }

    private companion object {
        const val TAG = "Kinetic"
        const val LIVE_OVERLAP_MS = 90 * 60_000L
        const val LIVE_BUDGET_MS = 90_000L
        /** How long a pull waits for a running pass before saying so. */
        const val PULL_WAIT_MS = 45_000L
        const val FULL_BUDGET_MS = 7 * 60_000L
        /** Background runs are expedited jobs, which Android stops after a few minutes; stop cleanly before that. */
        const val BACKGROUND_BUDGET_MS = 150_000L
        val FOREGROUND_TRIGGERS = setOf("open", "manual", "after-consent")
    }

    /**
     * Write-back pass (only when the user turned it on). Uses a token with the write scopes, requested separately
     * so that declining write access never stops reading. Fake mode writes to an in-memory fake.
     */
    suspend fun write(): dev.kinetic.health.WriteReport? {
        if (!settings.writeBack.first()) return null
        val fake = settings.isFake()
        val store = RoomWriteStore(holder.get(fake))
        val api = if (fake) FakeWriter() else HealthApi(http, { auth.writeToken() }, onUnauthorized = { auth.invalidate() })
        return WriteBackEngine(api, store, { System.currentTimeMillis() }).run()
    }
}
