package io.github.qwer854645.createresonance.content.kinetics.musicBox

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class PlaybackHeartbeatTest {
    @Test fun `each identity sends once per interval including negative hashes`() {
        for (hash in listOf(Int.MIN_VALUE, -201, -1, 0, 1, 199, Int.MAX_VALUE)) {
            val ticks = (0L until 600L).filter { playbackHeartbeatDue(it, hash) }
            assertEquals(3, ticks.size)
            assertEquals(200L, ticks[1] - ticks[0])
            assertEquals(200L, ticks[2] - ticks[1])
        }
    }

    @Test fun `different phases do not all send on the same tick`() {
        for (tick in 0L until 200L) {
            assertEquals(1, (0 until 200).count { playbackHeartbeatDue(tick, it) })
        }
    }
}
