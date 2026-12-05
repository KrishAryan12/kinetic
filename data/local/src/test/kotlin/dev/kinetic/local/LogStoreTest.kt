package dev.kinetic.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.kinetic.health.LogKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LogStoreTest {
    private lateinit var db: KineticDatabase
    private var now = 1_000L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), KineticDatabase::class.java).allowMainThreadQueries().build()
    }
    @After fun tearDown() = db.close()

    private fun repo() = LogRepository(holderOf(db)) { now }

    /**
     * Builds a real version-1 file from the exported schema (schemas/.../1.json), then opens it with the v2 database:
     * Room runs the auto-migration and validates the result against the v2 schema.
     */
    @Test fun migrationsFromV1KeepDataAndAddTables() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = ctx.getDatabasePath("mig.db").apply { parentFile?.mkdirs(); delete() }
        val schema = org.json.JSONObject(java.io.File("schemas/dev.kinetic.local.KineticDatabase/1.json").readText()).getJSONObject("database")
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i); val t = e.getString("tableName")
                old.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", t))
                e.optJSONArray("indices")?.let { ix -> for (j in 0 until ix.length()) old.execSQL(ix.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", t)) }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL("INSERT INTO sync_run (startedMs, finishedMs, `trigger`, fake, records, errorCount, authRequired, summary) VALUES (1, 2, 'open', 0, 5, 0, 0, 'ok')")
            old.version = 1
        }
        val v2 = Room.databaseBuilder(ctx, KineticDatabase::class.java, file.absolutePath).allowMainThreadQueries().build()
        try {
            v2.openHelper.readableDatabase.query("SELECT COUNT(*) FROM sync_run").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
            v2.openHelper.readableDatabase.query("SELECT COUNT(*) FROM log").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            // Auto-migrations run v1 → v2 → v3 (calendar_rule) → v4 (meal_item, saved_dish, meal_photo) → v5 (experiment).
            v2.openHelper.readableDatabase.query("SELECT COUNT(*) FROM calendar_rule").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            v2.openHelper.readableDatabase.query("SELECT COUNT(*) FROM meal_item").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            v2.openHelper.readableDatabase.query("SELECT COUNT(*) FROM experiment").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            // v6: recorded routes.
            v2.openHelper.readableDatabase.query("SELECT COUNT(*) FROM track").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            // v7: road trips.
            v2.openHelper.readableDatabase.query("SELECT COUNT(*) FROM trip").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            v2.openHelper.readableDatabase.query("SELECT COUNT(*) FROM trip_leg").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            assertEquals(7, v2.openHelper.readableDatabase.version)
        } finally { v2.close() }
    }

    @Test fun newEditedAndDeletedLogsArePending() = runTest {
        val r = repo(); val store = RoomWriteStore(db)
        val id = r.save(null, LogKind.ACTIVITY, "BADMINTON", null, 0, 3_600_000, rpe = 7)
        assertEquals(1, store.pendingWrites().size)
        store.markWritten(id, "users/me/dataTypes/exercise/dataPoints/x", now)
        assertTrue(store.pendingWrites().isEmpty())
        now = 2_000; r.save(id, LogKind.ACTIVITY, "BADMINTON", null, 0, 3_600_000, rpe = 8)
        val p = store.pendingWrites().single()
        assertTrue(p.dirty); assertEquals("users/me/dataTypes/exercise/dataPoints/x", p.remoteName)
        store.markWritten(id, p.remoteName, now)
        r.delete(id) // written → tombstone, still pending
        assertTrue(store.pendingWrites().single().deleted)
        assertNull(r.log(id).first())
        store.purge(id)
        assertTrue(store.pendingWrites().isEmpty())
    }

    @Test fun localOnlyDeleteIsImmediate() = runTest {
        val r = repo()
        val id = r.save(null, LogKind.WATER, null, "Water", 0, 60_000, ml = 500.0)
        r.delete(id)
        assertTrue(RoomWriteStore(db).pendingWrites().isEmpty())
    }

    @Test fun failedWritesCountAttempts() = runTest {
        val id = repo().save(null, LogKind.MEAL, null, "Dal", 0, 60_000, kcal = 400.0)
        val store = RoomWriteStore(db)
        store.markFailed(id, "HTTP 503", now); store.markFailed(id, "HTTP 503", now)
        assertEquals(2, store.pendingWrites().single().attempts)
    }

    @Test fun tagsSeedOnceAndToggle() = runTest {
        val r = repo()
        r.ensureDefaultTags(); r.ensureDefaultTags()
        assertEquals(LogRepository.DEFAULT_TAGS.size, r.tags.first().size)
        val d = java.time.LocalDate.of(2026, 11, 30)
        r.setTag("Alcohol", d, true)
        assertEquals(listOf("Alcohol"), r.marks(d, d).first().map { it.tag })
        r.setTag("Alcohol", d, false)
        assertTrue(r.marks(d, d).first().isEmpty())
    }

    private fun holderOf(db: KineticDatabase): DatabaseHolder = DatabaseHolder.forTest(db, ApplicationProvider.getApplicationContext())
}
