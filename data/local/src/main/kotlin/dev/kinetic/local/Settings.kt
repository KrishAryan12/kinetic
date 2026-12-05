package dev.kinetic.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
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
    private val stepGoalKey = intPreferencesKey("step_goal")
    private val kcalGoalKey = intPreferencesKey("kcal_goal")
    private val pName = androidx.datastore.preferences.core.stringPreferencesKey("p_name")
    private val pBirth = intPreferencesKey("p_birth_year")
    private val pSex = androidx.datastore.preferences.core.stringPreferencesKey("p_sex")
    private val pHeight = androidx.datastore.preferences.core.doublePreferencesKey("p_height_cm")
    private val pWeight = androidx.datastore.preferences.core.doublePreferencesKey("p_weight_kg")
    private val pGoal = androidx.datastore.preferences.core.doublePreferencesKey("p_goal_kg")
    private val pMax = intPreferencesKey("p_max_hr")
    private val pRest = intPreferencesKey("p_rest_hr")

    /** About you: kept on this phone only, used for estimates (energy, zones, targets). */
    val profile: Flow<dev.kinetic.analytics.Profile> = context.dataStore.data.map { p ->
        dev.kinetic.analytics.Profile(
            name = p[pName], birthYear = p[pBirth], sex = p[pSex]?.let { s -> runCatching { dev.kinetic.analytics.Sex.valueOf(s) }.getOrNull() },
            heightCm = p[pHeight], weightKg = p[pWeight], goalWeightKg = p[pGoal], maxHrOverride = p[pMax], restHrOverride = p[pRest],
        )
    }

    suspend fun setProfile(v: dev.kinetic.analytics.Profile) {
        context.dataStore.edit { p ->
            fun <T> put(k: androidx.datastore.preferences.core.Preferences.Key<T>, x: T?) { if (x == null) p.remove(k) else p[k] = x }
            put(pName, v.name?.trim()?.take(40)?.ifBlank { null })
            put(pBirth, v.birthYear?.takeIf { it in 1900..2025 })
            put(pSex, v.sex?.name)
            put(pHeight, v.heightCm?.takeIf { it in 80.0..250.0 })
            put(pWeight, v.weightKg?.takeIf { it in 25.0..300.0 })
            put(pGoal, v.goalWeightKg?.takeIf { it in 25.0..300.0 })
            put(pMax, v.maxHrOverride?.takeIf { it in 120..230 })
            put(pRest, v.restHrOverride?.takeIf { it in 30..110 })
        }
    }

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

    /** Daily goals for the widget and Today rings. */
    val stepGoal: Flow<Int> = context.dataStore.data.map { it[stepGoalKey] ?: 8000 }
    suspend fun setStepGoal(v: Int) { context.dataStore.edit { it[stepGoalKey] = v.coerceIn(1000, 40000) } }
    /** Calorie target for food logged; null = none set (energy balance shows in vs out only). */
    val kcalGoal: Flow<Int?> = context.dataStore.data.map { it[kcalGoalKey] }
    suspend fun setKcalGoal(v: Int?) { context.dataStore.edit { if (v == null) it.remove(kcalGoalKey) else it[kcalGoalKey] = v.coerceIn(800, 6000) } }

    /** Heart-rate alerts (high/low while inactive): on by default, with limits in bpm. */
    private val hrAlertOnKey = androidx.datastore.preferences.core.booleanPreferencesKey("hr_alert_on")
    private val hrHighKey = intPreferencesKey("hr_alert_high")
    private val hrLowKey = intPreferencesKey("hr_alert_low")
    private val hrLastKey = androidx.datastore.preferences.core.longPreferencesKey("hr_alert_last")
    data class HeartAlertPrefs(val on: Boolean, val high: Int, val low: Int, val lastNotifiedMs: Long)
    val heartAlerts: Flow<HeartAlertPrefs> = context.dataStore.data.map { HeartAlertPrefs(it[hrAlertOnKey] ?: true, it[hrHighKey] ?: 120, it[hrLowKey] ?: 40, it[hrLastKey] ?: 0L) }
    suspend fun setHeartAlerts(on: Boolean, high: Int, low: Int) { context.dataStore.edit { it[hrAlertOnKey] = on; it[hrHighKey] = high.coerceIn(90, 180); it[hrLowKey] = low.coerceIn(30, 60) } }
    suspend fun setHeartAlertNotified(ms: Long) { context.dataStore.edit { it[hrLastKey] = ms } }

    suspend fun isFake() = fakeMode.first()
    suspend fun setFake(on: Boolean) { context.dataStore.edit { it[fakeKey] = on } }
    suspend fun setLastConsent(ms: Long) { context.dataStore.edit { it[consentKey] = ms } }
}
