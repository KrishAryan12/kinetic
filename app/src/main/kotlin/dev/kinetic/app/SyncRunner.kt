package dev.kinetic.app

import dev.kinetic.health.AuthManager
import dev.kinetic.health.FakeHealthSource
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

/** One sync pass: Google Health (or the fake generator) → encrypted Room, then tiered retention. */
@Singleton
class SyncRunner @Inject constructor(
    private val holder: DatabaseHolder,
    private val settings: Settings,
    private val auth: AuthManager,
    private val http: OkHttpClient,
) {
    suspend fun run(trigger: String, backfillChunks: Int = 3): Boolean {
        val fake = settings.isFake()
        val db = holder.get(fake)
        val store = RoomSyncStore(db)
        val source = if (fake) FakeHealthSource(ZoneId.systemDefault()) else HealthApi(http, { auth.token() })
        val engine = SyncEngine(source, store, { ZoneId.systemDefault() }, { System.currentTimeMillis() })
        val rep = engine.run(HealthType.entries.toList(), backfillChunks = backfillChunks, storeRaw = true)
        val compacted = runCatching { store.applyRetention(System.currentTimeMillis()) }.getOrDefault(0)
        val records = rep.results.sumOf { it.records }
        val summary = buildString {
            append("$records records")
            if (rep.errors.isNotEmpty()) append(" · ${rep.errors.size} type errors")
            if (rep.authRequired) append(" · sign-in needed")
            if (compacted > 0) append(" · $compacted compacted")
        }
        db.dao().insertRun(
            SyncRunEntity(
                startedMs = rep.startedMs, finishedMs = rep.finishedMs, trigger = trigger, fake = fake,
                records = records, errorCount = rep.errors.size, authRequired = rep.authRequired, summary = summary,
            )
        )
        return !rep.authRequired
    }
}
