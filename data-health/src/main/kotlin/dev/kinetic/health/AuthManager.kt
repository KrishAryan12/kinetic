package dev.kinetic.health

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import dev.kinetic.model.ScopeGroup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

sealed interface AuthState {
    data object Unknown : AuthState
    data class SignedIn(val grantedScopes: List<String>, val atMs: Long) : AuthState
    /** Consent is needed; the UI launches [intent]. */
    data class NeedsConsent(val intent: PendingIntent) : AuthState
    data class Error(val message: String) : AuthState
}

/**
 * Sign-in via Android AuthorizationClient (play-services-auth): no client secret, no backend (Phase 0 verified it
 * works for the restricted googlehealth scopes). Access tokens are kept in memory only and re-issued silently
 * by Play services while the grant is valid; nothing token-like is written to disk.
 */
class AuthManager(private val context: Context, private val clock: () -> Long = { System.currentTimeMillis() }) {
    private val _state = MutableStateFlow<AuthState>(AuthState.Unknown)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private val mutex = Mutex()
    private var cached: String? = null
    private var cachedAt = 0L

    val readScopes = listOf(ScopeGroup.ACTIVITY, ScopeGroup.METRICS, ScopeGroup.SLEEP, ScopeGroup.IRN, ScopeGroup.NUTRITION).map { it.readScope }

    /** Token for API calls. Throws [AuthRequiredException] if the user must consent (state becomes NeedsConsent). */
    suspend fun token(): String = mutex.withLock {
        cached?.takeIf { clock() - cachedAt < TOKEN_TTL_MS }?.let { return it }
        val r = try {
            Identity.getAuthorizationClient(context).authorize(request(readScopes)).await()
        } catch (e: Exception) {
            _state.value = AuthState.Error(e.message ?: e.javaClass.simpleName)
            throw AuthRequiredException("authorize failed: ${e.message}")
        }
        return accept(r) ?: throw AuthRequiredException("consent required")
    }

    /** Call from the Activity with the consent result. */
    fun onConsentResult(data: Intent?) {
        try {
            accept(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
        } catch (e: Exception) {
            _state.value = AuthState.Error(e.message ?: e.javaClass.simpleName)
        }
    }

    /** Forget the in-memory token, e.g. after a 401. */
    fun invalidate() { cached = null }

    private fun accept(r: AuthorizationResult): String? {
        if (r.hasResolution()) { _state.value = AuthState.NeedsConsent(r.pendingIntent!!); cached = null; return null }
        val t = r.accessToken ?: run { _state.value = AuthState.Error("no access token"); return null }
        cached = t; cachedAt = clock()
        _state.value = AuthState.SignedIn(r.grantedScopes, clock())
        return t
    }

    private fun request(scopes: List<String>) = AuthorizationRequest.builder().setRequestedScopes(scopes.map { Scope(it) }).build()

    companion object { private const val TOKEN_TTL_MS = 45 * 60_000L }
}
