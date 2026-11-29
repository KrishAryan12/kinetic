package dev.kinetic.feature.log

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kinetic.analytics.Activity
import dev.kinetic.analytics.ActivityLoad
import dev.kinetic.analytics.Verdict
import dev.kinetic.health.LogKind
import dev.kinetic.local.HealthRepository
import dev.kinetic.local.LogEntity
import dev.kinetic.local.LogRepository
import dev.kinetic.local.Settings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class Entry(val key: String, val kind: LogKind, val title: String, val detail: String, val startMs: Long, val status: WriteStatus, val needsConfirm: Boolean, val rejected: Boolean)

data class LogUi(
    val date: LocalDate,
    val tags: List<String>,
    val marked: Set<String>,
    val entries: List<Entry>,
    val writeBack: Boolean,
    val pending: Int,
    val fake: Boolean,
    val writeDeclined: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LogViewModel @Inject constructor(
    private val repo: HealthRepository,
    private val logs: LogRepository,
    private val settings: Settings,
    private val actions: LogActions,
) : ViewModel() {
    private val zone get() = ZoneId.systemDefault()

    init { viewModelScope.launch { logs.ensureDefaultTags() } }

    val ui: StateFlow<LogUi?> = run {
        val today = repo.today()
        val from = repo.dayStartMs(today.minusDays(6)); val to = repo.dayStartMs(today.plusDays(1))
        val entries = combine(repo.activities(from, to), logs.logs(from, to), settings.writeBack) { acts, ls, wb ->
            val byId = ls.associateBy { it.id }
            val a = acts.map { x ->
                Entry(x.key, LogKind.ACTIVITY, x.label, "${hm(x.minutes)} · ${LogModel.originText(x)}", x.startMs, LogModel.status(x, byId, wb), x.needsConfirm, x.rejected)
            }
            val other = ls.filter { it.kind != "ACTIVITY" }.map { l ->
                val kind = LogKind.valueOf(l.kind)
                val title = if (kind == LogKind.WATER) "Water" else l.title ?: "Meal"
                val detail = if (kind == LogKind.WATER) "${l.ml?.toInt() ?: "—"} ml" else listOfNotNull(l.kcal?.let { "${it.toInt()} kcal" }, LogModel.mealTypes.firstOrNull { it.first == l.mealType }?.second).joinToString(" · ").ifEmpty { "Meal" }
                Entry("l:${l.id}", kind, title, detail, l.startMs, LogModel.status(l, wb), false, false)
            }
            (a + other).sortedByDescending { it.startMs } to wb
        }
        combine(entries, logs.tags, logs.marks(today, today), logs.pendingCount, settings.fakeMode) { (e, wb), tags, marks, pending, fake ->
            LogUi(today, tags.map { it.name }, marks.map { it.tag }.toSet(), e, wb, pending, fake, actions.writeDeclined)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    }

    fun toggleTag(tag: String, on: Boolean) = viewModelScope.launch { logs.setTag(tag, repo.today(), on) }
    fun addTag(name: String) = viewModelScope.launch { logs.addTag(name); logs.setTag(name.trim(), repo.today(), true) }

    fun setWriteBack(on: Boolean) = viewModelScope.launch {
        settings.setWriteBack(on)
        if (on) { actions.allowWritePrompt(); actions.pushWrites() }
    }

    fun retryWrites() { actions.allowWritePrompt(); actions.pushWrites() }

    /** Quick water entry, no editor. */
    fun water(ml: Int) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        logs.save(null, LogKind.WATER, null, "Water", now, now + 60_000, ml = ml.toDouble())
        actions.pushWrites()
    }

    fun verdict(key: String, v: Verdict?) = viewModelScope.launch {
        if (key.startsWith("r:")) logs.note(key.drop(2), verdict = v, clearVerdict = v == null)
    }
}

/** Editor state for a new or existing log. Route args: kind (ACTIVITY | MEAL | WATER), id (optional), type (optional preset). */
@HiltViewModel
class EditorViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val logs: LogRepository,
    private val repo: HealthRepository,
    private val actions: LogActions,
) : ViewModel() {
    val id: String? = saved.get<String>("id")?.takeIf { it.isNotBlank() && it != "new" }
    val kind = MutableStateFlow(runCatching { LogKind.valueOf(saved.get<String>("kind") ?: "ACTIVITY") }.getOrDefault(LogKind.ACTIVITY))

    val type = MutableStateFlow(saved.get<String>("type")?.takeIf { it.isNotBlank() && it != "none" } ?: "BADMINTON")
    val minutes = MutableStateFlow(60)
    val startMs = MutableStateFlow(LogModel.defaultStart(System.currentTimeMillis(), 60))
    val rpe = MutableStateFlow<Int?>(null)
    val notes = MutableStateFlow("")
    val title = MutableStateFlow("")
    val kcal = MutableStateFlow("")
    val ml = MutableStateFlow("500")
    val mealType = MutableStateFlow(LogModel.mealTypeFor(java.time.LocalTime.now().hour))
    val loaded = MutableStateFlow(id == null)

    init {
        if (id != null) viewModelScope.launch {
            logs.log(id).first()?.let { e -> load(e) }
            loaded.value = true
        }
    }

    private fun load(e: LogEntity) {
        kind.value = LogKind.valueOf(e.kind)
        e.type?.let { type.value = it }
        startMs.value = e.startMs
        minutes.value = ((e.endMs - e.startMs) / 60_000).toInt().coerceAtLeast(1)
        rpe.value = e.rpe; notes.value = e.notes.orEmpty(); title.value = e.title.orEmpty()
        kcal.value = e.kcal?.let { "%.0f".format(it) }.orEmpty(); ml.value = e.ml?.let { "%.0f".format(it) }.orEmpty()
        e.mealType?.let { mealType.value = it }
    }

    /** Keeps the end where it is when the duration changes for a session that ends "now". */
    fun setMinutes(m: Int) { minutes.value = m.coerceIn(5, 600) }

    fun setStart(date: LocalDate, hour: Int, minute: Int) {
        startMs.value = date.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    val startDate: LocalDate get() = Instant.ofEpochMilli(startMs.value).atZone(ZoneId.systemDefault()).toLocalDate()

    fun canSave(): Boolean = when (kind.value) {
        LogKind.ACTIVITY -> true
        LogKind.MEAL -> title.value.isNotBlank()
        LogKind.WATER -> (LogModel.number(ml.value) ?: 0.0) > 0
    }

    fun save(done: () -> Unit) = viewModelScope.launch {
        val s = startMs.value
        when (kind.value) {
            LogKind.ACTIVITY -> logs.save(id, LogKind.ACTIVITY, type.value, null, s, s + minutes.value * 60_000L, rpe = rpe.value, notes = notes.value)
            LogKind.MEAL -> logs.save(id, LogKind.MEAL, null, title.value, s, s + 60_000, kcal = LogModel.number(kcal.value), mealType = mealType.value, notes = notes.value)
            LogKind.WATER -> logs.save(id, LogKind.WATER, null, "Water", s, s + 60_000, ml = LogModel.number(ml.value))
        }
        actions.pushWrites()
        done()
    }

    fun delete(done: () -> Unit) = viewModelScope.launch {
        id?.let { logs.delete(it) }
        actions.pushWrites()
        done()
    }

    fun today() = repo.today()
}

data class ActivityUi(
    val activity: Activity,
    val hr: List<Pair<Long, Double>>,
    val load: ActivityLoad.Result?,
    val restHr: Double?,
    val maxHr: Double?,
    val history: List<Activity>,
    val status: WriteStatus,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ActivityViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repo: HealthRepository,
    private val logs: LogRepository,
    private val settings: Settings,
    private val actions: LogActions,
) : ViewModel() {
    val key: String = android.net.Uri.decode(saved.get<String>("key").orEmpty())

    val ui: StateFlow<ActivityUi?> = repo.activity(key).flatMapLatest { a ->
        if (a == null) flowOf(null) else {
            val now = System.currentTimeMillis()
            val histFrom = now - 60 * 86_400_000L
            combine(
                repo.heartRate(a.startMs - 5 * 60_000L, a.endMs + 5 * 60_000L),
                repo.loadBaselines(),
                repo.activities(histFrom, now),
                combine(logs.logs(a.startMs - 1, a.endMs + 1), settings.writeBack) { l, wb -> LogModel.status(a, l.associateBy { it.id }, wb) },
            ) { hr, base, hist, status ->
                val (rest, max) = base
                val same = hist.filter { it.type == a.type && !it.rejected }.takeLast(10)
                ActivityUi(a, hr, ActivityLoad.compute(hr, a.startMs, a.endMs, rest, max), rest, max, same, status)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun verdict(v: Verdict?) = viewModelScope.launch { ui.value?.activity?.remoteId?.let { logs.note(it, verdict = v, clearVerdict = v == null) } }

    /** Relabel / rate a band-only session locally (never uploaded). Logged sessions are edited in the editor. */
    fun annotate(type: String? = null, rpe: Int? = null, notes: String? = null) = viewModelScope.launch {
        val a = ui.value?.activity ?: return@launch
        val local = a.localId
        if (local != null) {
            val e = logs.log(local).first() ?: return@launch
            logs.save(e.id, LogKind.ACTIVITY, type ?: e.type, e.title, e.startMs, e.endMs, rpe = rpe ?: e.rpe, notes = notes ?: e.notes)
            actions.pushWrites()
        } else a.remoteId?.let { logs.note(it, typeOverride = type, rpe = rpe, notes = notes) }
    }
}

fun hm(min: Int) = if (min >= 60) "${min / 60} h ${"%02d".format(min % 60)} min" else "$min min"
