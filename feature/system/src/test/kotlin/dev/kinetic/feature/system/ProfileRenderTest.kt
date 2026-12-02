package dev.kinetic.feature.system

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import dev.kinetic.analytics.Profile
import dev.kinetic.analytics.Sex
import dev.kinetic.designsystem.KineticTheme
import dev.kinetic.health.AuthState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h2400dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileRenderTest {
    @get:Rule val rule = createComposeRule()

    @Test fun fullProfileRendersEstimates() {
        val ui = ProfileUi(Profile("Alex Rivera", 2000, Sex.MALE, 178.0, 72.0, 70.0), AuthState.SignedIn(listOf("a", "b", "c"), 0), 1_760_000_000_000, false, 56.0, 192.0, loaded = true)
        rule.setContent { KineticTheme { Box(Modifier.width(400.dp).height(2400.dp).background(Color(0xFF060607))) { ProfileScreen(ui, {}, {}, {}) } } }
        rule.mainClock.advanceTimeBy(3_000)
        rule.onNodeWithText("Google Health connected").assertIsDisplayed()
        rule.onNodeWithText("FITNESS AGE").performScrollTo().assertIsDisplayed()
        snap("profile-full")
    }

    @Test fun emptyProfileSaysWhatEachEstimateNeeds() {
        val ui = ProfileUi(Profile(), AuthState.Unknown, null, false, null, null, loaded = true)
        rule.setContent { KineticTheme { Box(Modifier.width(400.dp).height(2400.dp).background(Color(0xFF060607))) { ProfileScreen(ui, {}, {}, {}) } } }
        rule.mainClock.advanceTimeBy(3_000)
        rule.onNodeWithText("needs height and weight").performScrollTo().assertIsDisplayed()
        snap("profile-empty")
    }

    private fun snap(name: String) {
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = java.io.File("build/snapshots").apply { mkdirs() }
        java.io.FileOutputStream(java.io.File(dir, "$name.png")).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
