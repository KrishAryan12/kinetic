package dev.kinetic.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.kinetic.analytics.ActivityLoad
import dev.kinetic.analytics.Verdict
import dev.kinetic.health.FakeHealthSource
import dev.kinetic.health.SyncEngine
import dev.kinetic.model.HealthType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

/** End-to-end over the fake generator: sync → Room → repository flows the screens use. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositoryFakeDataTest {
    private lateinit var db: KineticDatabase
    private val zone = ZoneId.systemDefault()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), KineticDatabase::class.java).allowMainThreadQueries().build()
    }
    @After fun tearDown() = db.close()

    private suspend fun synced(): Pair<HealthRepository, LogRepository> {
        val now = System.currentTimeMillis()
        SyncEngine(FakeHealthSource(zone, clock = { now }), RoomSyncStore(db), { zone }, { now })
            .run(HealthType.entries.toList(), backfillChunks = 3)
        val h = DatabaseHolder.forTest(db, ApplicationProvider.getApplicationContext())
        return HealthRepository(h) to LogRepository(h)
    }

    @Test fun rejectedRideLeavesTheTrace() = runTest {
        val (repo, logs) = synced()
        val d = repo.today().minusDays(1)
        val s = repo.dayStartMs(d); val e = repo.dayStartMs(d.plusDays(1))
        val ride = repo.activities(s, e).first().first { it.type == "MOTORCYCLE" }
        assertTrue(repo.sessions(s, e).first().any { it.id == ride.key })
        logs.note(ride.remoteId!!, verdict = Verdict.REJECTED)
        assertTrue(repo.activities(s, e).first().first { it.key == ride.key }.rejected)
        assertFalse("rejected ride still in trace", repo.sessions(s, e).first().any { it.id == ride.key })
    }

    @Test fun activityDetailHasLoadInputs() = runTest {
        val (repo, _) = synced()
        val (rest, max) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { kotlinx.coroutines.withTimeout(10_000) { repo.loadBaselines().first { it.second != null } } }
        assertNotNull("resting HR baseline", rest); assertNotNull("max HR", max)
        val d = generateSequence(repo.today().minusDays(1)) { it.minusDays(1) }.first { it.dayOfWeek.value in setOf(1, 3, 5) }
        val s = repo.dayStartMs(d); val e = repo.dayStartMs(d.plusDays(1))
        val bad = repo.activities(s, e).first().first { it.type == "BADMINTON" }
        val hr = repo.heartRate(bad.startMs - 300_000, bad.endMs + 300_000).first()
        assertTrue("hr points ${hr.size}", hr.size > 10)
        assertNotNull("load", ActivityLoad.compute(hr, bad.startMs, bad.endMs, rest, max))
    }

    @Test fun liveTraceUpdatesAfterRejecting() = runTest {
        val (repo, logs) = synced()
        val d = repo.today().minusDays(1)
        val s = repo.dayStartMs(d); val e = repo.dayStartMs(d.plusDays(1))
        val ride = repo.activities(s, e).first().first { it.type == "MOTORCYCLE" }
        val latest = kotlinx.coroutines.flow.MutableStateFlow<List<dev.kinetic.analytics.RawSession>?>(null)
        val job = launch(kotlinx.coroutines.Dispatchers.Default) { repo.sessions(s, e).collect { latest.value = it } }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            kotlinx.coroutines.withTimeout(10_000) { latest.first { it != null && it.any { r -> r.id == ride.key } } }
            logs.note(ride.remoteId!!, verdict = Verdict.REJECTED)
            kotlinx.coroutines.withTimeout(10_000) { latest.first { it != null && it.none { r -> r.id == ride.key } } }
        }
        job.cancel()
    }

    @Test fun exploreRunsOnFakeDataQuickly() = runTest {
        val (repo, logs) = synced()
        val h = DatabaseHolder.forTest(db, ApplicationProvider.getApplicationContext())
        logs.ensureDefaultTags()
        (1L..40L).forEach { k -> if (k % 3 == 0L) logs.setTag("Alcohol", repo.today().minusDays(k), true) else logs.setTag("Stress", repo.today().minusDays(k), k % 5 == 0L) }
        val ex = ExploreRepository(h, repo, Settings(ApplicationProvider.getApplicationContext()))
        val inputs = ex.inputs().first()
        val t0 = System.nanoTime()
        val r = dev.kinetic.analytics.Explore.analyze(inputs)
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("explore: ${r.matrix.n} days, ${r.matrix.features.size} features, ${r.relations.size} relations, ${r.findings.size} findings, ${ms} ms")
        println("features: " + r.matrix.features.joinToString { it.key + "=" + r.matrix.col(it.key)!!.count { v -> v != null } })
        r.findings.forEach { println("  " + it.sentence() + " rho=" + "%.2f".format(it.rho) + " q=" + "%.4f".format(it.q)) }
        r.insights.forEach { println("  insight: " + it.title + " | " + it.body) }
        assertTrue(r.matrix.features.size >= 15)
        assertTrue(r.relations.isNotEmpty())
        assertTrue("too slow: $ms ms", ms < 20_000)
    }

    @Test fun calendarBriefCorrectionsAndFeatures() = runTest {
        val (repo, _) = synced()
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val h = DatabaseHolder.forTest(db, ctx)
        val settings = Settings(ctx); settings.setFake(true)
        val fakeCal = dev.kinetic.calendar.FakeCalendarSource()
        val cal = CalendarRepository(h, repo, settings, fakeCal, fakeCal)
        assertTrue(cal.connected.first())
        // A Monday always has badminton in the sample calendar.
        var day = repo.today(); while (day.dayOfWeek != java.time.DayOfWeek.MONDAY) day = day.minusDays(1)
        val brief = cal.brief(day, kotlinx.coroutines.flow.flowOf(25), kotlinx.coroutines.flow.flowOf(450)).first()!!
        assertTrue(brief.today.any { it.category == dev.kinetic.analytics.CalCategory.SPORT })
        assertNotNull(brief.bedtime) // Tuesday standup 10:00, or usual wake
        // Correction persists and wins.
        cal.correct("Standup", dev.kinetic.analytics.CalCategory.FOCUS)
        val evs = cal.events(repo.dayStartMs(day), repo.dayStartMs(day.plusDays(1))).first()
        assertEquals(dev.kinetic.analytics.CalCategory.FOCUS, evs.first { it.event.title == "Standup" }.category)
        cal.correct("Standup", null)
        assertEquals(dev.kinetic.analytics.CalCategory.MEETING, cal.events(repo.dayStartMs(day), repo.dayStartMs(day.plusDays(1))).first().first { it.event.title == "Standup" }.category)
        // Explore gets calendar features.
        val feats = cal.features.features(day.minusDays(30).toEpochDay(), day.toEpochDay()).first()
        assertTrue(feats.any { it.first.key == "cal:meeting_min" })
        val imp = cal.impact().first()!!
        println("calendar impact: events=${imp.events} cats=${imp.byCategory} sleep=${imp.sleep}")
        assertTrue(imp.events > 20)
    }

    @Test fun foodMealsSavedDishesRepeatAndPhotos() = runTest {
        val (_, logs) = synced()
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val h = DatabaseHolder.forTest(db, ctx)
        val dir = java.io.File(ctx.filesDir, "meals-test").apply { deleteRecursively() }
        val food = FoodRepository(h, logs, dir)
        val db0 = food.dishes.first()
        val roti = db0.first { it.id == "s:roti" }; val dal = db0.first { it.id == "s:dal" }
        val photo = food.newPhotoFile().apply { writeText("jpeg") }
        val at = System.currentTimeMillis() - 86_400_000L
        val id = food.saveMeal(null, null, at, listOf(dev.kinetic.analytics.MealItem(roti, 80.0, 0.9, "roti"), dev.kinetic.analytics.MealItem(dal, 150.0, 0.8, "dal tadka")), photo)
        val log = logs.log(id).first()!!
        assertEquals(297 * 0.8 + 105 * 1.5, log.kcal!!, 1e-6)
        assertEquals("Roti, Dal", log.title)
        assertEquals(2, food.items(id).first().size)
        assertNotNull(food.photo(id).first())
        // Saved dish wins in search afterwards.
        val mine = food.saveDish(dal, name = "Mom's dal", aliases = listOf("dal tadka"))
        assertEquals(mine, dev.kinetic.analytics.Food.search("dal tadka", food.dishes.first()).first().first.id)
        // Repeat makes an independent copy.
        val meal = food.meals(at - 1000, at + 3_600_000).first().single()
        val copy = food.repeat(meal, System.currentTimeMillis(), food.dishes.first())!!
        assertTrue(copy != id); assertEquals(log.kcal!!, logs.log(copy).first()!!.kcal!!, 1e-6)
        // Deleting photos keeps the meal.
        assertEquals(1, food.deleteAllPhotos())
        assertTrue(!photo.exists()); assertNotNull(logs.log(id).first())
    }

    @Test fun experimentLifecycle() = runTest {
        val (repo, _) = synced()
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val h = DatabaseHolder.forTest(db, ctx)
        val ex = ExploreRepository(h, repo, Settings(ctx), scope = backgroundScope)
        val exps = ExperimentRepository(h, repo, ex)
        val today = repo.today().toEpochDay()
        // Back-dated so both blocks fall inside the fake data: 14 baseline + 14 intervention ending yesterday.
        val id = exps.start("Test", "Do it", "hrv", true, 1, 14, 14, startDay = today - 29)
        (today - 15 until today - 1).forEach { exps.answer(id, it, it % 4 != 0L) }
        val v = exps.experiments.first { l -> l.any { it.result.nBaseline > 0 } }.single()
        println("experiment: ${v.result.verdict} ${v.result.sentence}")
        assertEquals(dev.kinetic.analytics.ExpPhase.DONE, v.phaseToday)
        assertTrue(v.result.nBaseline >= 5 && v.result.nIntervention >= 5)
        assertNotNull(v.result.ciLow)
        exps.delete(id)
        assertTrue(exps.experiments.first().isEmpty())
    }

    @Test fun exportBackupAndRestoreRoundTrip() = runTest {
        val (_, logs) = synced()
        logs.ensureDefaultTags()
        val sql = db.openHelper.writableDatabase
        fun counts() = Backup.tables(sql).associateWith { t -> sql.query("SELECT COUNT(*) FROM `$t`").use { it.moveToFirst(); it.getInt(0) } }
        val before = counts()
        assertTrue(before.values.sum() > 100)
        // Export: CSV per table + JSON.
        val zip = Backup.exportBytes(sql, 1L)
        val names = Backup.unzipNames(zip)
        assertTrue("kinetic.json" in names && "log.csv" in names && "sample.csv" in names && "calendar_rule.csv" in names)
        // Encrypted backup; wrong passphrase changes nothing.
        val enc = Backup.backupBytes(sql, "correct horse".toCharArray(), 1L, iterations = 10_000)
        assertTrue(String(enc).indexOf("kinetic-export") < 0) // not readable
        assertTrue(runCatching { Backup.decrypt(enc, "wrong pass".toCharArray()) }.exceptionOrNull() is Backup.WrongPassphrase)
        // Wipe a table, restore, compare.
        sql.execSQL("DELETE FROM tag"); sql.execSQL("DELETE FROM sample")
        val report = Backup.restore(sql, Backup.decrypt(enc, "correct horse".toCharArray()))
        assertEquals(before, counts()); assertTrue(report.rows > 100); assertTrue(report.skippedTables.isEmpty())
        assertEquals("\"a,\"\"b\"\"c\"", Backup.csvCell(kotlinx.serialization.json.JsonPrimitive("a,\"b\"c"))) // RFC 4180 quoting
    }
}
