package io.github.qwer854645.createresonance.audio.player

import io.github.qwer854645.createresonance.audio.info.AudioInfo
import io.github.qwer854645.createresonance.audio.source.StreamAudioSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class SourceStreamResolverTest {
    private class TrackedStream(private val failure: Exception? = null) : ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) {
        var closes = 0
        override fun read(bytes: ByteArray, off: Int, len: Int): Int {
            failure?.let { throw it }
            return super.read(bytes, off, len)
        }
        override fun close() { closes++ }
    }

    private fun source(stream: TrackedStream) = StreamAudioSource({ stream }, AudioInfo("local", 10, "test", 48_000f, false))

    @Test fun `seek past EOF closes stream`() = runBlocking {
        val stream = TrackedStream()
        val result = SourceStreamResolver.resolveInputStream(source(stream), 1.0)
        assertEquals(SourceStreamResolver.Result.StreamStatus.FINISHED, result.status)
        assertNull(result.inputStream)
        assertEquals(1, stream.closes)
    }

    @Test fun `successful resolution transfers ownership`() = runBlocking {
        val stream = TrackedStream()
        val result = SourceStreamResolver.resolveInputStream(source(stream))
        assertSame(stream, result.inputStream)
        assertEquals(0, stream.closes)
        result.inputStream!!.close()
        assertEquals(1, stream.closes)
    }

    @Test fun `read failure closes stream`() {
        val stream = TrackedStream(IOException("read failed"))
        assertThrows(IOException::class.java) { runBlocking { SourceStreamResolver.resolveInputStream(source(stream), 1.0) } }
        assertEquals(1, stream.closes)
    }

    @Test fun `cancellation closes stream and remains cancellation`() {
        val stream = TrackedStream(CancellationException("cancelled"))
        assertThrows(CancellationException::class.java) { runBlocking { SourceStreamResolver.resolveInputStream(source(stream), 1.0) } }
        assertEquals(1, stream.closes)
    }
}
