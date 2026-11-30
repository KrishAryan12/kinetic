package dev.kinetic.app

import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon as AIcon
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.kinetic.designsystem.BrandMark
import dev.kinetic.designsystem.Card
import dev.kinetic.designsystem.Eyebrow
import dev.kinetic.designsystem.IconBadge
import dev.kinetic.designsystem.KIcons
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticType
import dev.kinetic.designsystem.PrimaryButton
import dev.kinetic.designsystem.Radius
import dev.kinetic.designsystem.ScreenHeader
import dev.kinetic.designsystem.SecondaryButton
import dev.kinetic.designsystem.SectionLabel
import dev.kinetic.designsystem.Space
import dev.kinetic.designsystem.Wordmark
import dev.kinetic.designsystem.pressable
import dev.kinetic.designsystem.reveal
import kotlinx.coroutines.launch

/** Adds Kinetic's pieces to the phone's own surfaces. Each call shows the system's confirmation; nothing is silent. */
object PhoneExtras {
    /** Asks the launcher to place the Today widget. False if the launcher doesn't support it. */
    fun pinWidget(ctx: Context): Boolean {
        val m = AppWidgetManager.getInstance(ctx)
        if (!m.isRequestPinAppWidgetSupported) return false
        return m.requestPinAppWidget(ComponentName(ctx, TodayWidget::class.java), null, null)
    }

    /** Asks System UI to add the Live HR tile (Android 13+). [done] gets a short result sentence. */
    fun addTile(ctx: Context, done: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 33) { done("Open Quick Settings, tap the pencil, and drag \"Live HR\" in."); return }
        val sbm = ctx.getSystemService(StatusBarManager::class.java) ?: return done("Quick Settings isn't available.")
        sbm.requestAddTileService(ComponentName(ctx, LiveTile::class.java), ctx.getString(R.string.tile_live),
            AIcon.createWithResource(ctx, R.drawable.ic_tile_heart), ctx.mainExecutor) { r ->
            done(when (r) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Added. Swipe down twice to see \"Live HR\"."
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "It's already in your Quick Settings."
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> "Not added."
                else -> "Open Quick Settings, tap the pencil, and drag \"Live HR\" in."
            })
        }
    }
}

/** Where everything lives, with a direct link to each place, plus the home-screen extras. */
data class GuideNav(
    val tab: (String) -> Unit, val go: (String) -> Unit, val back: () -> Unit,
)

