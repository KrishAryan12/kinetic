package dev.kinetic.feature.today

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.dp
import dev.kinetic.analytics.DayMotionBuilder
import dev.kinetic.analytics.RawSession
import dev.kinetic.analytics.SleepNight
import dev.kinetic.analytics.Stage
import dev.kinetic.analytics.StageSpan
import dev.kinetic.designsystem.KineticTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DayDialRenderTest {
    @get:Rule val rule = createComposeRule()
    private val h = 3_600_000L
    private val start = 1_700_000_000_000L

    private fun motion(empty: Boolean) = DayMotionBuilder.build(
        start, start + 24 * h, start + 15 * h,
        if (empty) emptyList() else (0 until 15 * 60).map { start + it * 60_000L to (60.0 + (it % 90)) },
        if (empty) List(24) { null } else List(24) { i -> if (i < 15) 500.0 * i else null },
        if (empty) emptyList() else listOf(SleepNight(start - h, start + 7 * h, 0, listOf(StageSpan(start - h, start + 3 * h, Stage.DEEP), StageSpan(start + 3 * h, start + 7 * h, Stage.REM)), 420, true)),
        if (empty) emptyList() else listOf(RawSession("r:1", "exercise", "RUNNING", "Run", start + 8 * h, start + 9 * h, false), RawSession("l:2", "nutrition-log", null, "Lunch", start + 13 * h, start + 13 * h + 900_000, true)),
        60.0, 190.0, 8000, DayViewModel::clock,
    )

    @Test fun dialAndCenterRenderWithData() {
        val m = motion(false)
        rule.setContent { KineticTheme { Box(Modifier.size(360.dp).background(Color(0xFF060607)), contentAlignment = androidx.compose.ui.Alignment.Center) { DayDial(m, Modifier.size(360.dp), selected = start + 8 * h + 600_000); DialCenter(m, null) } } }
        rule.mainClock.advanceTimeBy(2_000)
        rule.onNodeWithText("STEPS").assertIsDisplayed()
        snap("day-dial")
    }

    /** Saves what was drawn to build/snapshots for a human (or Claude) to look at. Not compared. */
    private fun snap(name: String) {
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = java.io.File("build/snapshots").apply { mkdirs() }
        java.io.FileOutputStream(java.io.File(dir, "$name.png")).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun scrubbedCenterShowsTheMoment() {
        val m = motion(false)
        rule.setContent { KineticTheme { DialCenter(m, start + 8 * h + 600_000) } }
        rule.onNodeWithText("Run").assertIsDisplayed()
    }

    @Test fun emptyDayRendersWithoutData() {
        val m = motion(true)
        rule.setContent { KineticTheme { Box(Modifier.size(200.dp)) { DayDial(m, Modifier.size(200.dp)); DialCenter(m, null) } } }
        rule.mainClock.advanceTimeBy(2_000)
        rule.onNodeWithText("—").assertIsDisplayed()
    }
}
