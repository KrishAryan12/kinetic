package dev.kinetic.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import dagger.hilt.android.AndroidEntryPoint
import dev.kinetic.designsystem.KineticTheme
import dev.kinetic.health.AuthManager
import dev.kinetic.health.AuthState
import dev.kinetic.local.Settings
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var auth: AuthManager
    @Inject lateinit var settings: Settings
    @Inject lateinit var runner: SyncRunner
    private var launchedFor: Any? = null
    /** Route requested by a shortcut or the Quick Settings tile; AppShell navigates there once. */
    private val pendingRoute = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    companion object {
        const val EXTRA_ROUTE = "route"
        private val allowed = Regex("^(live|record|day|food|data|calendar|profile|editor[?]kind=ACTIVITY&type=[A-Z_]+)$")
        /** Only known in-app routes are accepted from intents. */
        fun safeRoute(r: String?): String? = r?.takeIf { allowed.matches(it) }
    }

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
        // Live pulse: while Kinetic is on screen, heart rate, steps and energy refresh every minute.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Fresh readings first, within seconds of opening. The full sync (sleep, daily vitals, backfill) follows
                // only when the last one is over 30 min old: it used to start on every open and hold the sync lock for
                // minutes, so the live pulse and pull to refresh were refused meanwhile.
                runCatching { runner.live("open") }
                val last = runner.lastFullSyncMs()
                if (last == null || System.currentTimeMillis() - last > 30 * 60_000L) SyncScheduler.syncNow(this@MainActivity, "open")
                while (true) { delay(60_000); runCatching { runner.live("foreground") } }
            }
        }
        pendingRoute.value = safeRoute(intent?.getStringExtra(EXTRA_ROUTE))
        setContent { KineticTheme { AppShell(pendingRoute) } }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        safeRoute(intent.getStringExtra(EXTRA_ROUTE))?.let { pendingRoute.value = it }
    }
}
