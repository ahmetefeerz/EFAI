package app.efai.domain.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * A short "Undo" window in front of an irreversible action (deleting a conversation).
 *
 * [schedule] hides the item at once ([pending]) and runs [commit] only after [windowMs]; [undo]
 * inside the window cancels it. The animation that accompanies a deletion is purely visual and
 * never drives this class, so an interrupted animation cannot lose or half-delete data. If the
 * process dies inside the window nothing was deleted: the safe direction.
 *
 * [scope] should outlive the screen (the application scope) so that leaving the screen does not
 * cancel a pending commit.
 */
class UndoWindow<K : Any>(
    private val scope: CoroutineScope,
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val commit: suspend (K) -> Unit,
) {
    private val jobs = HashMap<K, Job>()
    private val _pending = MutableStateFlow<Set<K>>(emptySet())
    /** Items hidden from the UI and awaiting [commit]. */
    val pending: StateFlow<Set<K>> = _pending

    fun schedule(key: K) {
        synchronized(jobs) {
            if (key in jobs) return
            _pending.update { it + key }
            jobs[key] = scope.launch {
                delay(windowMs)
                finish(key)
            }
        }
    }

    /** Returns true if [key] was still pending and is now restored. */
    fun undo(key: K): Boolean {
        val job = synchronized(jobs) { jobs.remove(key) } ?: return false
        job.cancel()
        _pending.update { it - key }
        return true
    }

    /** Commits everything pending now (e.g. the user deleted another item and dismissed the bar). */
    fun commitAll() {
        val keys = synchronized(jobs) { jobs.keys.toList() }
        keys.forEach { k -> synchronized(jobs) { jobs.remove(k) }?.cancel(); scope.launch { runCommit(k) } }
    }

    private suspend fun finish(key: K) {
        synchronized(jobs) { jobs.remove(key) }
        runCommit(key)
    }

    private suspend fun runCommit(key: K) {
        try { commit(key) } finally { _pending.update { it - key } }
    }

    companion object { const val DEFAULT_WINDOW_MS = 6_000L }
}
