package io.github.qwer854645.createresonance.audio.info

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ExpiringCacheTest {
    @Test fun `evicts least recently used entry at capacity`() {
        val cache = ExpiringCache<String, Int>(2, 1000) { 0L }
        cache["a"] = 1
        cache["b"] = 2
        assertEquals(1, cache["a"])
        cache["c"] = 3
        assertNull(cache["b"])
        assertEquals(2, cache.size())
    }

    @Test fun `removes expired entries even when a different key is accessed`() {
        var now = 0L
        val cache = ExpiringCache<String, Int>(2, 100) { now }
        cache["a"] = 1
        now = 100
        cache["b"] = 2
        assertNull(cache["a"])
        assertEquals(1, cache.size())
        cache.clear()
        assertEquals(0, cache.size())
    }
}