@Composable
fun GuideScreen(nav: GuideNav) {
    val c = Kinetic.colors
    val ctx = LocalContext.current
    var note by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().background(c.base)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
            ScreenHeader("How Kinetic works", nav.back, eyebrow = "Guide")
            Text("Five tabs at the bottom. Everything else is one tap from them.", style = KineticType.body, color = c.textDim, modifier = Modifier.padding(top = Space.s).reveal(1))

            SectionLabel("The five tabs")
            TabRow(KIcons.Today, c.recovery, "Today", "Recovery, sleep, HRV and your plan. Tap any number to see how it was worked out.") { nav.tab("today") }
            TabRow(KIcons.Timeline, c.sleep, "Timeline", "Any day, hour by hour: sleep stages, workouts, meals, heart rate.") { nav.tab("timeline") }
            TabRow(KIcons.Explore, c.sleep, "Explore", "What affects what in your data, trends, records and experiments.") { nav.tab("explore") }
            TabRow(KIcons.Log, c.strain, "Log", "Add meals, workouts, water and tags. Confirm what the band detected.") { nav.tab("log") }
            TabRow(KIcons.System, c.accent, "Data", "Sync, data health, reports, export and backup.") { nav.tab("system") }

            SectionLabel("Find it fast")
            Place(KIcons.Heart, c.heart, "Live heart rate", "Today › Live HR, or Log") { nav.go("live") }
            Place(KIcons.Meal, c.food, "Log a meal from a photo", "Today › Meal, or Log") { nav.go("food") }
            Place(KIcons.Flask, c.sleep, "Run an experiment", "Explore › Tests") { nav.tab("explore") }
            Place(KIcons.Sparkle, c.accent, "What affects your sleep and HRV", "Explore › Links") { nav.tab("explore") }
            Place(KIcons.Calendar, c.sleep, "Plan your day around recovery", "Today › Plan") { nav.go("calendar") }
            Place(KIcons.Report, c.textDim, "Weekly report and PDF", "Data › Reports, export & backup") { nav.go("data") }
            Place(KIcons.Shield, c.ok, "Encrypted backup", "Data › Reports, export & backup") { nav.go("data") }

            SectionLabel("On your phone")
            Card(Modifier.fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(KIcons.Widget, c.recovery)
                        Column(Modifier.padding(start = Space.m).weight(1f)) {
                            Text("Home-screen widget", style = KineticType.bodyStrong, color = c.text)
                            Text("Recovery, sleep, HRV and resting HR at a glance.", style = KineticType.micro, color = c.textDim)
                        }
                    }
                    SecondaryButton("Add widget", { if (!PhoneExtras.pinWidget(ctx)) note = "Long-press your home screen › Widgets › Kinetic." }, Modifier.fillMaxWidth().padding(top = Space.m))
                }
            }
            Spacer(Modifier.height(Space.s))
            Card(Modifier.fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(KIcons.Heart, c.heart)
                        Column(Modifier.padding(start = Space.m).weight(1f)) {
                            Text("Live HR in Quick Settings", style = KineticType.bodyStrong, color = c.text)
                            Text("Swipe down from the top, tap it, and live heart rate opens.", style = KineticType.micro, color = c.textDim)
                        }
                    }
                    SecondaryButton("Add to Quick Settings", { PhoneExtras.addTile(ctx) { note = it } }, Modifier.fillMaxWidth().padding(top = Space.m))
                }
            }
            Spacer(Modifier.height(Space.s))
            Card(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(KIcons.Log, c.strain)
                    Column(Modifier.padding(start = Space.m).weight(1f)) {
                        Text("Shortcuts", style = KineticType.bodyStrong, color = c.text)
                        Text("Long-press the Kinetic icon: log a meal, log badminton, live heart rate.", style = KineticType.micro, color = c.textDim)
                    }
                }
            }
            note?.let { Text(it, style = KineticType.label, color = c.accent, modifier = Modifier.padding(top = Space.m)) }

            SectionLabel("Reading the numbers")
            Text("Every score has a \"how is this calculated\" page. Colours compare you with your own last 60 days, not with other people. A dash means the data is missing, never zero.",
                style = KineticType.body, color = c.textDim)
            Spacer(Modifier.height(96.dp))
        }
    }
}

