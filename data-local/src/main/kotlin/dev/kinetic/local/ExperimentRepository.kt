package dev.kinetic.local

import dev.kinetic.analytics.ExpPhase
import dev.kinetic.analytics.ExpResult
import dev.kinetic.analytics.Experiment
import dev.kinetic.analytics.Experiments
import dev.kinetic.analytics.Feature
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.util.UUID

data class ExperimentView(val e: Experiment, val stopped: Boolean, val outcome: Feature?, val result: ExpResult, val answers: Map<Long, Boolean>, val phaseToday: ExpPhase?)

/** N-of-1 experiments: definitions and daily answers in the encrypted DB; outcomes read from Explore's day table. */
@OptIn(ExperimentalCoroutinesApi::class)
class ExperimentRepository(private val holder: DatabaseHolder, private val repo: HealthRepository, private val explore: ExploreRepository, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao = holder.db.filterNotNull().map { it.dao() }
    private suspend fun d() = dao.first()

    private fun toModel(x: ExperimentEntity) = Experiment(x.id, x.title, x.behaviour, x.outcomeKey, x.wantHigher, x.startDay, x.baselineDays, x.interventionDays, x.lag)

    val experiments: Flow<List<ExperimentView>> = dao.flatMapLatest { db ->
        combine(db.observeExperiments(), db.observeExperimentDays(), explore.result) { exps, days, r ->
            val today = repo.today().toEpochDay()
            exps.map { x ->
                val e = toModel(x)
                val f = r?.matrix?.feature(e.outcomeKey)
                val col = r?.matrix?.col(e.outcomeKey)
                val outcome = if (col == null) emptyMap() else r.matrix.days.indices.filter { col[it] != null }.associate { r.matrix.days[it] to col[it]!! }
                val answers = days.filter { it.experimentId == e.id }.associate { it.day to it.done }
                val end = x.stoppedMs?.let { repo.today().toEpochDay() } ?: today
                ExperimentView(e, x.stoppedMs != null, f, Experiments.evaluate(e, outcome, answers, end) { v -> f?.fmt(v) ?: "%.1f".format(v) }, answers, e.phaseOn(today))
            }
        }
    }

    /** Starts tomorrow by default, so baseline days are untouched by the decision to experiment. */
    suspend fun start(title: String, behaviour: String, outcomeKey: String, wantHigher: Boolean, lag: Int, baselineDays: Int = 14, interventionDays: Int = 14, startDay: Long = repo.today().toEpochDay() + 1): String {
        val id = "x:" + UUID.randomUUID().toString().take(8)
        d().upsertExperiment(ExperimentEntity(id, title.trim(), behaviour.trim(), outcomeKey, wantHigher, startDay, baselineDays, interventionDays, lag, clock()))
        return id
    }

    suspend fun answer(id: String, day: Long, done: Boolean) = d().upsertExperimentDay(ExperimentDayEntity(id, day, done, clock()))

    suspend fun stop(id: String) {
        val db = d(); val x = db.observeExperiments().first().firstOrNull { it.id == id } ?: return
        db.upsertExperiment(x.copy(stoppedMs = clock()))
    }

    suspend fun delete(id: String) { val db = d(); db.deleteExperimentDays(id); db.deleteExperiment(id) }
}
