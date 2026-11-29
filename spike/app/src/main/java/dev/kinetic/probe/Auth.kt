package dev.kinetic.probe

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

/**
 * Plan A sign-in: Android AuthorizationClient, no client secret, no backend.
 * Requires an "Android" OAuth client in Cloud console with this package name + SHA-1.
 */
object Auth {
    private const val P = "https://www.googleapis.com/auth/googlehealth."
    val READ = listOf(
        P + "activity_and_fitness.readonly",
        P + "health_metrics_and_measurements.readonly",
        P + "sleep.readonly",
        P + "irn.readonly",
        P + "nutrition.readonly",
    )
    val WRITE = listOf(
        P + "activity_and_fitness.writeonly",
        P + "nutrition.writeonly",
    )

    sealed interface Outcome {
        data class Token(val accessToken: String, val granted: List<String>) : Outcome
        data class NeedsUser(val intent: PendingIntent) : Outcome
        data class Failed(val message: String) : Outcome
    }

    suspend fun authorize(context: Context, scopes: List<String>): Outcome = try {
        val req = AuthorizationRequest.builder().setRequestedScopes(scopes.map { Scope(it) }).build()
        toOutcome(Identity.getAuthorizationClient(context).authorize(req).await())
    } catch (e: Exception) {
        Outcome.Failed("${e.javaClass.simpleName}: ${e.message}")
    }

    fun fromIntent(context: Context, data: Intent?): Outcome = try {
        toOutcome(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
    } catch (e: Exception) {
        Outcome.Failed("${e.javaClass.simpleName}: ${e.message}")
    }

    private fun toOutcome(r: AuthorizationResult): Outcome {
        if (r.hasResolution()) return Outcome.NeedsUser(r.pendingIntent!!)
        val t = r.accessToken ?: return Outcome.Failed("No access token and no resolution")
        return Outcome.Token(t, r.grantedScopes)
    }
}