@Composable
private fun TabRow(icon: ImageVector, color: Color, title: String, text: String, onClick: () -> Unit) {
    val c = Kinetic.colors
    Row(Modifier.fillMaxWidth().pressable(onClick, title).padding(vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, color)
        Column(Modifier.padding(horizontal = Space.m).weight(1f)) {
            Text(title, style = KineticType.bodyStrong, color = c.text)
            Text(text, style = KineticType.micro, color = c.textDim)
        }
        Icon(KIcons.Chevron, null, tint = c.textFaint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun Place(icon: ImageVector, color: Color, title: String, path: String, onClick: () -> Unit) {
    val c = Kinetic.colors
    Card(Modifier.fillMaxWidth().padding(bottom = Space.s), onClick = onClick, label = title, padding = Space.m, shape = Radius.tile) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
            Column(Modifier.padding(horizontal = Space.m).weight(1f)) {
                Text(title, style = KineticType.label, color = c.text)
                Text(path, style = KineticType.micro, color = c.textFaint)
            }
            Icon(KIcons.Chevron, null, tint = c.textFaint, modifier = Modifier.size(16.dp))
        }
    }
}

/** First-run tour: three pages, then never again (it stays reachable from the Guide). */
object Onboarding {
    private const val PREFS = "onboarding"
    fun seen(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("v3", false)
    fun markSeen(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("v3", true).apply()
}

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val c = Kinetic.colors
    val ctx = LocalContext.current
    val pager = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().background(c.base).drawBehind {
        drawRect(Brush.radialGradient(listOf(c.accent.copy(alpha = 0.09f), Color.Transparent), center = Offset(size.width / 2, size.height * 0.3f), radius = size.width))
    }) {
        HorizontalPager(pager, Modifier.fillMaxSize().statusBarsPadding()) { page ->
            Column(Modifier.fillMaxSize().padding(horizontal = Space.xxl), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                when (page) {
                    0 -> {
                        BrandMark(Modifier.size(132.dp))
                        Spacer(Modifier.height(Space.xxl))
                        Wordmark()
                        Spacer(Modifier.height(Space.l))
                        Text("Your body, read closely.", style = KineticType.title, color = c.text, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(Space.m))
                        Text("Everything stays on this phone. No account, no cloud, no ads.", style = KineticType.body, color = c.textDim, textAlign = TextAlign.Center)
                    }
                    1 -> {
                        Eyebrow("Getting around", color = c.accent)
                        Spacer(Modifier.height(Space.l))
                        Text("Five tabs, nothing hidden", style = KineticType.title, color = c.text, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(Space.xl))
                        listOf(
                            Triple(KIcons.Today, "Today", "How you're doing and why"),
                            Triple(KIcons.Timeline, "Timeline", "Any day, hour by hour"),
                            Triple(KIcons.Explore, "Explore", "What affects what"),
                            Triple(KIcons.Log, "Log", "Meals, workouts, tags"),
                            Triple(KIcons.System, "Data", "Sync, reports, backup"),
                        ).forEach { (i, t, d) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(i, null, tint = c.accent, modifier = Modifier.size(22.dp))
                                Text(t, style = KineticType.bodyStrong, color = c.text, modifier = Modifier.padding(start = Space.l).width(88.dp))
                                Text(d, style = KineticType.label, color = c.textDim)
                            }
                        }
                        Spacer(Modifier.height(Space.l))
                        Text("Lost? Tap ? on Today for the guide.", style = KineticType.micro, color = c.textFaint)
                    }
                    else -> {
                        Eyebrow("Make it yours", color = c.accent)
                        Spacer(Modifier.height(Space.l))
                        Text("Keep it within reach", style = KineticType.title, color = c.text, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(Space.xl))
                        SecondaryButton("Add the home-screen widget", { if (!PhoneExtras.pinWidget(ctx)) note = "Long-press your home screen › Widgets › Kinetic." }, Modifier.fillMaxWidth())
                        Spacer(Modifier.height(Space.s))
                        SecondaryButton("Add Live HR to Quick Settings", { PhoneExtras.addTile(ctx) { note = it } }, Modifier.fillMaxWidth())
                        note?.let { Text(it, style = KineticType.label, color = c.accent, textAlign = TextAlign.Center, modifier = Modifier.padding(top = Space.m)) }
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { i ->
                    val w by animateFloatAsState(if (pager.currentPage == i) 22f else 6f, tween(220), label = "dot")
                    Box(Modifier.height(6.dp).width(w.dp).clip(Radius.pill).background(if (pager.currentPage == i) c.accent else c.lineStrong))
                }
            }
            Spacer(Modifier.height(Space.xl))
            PrimaryButton(if (pager.currentPage < 2) "Continue" else "Enter Kinetic", {
                if (pager.currentPage < 2) scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } else { Onboarding.markSeen(ctx); onDone() }
            }, Modifier.fillMaxWidth())
            if (pager.currentPage < 2) Text("Skip", style = KineticType.label, color = c.textDim,
                modifier = Modifier.padding(top = Space.m).pressable({ Onboarding.markSeen(ctx); onDone() }, "Skip tour").padding(8.dp))
            else Spacer(Modifier.height(Space.m + 34.dp))
        }
    }
}

