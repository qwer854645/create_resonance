package io.github.qwer854645.createresonance.audio.info

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicInteger

class SharedRequestsTest {
    @Test fun `concurrent waiters share work and one cancellation does not stop others`() = runBlocking {
        withTimeout(5000) {
            val requests = SharedRequests<String, Int>()
            val started = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            val calls = AtomicInteger()
            val first = async { requests.get("url") { calls.incrementAndGet(); started.complete(Unit); finish.await(); 42 } }
            started.await()
            val second = async { requests.get("url") { calls.incrementAndGet(); -1 } }
            yield()
            first.cancelAndJoin()
            finish.complete(Unit)
            assertEquals(42, second.await())
            assertEquals(1, calls.get())
        }
    }

    @Test fun `last waiter cancellation stops unused work`() = runBlocking {
        withTimeout(5000) {
            val requests = SharedRequests<String, Int>()
            val started = CompletableDeferred<Unit>()
            val stopped = CompletableDeferred<Unit>()
            val waiter = async {
                requests.get("url") {
                    try { started.complete(Unit); awaitCancellation() }
                    finally { stopped.complete(Unit) }
                }
            }
            started.await()
            waiter.cancelAndJoin()
            stopped.await()
            assertEquals(2, requests.get("url") { 2 })
        }
    }

    @Test fun `clear cancels old work and permits new requests`() = runBlocking {
        withTimeout(5000) {
            val requests = SharedRequests<String, Int>()
            val started = CompletableDeferred<Unit>()
            val waiter = async { requests.get("url") { started.complete(Unit); awaitCancellation() } }
            started.await()
            requests.clear()
            waiter.join()
            assertTrue(waiter.isCancelled)
            assertEquals(3, requests.get("url") { 3 })
        }
    }

    @Test fun `failed work can be retried`() = runBlocking {
        val requests = SharedRequests<String, Int>()
        try {
            requests.get("url") { throw IllegalStateException("probe failed") }
            fail<Unit>("Expected failure")
        } catch (_: IllegalStateException) { }
        assertEquals(4, requests.get("url") { 4 })
    }
}
