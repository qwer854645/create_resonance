package io.github.qwer854645.createresonance.foundation.network.packet

import io.github.qwer854645.createresonance.content.kinetics.musicBox.MusicBoxBlockEntity
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag

/** Playback state only: deliberately excludes the score inventory and MIDI bytes. */
@Serializable
class MusicBoxPlaybackPacket(
    @Contextual val blockPos: BlockPos,
    val playerId: String,
    @Contextual val playback: CompoundTag,
) : ModPacket, S2CPacket {
    override fun handle(context: ModPacket.Context): Boolean {
        Minecraft.getInstance().execute {
            val level = Minecraft.getInstance().level ?: return@execute
            val box = level.getBlockEntity(blockPos) as? MusicBoxBlockEntity ?: return@execute
            if (box.behaviour.playerId() == playerId) box.behaviour.applyPlaybackSnapshot(playback)
        }
        return true
    }
}
