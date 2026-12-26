package io.github.qwer854645.createresonance.audio.stream

/** Queue-owned bytes with a read cursor, so partial reads never copy the remainder. */
internal class ByteChunk(private val bytes: ByteArray) {
    private var offset = 0
    val remaining: Int get() = bytes.size - offset

    fun drain(destination: ByteArray, destinationOffset: Int, length: Int): Int {
        val count = minOf(length, remaining)
        bytes.copyInto(destination, destinationOffset, offset, offset + count)
        offset += count
        return count
    }
}
