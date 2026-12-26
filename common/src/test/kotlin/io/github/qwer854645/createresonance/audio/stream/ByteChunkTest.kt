package io.github.qwer854645.createresonance.audio.stream

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ByteChunkTest {
    @Test fun `partial reads preserve order and destination boundaries`() {
        val chunk = ByteChunk(byteArrayOf(1, 2, 3, 4, 5))
        val destination = ByteArray(9) { -1 }
        assertEquals(2, chunk.drain(destination, 1, 2))
        assertEquals(3, chunk.remaining)
        assertEquals(3, chunk.drain(destination, 4, 5))
        assertEquals(0, chunk.remaining)
        assertEquals(0, chunk.drain(destination, 0, 1))
        assertArrayEquals(byteArrayOf(-1, 1, 2, -1, 3, 4, 5, -1, -1), destination)
    }
}
