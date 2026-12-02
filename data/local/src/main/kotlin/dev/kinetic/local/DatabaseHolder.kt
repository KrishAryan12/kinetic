package dev.kinetic.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** Holds the open database for the current mode (real or fake) and swaps it when the mode changes. */
class DatabaseHolder(private val context: Context) {
    private val mutex = Mutex()
    private val _db = MutableStateFlow<KineticDatabase?>(null)
    val db: StateFlow<KineticDatabase?> = _db.asStateFlow()
    private var fake: Boolean? = null

    suspend fun get(fake: Boolean): KineticDatabase = mutex.withLock {
        val current = _db.value
        if (current != null && this.fake == fake) return current
        current?.close()
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { KineticDatabase.open(context, fake) }.also { this.fake = fake; _db.value = it }
    }

    companion object {
        /** A holder that already has [db] open (tests). */
        fun forTest(db: KineticDatabase, context: Context): DatabaseHolder =
            DatabaseHolder(context).also { it._db.value = db; it.fake = false }
    }

    /** Bytes used by the active database files (db + WAL + SHM). */
    fun sizeBytes(fake: Boolean): Long {
        val base = context.getDatabasePath(if (fake) KineticDatabase.FAKE_NAME else KineticDatabase.NAME)
        return listOf(base, File(base.path + "-wal"), File(base.path + "-shm")).sumOf { if (it.exists()) it.length() else 0L }
    }
}
