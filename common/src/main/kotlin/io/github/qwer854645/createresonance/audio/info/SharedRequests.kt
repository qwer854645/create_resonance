package io.github.qwer854645.createresonance.audio.info

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/** Shares work while callers are waiting; the final departing caller cancels unused work. */
internal class SharedRequests<K, V> {
    private class Entry<V>(val task: Deferred<V>, var waiters: Int = 0)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val requests = HashMap<K, Entry<V>>()

    suspend fun get(key: K, load: suspend () -> V): V {
        val entry = synchronized(lock) {
            requests.getOrPut(key) {
                Entry(scope.async(start = CoroutineStart.LAZY) { load() })
            }.also { it.waiters++ }
        }
        try {
            return entry.task.await()
        } finally {
            synchronized(lock) {
                entry.waiters--
                if (entry.waiters == 0) {
                    if (requests[key] === entry) requests.remove(key)
                    entry.task.cancel()
                }
            }
        }
    }

    fun clear() = synchronized(lock) {
        val previous = requests.values.toList()
        requests.clear()
        previous.forEach { it.task.cancel() }
    }
}
