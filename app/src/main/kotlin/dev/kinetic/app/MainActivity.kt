package dev.kinetic.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import dev.kinetic.designsystem.Kinetic
import dev.kinetic.designsystem.KineticTheme
import dev.kinetic.designsystem.KineticType
import dev.kinetic.feature.system.DataHealthRoute
import dev.kinetic.feature.today.MetricRoute
import dev.kinetic.feature.today.RecoveryRoute
import dev.kinetic.feature.today.SleepRoute
import dev.kinetic.feature.today.TimelineRoute
import dev.kinetic.feature.today.TodayNav
import dev.kinetic.feature.today.TodayRoute
import androidx.compose.ui.platform.LocalContext
import dev.kinetic.health.AuthManager
import dev.kinetic.health.AuthState
import dev.kinetic.local.Settings
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var auth: AuthManager
    @Inject lateinit var settings: Settings
    private var launchedFor: Any? = null

    private val consent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        auth.onConsentResult(res.data)
        if (auth.state.value is AuthState.SignedIn) {
            lifecycleScope.launch { settings.setLastConsent(System.currentTimeMillis()) }
            SyncScheduler.syncNow(this, "after-consent")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Consent is shown only while the app is open, when sync first needs it (permission at first use).
        lifecycleScope.launch {
            auth.state.collect { s ->
                if (s is AuthState.NeedsConsent && launchedFor !== s.intent) {
                    launchedFor = s.intent
                    consent.launch(IntentSenderRequest.Builder(s.intent.intentSender).build())
                }
            }
        }
        setContent { KineticTheme { Shell() } }
    }

    override fun onStart() {
        super.onStart()
        SyncScheduler.syncNow(this, "open")
    }
}

private enum class Tab(val route: String, val label: String, val glyph: String) {
    TODAY("today", "Today", "◐"), TIMELINE("timeline", "Timeline", "≡"), EXPLORE("explore", "Explore", "◇"),
    LOG("log", "Log", "+"), SYSTEM("system", "System", "⚙"),
}

@Composable
private fun Shell() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val c = Kinetic.colors
    val ctx = LocalContext.current
    fun tab(route: String) = nav.navigate(route) { launchSingleTop = true; restoreState = true; popUpTo(Tab.TODAY.route) { saveState = true } }
    val todayNav = TodayNav(
        metric = { nav.navigate("metric/$it") }, sleep = { nav.navigate("sleep") }, recovery = { nav.navigate("recovery") },
        timeline = { tab(Tab.TIMELINE.route) }, log = { tab(Tab.LOG.route) }, system = { tab(Tab.SYSTEM.route) },
        sync = { SyncScheduler.syncNow(ctx, "manual") },
    )
    Scaffold(
        containerColor = c.base,
        bottomBar = {
            NavigationBar(containerColor = c.surface) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = entry?.destination?.route == t.route,
                        onClick = { tab(t.route) },
                        icon = { Text(t.glyph, style = KineticType.figure) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = Tab.TODAY.route, modifier = Modifier.padding(pad)) {
            composable(Tab.SYSTEM.route) { DataHealthRoute() }
            composable(Tab.TODAY.route) { TodayRoute(todayNav) }
            composable(Tab.TIMELINE.route) { TimelineRoute(onSleep = { nav.navigate("sleep") }) }
            composable("metric/{key}") { MetricRoute(onBack = { nav.popBackStack() }) }
            composable("sleep") { SleepRoute(onBack = { nav.popBackStack() }) }
            composable("recovery") { RecoveryRoute(onBack = { nav.popBackStack() }) }
            composable(Tab.EXPLORE.route) { Placeholder("Explore: the relations engine arrives in Phase 4.") }
            composable(Tab.LOG.route) { Placeholder("Log: activities, manual entries and tags arrive in Phase 3.") }
        }
    }
}

@Composable
private fun Placeholder(text: String) {
    val c = Kinetic.colors
    Box(Modifier.fillMaxSize().background(c.base).padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = c.textDim, style = KineticType.figure)
    }
}
