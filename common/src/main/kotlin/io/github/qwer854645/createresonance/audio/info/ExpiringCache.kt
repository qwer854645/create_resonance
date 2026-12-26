package io.github.qwer854645.createresonance.audio.info

/** Small access-ordered cache; expiry is checked on every access and insertion. */
internal class ExpiringCache<K, V>(
    private val capacity: Int,
    private val ttlMillis: Long,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class Entry<V>(val value: V, val insertedAt: Long)
    private val entries = LinkedHashMap<K, Entry<V>>(16, 0.75f, true)

    init {
        require(capacity > 0 && ttlMillis > 0)
    }

    @Synchronized operator fun get(key: K): V? {
        removeExpired()
        return entries[key]?.value
    }

    @Synchronized operator fun set(key: K, value: V) {
        removeExpired()
        entries[key] = Entry(value, clock())
        while (entries.size > capacity) entries.remove(entries.keys.first())
    }

    @Synchronized fun remove(key: K) { entries.remove(key) }
    @Synchronized fun clear() { entries.clear() }
    @Synchronized fun size(): Int {
        removeExpired()
        return entries.size
    }

    private fun removeExpired() {
        val now = clock()
        entries.entries.removeIf { now - it.value.insertedAt >= ttlMillis || now < it.value.insertedAt }
    }
}
