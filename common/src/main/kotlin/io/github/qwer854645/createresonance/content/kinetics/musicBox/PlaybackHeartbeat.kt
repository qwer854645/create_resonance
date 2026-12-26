package io.github.qwer854645.createresonance.content.kinetics.musicBox

/** Spread full repair snapshots across 200 ticks without changing their interval. */
internal fun playbackHeartbeatDue(gameTime: Long, identityHash: Int): Boolean =
    Math.floorMod(gameTime, 200L) == Math.floorMod(identityHash, 200).toLong()
