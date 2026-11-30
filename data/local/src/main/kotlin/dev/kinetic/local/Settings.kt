package dev.kinetic.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("settings")

/** Non-health user preferences. */
class Settings(private val context: Context) {
    private val fakeKey = booleanPreferencesKey("fake_mode")
    private val consentKey = longPreferencesKey("last_consent_ms")
    private val writeKey = booleanPreferencesKey("write_back")
    private val mutedKey = stringSetPreferencesKey("muted_insights")
    private val dismissedKey = stringSetPreferencesKey("dismissed_insights")
    private val calOnKey = booleanPreferencesKey("calendar_on")
    private val barcodeKey = booleanPreferencesKey("barcode_lookup")
    private val calIdsKey = stringSetPreferencesKey("calendar_ids")

    /** Fake-data mode: sync reads the built-in generator instead of Google Health. Separate database file. */
    val fakeMode: Flow<Boolean> = context.dataStore.data.map { it[fakeKey] ?: false }

    /** When the user last completed the Google consent screen (Testing-mode grants expire ~7 days later). */
    val lastConsentMs: Flow<Long?> = context.dataStore.data.map { it[consentKey] }

    /** Write-back: logs are also saved to Google Health. Off by default; opt-in on the Log tab. */
    val writeBack: Flow<Boolean> = context.dataStore.data.map { it[writeKey] ?: false }
    suspend fun setWriteBack(on: Boolean) { context.dataStore.edit { it[writeKey] = on } }

    /** Insight types the user muted, and individual insights dismissed (by id). */
    val mutedInsights: Flow<Set<String>> = context.dataStore.data.map { it[mutedKey] ?: emptySet() }
    val dismissedInsights: Flow<Set<String>> = context.dataStore.data.map { it[dismissedKey] ?: emptySet() }
    suspend fun mute(type: String, on: Boolean) { context.dataStore.edit { it[mutedKey] = (it[mutedKey] ?: emptySet()).let { s -> if (on) s + type else s - type } } }
    suspend fun dismiss(id: String) { context.dataStore.edit { it[dismissedKey] = (it[dismissedKey] ?: emptySet()) + id } }

    /** Calendar: on/off, and the calendar ids you selected (null = all visible calendars). Ids only, no titles. */
    val calendarOn: Flow<Boolean> = context.dataStore.data.map { it[calOnKey] ?: false }
    val calendarIds: Flow<Set<Long>?> = context.dataStore.data.map { p -> p[calIdsKey]?.mapNotNull { it.toLongOrNull() }?.toSet() }
    suspend fun setCalendarOn(on: Boolean) { context.dataStore.edit { it[calOnKey] = on } }
    suspend fun setCalendarIds(ids: Set<Long>) { context.dataStore.edit { it[calIdsKey] = ids.map { i -> i.toString() }.toSet() } }

    /** Open Food Facts barcode lookup: off by default; sends only the barcode digits. */
    val barcodeLookup: Flow<Boolean> = context.dataStore.data.map { it[barcodeKey] ?: false }
    suspend fun setBarcodeLookup(on: Boolean) { context.dataStore.edit { it[barcodeKey] = on } }

    suspend fun isFake() = fakeMode.first()
    suspend fun setFake(on: Boolean) { context.dataStore.edit { it[fakeKey] = on } }
    suspend fun setLastConsent(ms: Long) { context.dataStore.edit { it[consentKey] = ms } }
}
