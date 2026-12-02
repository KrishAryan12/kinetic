package dev.kinetic.local

import kotlinx.coroutines.flow.StateFlow

/** Lets screens sync on demand (pull to refresh) and show when a sync is running. Implemented in the app module. */
interface SyncTrigger {
    /** What's syncing right now ("open", "foreground", "pull"…), or null when idle. */
    val busy: StateFlow<String?>

    /** Fetches the latest readings now and returns a short line saying how it went. */
    suspend fun refresh(): String
}
