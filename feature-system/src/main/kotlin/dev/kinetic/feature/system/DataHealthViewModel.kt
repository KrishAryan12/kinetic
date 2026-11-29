package dev.kinetic.feature.system

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.CoverageCalc
import dev.kinetic.health.AuthManager
import dev.kinetic.health.AuthState
import dev.kinetic.local.DatabaseHolder
import dev.kinetic.local.KineticDatabase
import dev.kinetic.local.Settings
import dev.kinetic.local.TypeStat
import dev.kinetic.model.HealthType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Implemented by :app (WorkManager, consent launching). */
interface SystemActions {
    fun syncNow()
    val syncing: Flow<Boolean>
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DataHealthViewModel @Inject constructor(
    private val holder: DatabaseHolder,
    private val settings: Settings,
    private val auth: AuthManager,
    private val actions: SystemActions,
) : ViewModel() {

    private val ticker = flow { while (true) { emit(System.currentTimeMillis()); delay(30_000) } }

    init {
        viewModelScope.launch { settings.fakeMode.collect { holder.get(it) } }
    }

    val ui: StateFlow<DataHealthUi> = holder.db.filterNotNull().flatMapLatest { db -> build(db) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DataHealthUi())

    private fun build(db: KineticDatabase): Flow<DataHealthUi> {
        val dao = db.dao()
        val since = System.currentTimeMillis() - 8 * 86_400_000L
        val stats = combine(dao.observeSampleStats(), dao.observeSessionStats(), dao.observeDailyStats(), dao.observeAggStats()) { s, se, d, a ->
            Triple((s + se + d).associateBy { it.type }, a.associateBy { it.type }, Unit)
        }
        val dayNow = System.currentTimeMillis()
        val meta = combine(settings.fakeMode, settings.lastConsentMs, auth.state, actions.syncing, dao.observeRuns(1)) { fake, consent, a, syncing, runs ->
            Meta(fake, consent, a, syncing, runs.firstOrNull()?.let { it.finishedMs to it.summary })
        }
        val hr = dao.observeHeartRateTimes(dayNow - 86_400_000L, dayNow + 3_600_000L)
        return combine(dao.observeStates(), stats, dao.observeDays(since), combine(meta, hr, dao.observeRawCount(), ticker) { m, h, raw, now -> Quad(m, h, raw, now) }) { states, st, days, q ->
            val (m, hrTimes, raw, now) = q
            val (byType, aggs, _) = st
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val stateMap = states.associateBy { it.type }
            val dayMap = days.groupBy({ it.type }, { LocalDate.ofEpochDay(it.day) })
            val rows = HealthType.entries.map { t ->
                val s = stateMap[t.id]?.let { e ->
                    dev.kinetic.health.TypeSyncState(t, e.filterField, e.backfilledToMs, e.backfillDone, e.emptyChunks, e.syncedUntilMs, e.lastSuccessMs, e.lastErrorMs, e.lastError, e.lastRunRecords, e.unsupported)
                }
                val stat: TypeStat? = byType[t.id]
                val count = stat?.count ?: 0
                val ds = dayMap[t.id].orEmpty().toSet()
                TypeRow(
                    type = t, status = DataHealthRows.status(t, s, count + (aggs[t.id]?.count ?: 0), stat?.newestMs, now),
                    count = count, compacted = aggs[t.id]?.count ?: 0,
                    oldestMs = listOfNotNull(stat?.oldestMs, aggs[t.id]?.oldestMs).minOrNull(), newestMs = stat?.newestMs,
                    week = (6 downTo 0).map { today.minusDays(it.toLong()) in ds },
                    lastSuccessMs = s?.lastSuccessMs, lastError = s?.lastError,
                    filter = DataHealthRows.filterLabel(s?.filterField), backfill = DataHealthRows.backfill(s, now),
                )
            }.sortedWith(compareBy({ it.status.ordinal != Status.ERROR.ordinal }, { it.type.ordinal }))
            DataHealthUi(
                nowMs = now, fake = m.fake,
                auth = when (val a = m.auth) {
                    AuthState.Unknown -> "Not checked yet"
                    is AuthState.SignedIn -> "Signed in · ${a.grantedScopes.size} scopes"
                    is AuthState.NeedsConsent -> "Sign-in needed"
                    is AuthState.Error -> "Error: ${a.message}"
                },
                needsSignIn = m.auth is AuthState.NeedsConsent || m.auth is AuthState.Error,
                consentExpiryMs = m.consent?.plus(7 * 86_400_000L),
                lastRunMs = m.lastRun?.first, lastRunSummary = m.lastRun?.second, syncing = m.syncing,
                notWorn24h = if (m.fake || hrTimes.isNotEmpty() || stateMap["heart-rate"]?.lastSuccessMs != null)
                    CoverageCalc.notWornGaps(hrTimes, now - 86_400_000L, now) else emptyList(),
                hrCount24h = hrTimes.size,
                dbBytes = holder.sizeBytes(m.fake), rawPages = raw, rows = rows,
            )
        }
    }

    fun syncNow() = actions.syncNow()
    fun setFake(on: Boolean) = viewModelScope.launch { settings.setFake(on); actions.syncNow() }
    fun signIn() = viewModelScope.launch { runCatching { auth.token() } }

    private data class Meta(val fake: Boolean, val consent: Long?, val auth: AuthState, val syncing: Boolean, val lastRun: Pair<Long, String>?)
    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    companion object {
        fun fmtTime(ms: Long?): String = ms?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime().toString().replace('T', ' ').take(16) } ?: "—"
    }
}
