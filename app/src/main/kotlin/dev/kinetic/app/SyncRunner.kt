package dev.kinetic.app

import dev.kinetic.health.AuthManager
import dev.kinetic.health.FakeHealthSource
import dev.kinetic.health.FakeWriter
import dev.kinetic.health.WriteBackEngine
import dev.kinetic.local.RoomWriteStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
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
) {
    /** One pass at a time: the minute pulse, the 15-minute worker and a manual sync never overlap. */
    private val lock = Mutex()

    /** Types that change through the day; synced every minute while Kinetic is open and every 15 min otherwise. */
    private val liveTypes = listOf(HealthType.HEART_RATE, HealthType.STEPS, HealthType.DISTANCE, HealthType.TOTAL_CALORIES, HealthType.ACTIVE_ZONE_MINUTES)

    /**
     * Light pass over [liveTypes] only: no backfill, no raw payloads, no retention. Signed-out or consent-needed
     * states are left for the full sync (this never prompts). Returns false when it was skipped.
     */
    suspend fun live(trigger: String): Boolean = lock.withLock {
        val fake = settings.isFake()
        // A fresh process starts Unknown and signs in silently on the first token; only a pending consent stops us.
        if (!fake && auth.state.value is dev.kinetic.health.AuthState.NeedsConsent) return@withLock false
        val db = holder.get(fake)
        val store = RoomSyncStore(db)
        val source = if (fake) FakeHealthSource(ZoneId.systemDefault()) else HealthApi(http, { auth.token() })
        val engine = SyncEngine(source, store, { ZoneId.systemDefault() }, { System.currentTimeMillis() })
        val rep = engine.run(liveTypes, backfillChunks = 0, storeRaw = false)
        val records = rep.results.sumOf { it.records }
        db.dao().insertRun(SyncRunEntity(startedMs = rep.startedMs, finishedMs = rep.finishedMs, trigger = "live:$trigger", fake = fake,
            records = records, errorCount = rep.errors.size, authRequired = rep.authRequired, summary = "$records records (live)"))
        db.dao().pruneLiveRuns(System.currentTimeMillis() - 86_400_000L)
        runCatching { widget.refresh() }
        !rep.authRequired
    }

    suspend fun run(trigger: String, backfillChunks: Int = 3): Boolean = lock.withLock { runLocked(trigger, backfillChunks) }

    private suspend fun runLocked(trigger: String, backfillChunks: Int): Boolean {
        val fake = settings.isFake()
        val db = holder.get(fake)
        val store = RoomSyncStore(db)
        val source = if (fake) FakeHealthSource(ZoneId.systemDefault()) else HealthApi(http, { auth.token() })
        val engine = SyncEngine(source, store, { ZoneId.systemDefault() }, { System.currentTimeMillis() })
        val rep = engine.run(HealthType.entries.toList(), backfillChunks = backfillChunks, storeRaw = true)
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
        return !rep.authRequired
    }

    /**
     * Write-back pass (only when the user turned it on). Uses a token with the write scopes, requested separately
     * so that declining write access never stops reading. Fake mode writes to an in-memory fake.
     */
    suspend fun write(): dev.kinetic.health.WriteReport? {
        if (!settings.writeBack.first()) return null
        val fake = settings.isFake()
        val store = RoomWriteStore(holder.get(fake))
        val api = if (fake) FakeWriter() else HealthApi(http, { auth.writeToken() })
        return WriteBackEngine(api, store, { System.currentTimeMillis() }).run()
    }
}
