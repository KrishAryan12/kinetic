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
    /** Only what write-back needs: exercise (activity) and meal/water logs (nutrition). Requested only once write-back is on. */
    val writeScopes = listOf(ScopeGroup.ACTIVITY, ScopeGroup.NUTRITION).map { it.writeScope }

    private var askingForWrite = false
    /** The user declined write access on the consent screen; don't ask again until they retry. */
    @Volatile var writeDeclined = false
        private set
    private var writeCached: String? = null
    private var writeCachedAt = 0L

    /**
     * Token carrying the write scopes, for write-back only. Separate from [token] so declining write access never
     * affects reading. Throws [AuthRequiredException] when consent is needed or was declined.
     */
    suspend fun writeToken(): String = mutex.withLock {
        writeCached?.takeIf { clock() - writeCachedAt < TOKEN_TTL_MS }?.let { return it }
        if (writeDeclined) throw AuthRequiredException("write access declined")
        val r = try {
            Identity.getAuthorizationClient(context).authorize(request(readScopes + writeScopes)).await()
        } catch (e: Exception) {
            throw AuthRequiredException("authorize (write) failed: ${e.message}")
        }
        if (r.hasResolution()) { askingForWrite = true; _state.value = AuthState.NeedsConsent(r.pendingIntent!!); throw AuthRequiredException("write consent required") }
        if (!r.grantedScopes.containsAll(writeScopes)) throw AuthRequiredException("write scopes not granted")
        val t = r.accessToken ?: throw AuthRequiredException("no access token")
        writeCached = t; writeCachedAt = clock()
        return t
    }

    /** Called when the user turns write-back on or taps retry. */
    fun allowWritePrompt() { writeDeclined = false }

    fun hasWriteGrant(): Boolean = (state.value as? AuthState.SignedIn)?.grantedScopes?.containsAll(writeScopes) == true

    /** Token for API calls. Throws [AuthRequiredException] if the user must consent (state becomes NeedsConsent). */
    suspend fun token(): String = mutex.withLock {
        cached?.takeIf { clock() - cachedAt < TOKEN_TTL_MS }?.let { return it }
        val r = try {
            // Bounded: in a restricted background process Play services can stall, and a hung token held the sync lock.
            // A timeout is transient (try again next run), not a sign-in problem, so it doesn't change the auth state.
            kotlinx.coroutines.withTimeoutOrNull(15_000) { Identity.getAuthorizationClient(context).authorize(request(readScopes)).await() }
                ?: throw java.io.IOException("authorize timed out")
        } catch (e: java.io.IOException) {
            throw e
        } catch (e: Exception) {
            _state.value = AuthState.Error(e.message ?: e.javaClass.simpleName)
            throw AuthRequiredException("authorize failed: ${e.message}")
        }
        return accept(r) ?: throw AuthRequiredException("consent required")
    }

    /** Call from the Activity with the consent result. */
    fun onConsentResult(data: Intent?) {
        val forWrite = askingForWrite; askingForWrite = false
        try {
            val r = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            if (forWrite && !r.grantedScopes.containsAll(writeScopes)) writeDeclined = true
            accept(r)
        } catch (e: Exception) {
            if (forWrite) { writeDeclined = true; cached = null; _state.value = AuthState.Unknown; return }
            _state.value = AuthState.Error(e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Ask again from scratch. A dismissed consent sheet leaves the state at NeedsConsent with the same intent, which the
     * Activity never relaunches, so clear the state first: the fresh NeedsConsent that follows is a new emission and
     * brings the sheet back. Silent when the grant is still valid (it just becomes SignedIn).
     */
    suspend fun reconnect() {
        cached = null; writeCached = null
        _state.value = AuthState.Unknown
        runCatching { token() }
    }

    /** Forget the in-memory token, e.g. after a 401. */
    fun invalidate() { cached = null; writeCached = null }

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
