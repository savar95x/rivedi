package dev.savar.rivedi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The first restore from Drive (0.95.31, the owner's ask): after a fresh install and turning sync on, the journal
 * arrives in one go at the end of the first sync, so Diary, Watchlist and Rewind looked empty while Settings
 * already counted the memos in Drive. While it runs, those screens show "Restoring your journal" in place of their
 * empty state.
 *
 * It must never claim a restore that isn't happening. So it only starts once Drive's listing is in, from facts:
 * this phone holds nothing at all (no titles or watches, not even deleted ones) **and** Drive has journal files to
 * download. A phone with anything on it, a Drive with nothing (or only memos) in it, and every routine sync never
 * show it. It ends the moment the downloads are merged; a failure during the downloads turns it into
 * [Shown.Failed] (with Try again), never an endless spinner, and the next sync that runs to its end, or turning
 * sync off, clears that. Pure state, driven by [Drive], tested in RestoreTest. Call from the main thread.
 */
class RestoreTracker {
    sealed interface Shown {
        /** [done] of [total] journal files downloaded. */
        data class Restoring(val done: Int, val total: Int) : Shown {
            val progress: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
        }

        /** The restore stopped part way; [offline] when the connection dropped, else Drive refused or failed. */
        data class Failed(val offline: Boolean) : Shown
    }

    var shown by mutableStateOf<Shown?>(null)
        private set

    val restoring: Boolean get() = shown is Shown.Restoring

    /**
     * Drive's listing is in: [localItems] titles and watches on this phone (deleted ones included), [pulling]
     * journal files about to be downloaded.
     */
    fun listed(localItems: Int, pulling: Int) {
        shown = if (localItems == 0 && pulling > 0) Shown.Restoring(0, pulling) else null
    }

    fun progress(done: Int) {
        val s = shown as? Shown.Restoring ?: return
        shown = s.copy(done = done.coerceIn(s.done, s.total))
    }

    /** The downloads are in the journal: the screens fill from here. */
    fun merged() {
        if (shown is Shown.Restoring) shown = null
    }

    /** The sync stopped with an error. Only a restore under way becomes a failure; any other sync error isn't one. */
    fun failed(offline: Boolean) {
        if (shown is Shown.Restoring) shown = Shown.Failed(offline)
    }

    /** A sync ran to its end. */
    fun synced() {
        shown = null
    }

    /** Sync turned off (or reset for screenshots). */
    fun off() {
        shown = null
    }
}
