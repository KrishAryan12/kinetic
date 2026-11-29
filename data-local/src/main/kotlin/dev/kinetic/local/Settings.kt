package dev.kinetic.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("settings")

/** Non-health user preferences. */
class Settings(private val context: Context) {
    private val fakeKey = booleanPreferencesKey("fake_mode")
    private val consentKey = longPreferencesKey("last_consent_ms")

    /** Fake-data mode: sync reads the built-in generator instead of Google Health. Separate database file. */
    val fakeMode: Flow<Boolean> = context.dataStore.data.map { it[fakeKey] ?: false }

    /** When the user last completed the Google consent screen (Testing-mode grants expire ~7 days later). */
    val lastConsentMs: Flow<Long?> = context.dataStore.data.map { it[consentKey] }

    suspend fun isFake() = fakeMode.first()
    suspend fun setFake(on: Boolean) { context.dataStore.edit { it[fakeKey] = on } }
    suspend fun setLastConsent(ms: Long) { context.dataStore.edit { it[consentKey] = ms } }
}
