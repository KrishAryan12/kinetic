package dev.kinetic.local

import dev.kinetic.analytics.Ride
import dev.kinetic.analytics.Sport
import dev.kinetic.analytics.Track
import dev.kinetic.analytics.TrackCodec
import dev.kinetic.analytics.Trip
import dev.kinetic.analytics.TripAnalysis
import dev.kinetic.analytics.TripLeg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.UUID

/** A trip with its analysed rides. */
data class TripView(val trip: TripEntity, val analysis: TripAnalysis)

/**
 * Road trips: named groups of recorded rides across days. Grouping only; deleting a trip or removing a ride from it
 * never deletes a ride.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TripRepository(private val holder: DatabaseHolder, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao: Flow<KineticDao> = holder.db.filterNotNull().map { it.dao() }
    private suspend fun d(): KineticDao = (holder.db.value ?: holder.get(false)).dao()

    val trips: Flow<List<TripSummary>> = dao.flatMapLatest { it.observeTripSummaries() }
    val active: Flow<TripEntity?> = dao.flatMapLatest { it.observeActiveTrip() }

    /** Starts a trip. When [activate], every ride saved from now on joins it until you end it. */
    suspend fun create(name: String, activate: Boolean): String = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        d().upsertTrip(TripEntity(id, name.trim().ifBlank { "Road trip" }, clock(), false))
        if (activate) d().setActiveTrip(id)
        id
    }

    suspend fun rename(id: String, name: String) = withContext(Dispatchers.IO) {
        d().trip(id)?.let { d().upsertTrip(it.copy(name = name.trim().ifBlank { it.name })) }
    }

    /** Makes [id] the trip new rides join, or none with null. */
    suspend fun setActive(id: String?) = withContext(Dispatchers.IO) { d().setActiveTrip(id) }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) { d().deleteTripLegs(id); d().deleteTrip(id) }

    suspend fun add(tripId: String, trackId: String) = withContext(Dispatchers.IO) { d().upsertLeg(TripLegEntity(tripId, trackId, clock())) }
    suspend fun remove(tripId: String, trackId: String) = withContext(Dispatchers.IO) { d().deleteLeg(tripId, trackId) }

    /** After a recording is saved: adds it to the active trip, if there is one. Returns the trip's name. */
    suspend fun attachToActive(trackId: String): String? = withContext(Dispatchers.IO) {
        val t = d().activeTrip() ?: return@withContext null
        d().upsertLeg(TripLegEntity(t.id, trackId, clock())); t.name
    }

    fun tripsOfTrack(trackId: String): Flow<List<String>> = dao.flatMapLatest { it.observeTripsOfTrack(trackId) }

    /** The trip with every ride decoded and analysed (off the main thread). */
    fun trip(id: String): Flow<TripView?> = dao.flatMapLatest { d ->
        combine(d.observeTrip(id), d.observeTripTracks(id), d.observeTripTitles(id).map { l -> l.associate { it.id to it.title } }) { trip, tracks, names ->
            trip?.let { tr ->
                val legs = tracks.mapNotNull { t ->
                    val sp = Sport.of(t.sport) ?: return@mapNotNull null
                    val logId = t.logId ?: return@mapNotNull null
                    val pts = runCatching { TrackCodec.decode(t.points) }.getOrNull()?.takeIf { it.size >= 2 } ?: return@mapNotNull null
                    val a = Track.analyze(pts, sp, t.baro)
                    TripLeg(t.id, logId, names[logId], a, Ride.stats(a))
                }
                TripView(tr, Trip.analyze(legs, ZoneId.systemDefault()))
            }
        }
    }.flowOn(Dispatchers.Default)
}
