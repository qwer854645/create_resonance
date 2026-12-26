package io.github.qwer854645.createresonance.content.kinetics.musicBox

import net.minecraft.core.BlockPos
import net.minecraft.world.level.Level
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Server-thread-only index. Neither keys nor values keep an unloaded world alive. */
internal object MusicBoxIndex {
    private val worlds = WeakHashMap<Level, MutableMap<Long, MutableMap<BlockPos, WeakReference<MusicBoxBlockEntity>>>>()

    private fun chunkKey(x: Int, z: Int): Long = (x.toLong() shl 32) xor (z.toLong() and 0xffffffffL)

    fun register(box: MusicBoxBlockEntity) {
        val level = box.level ?: return
        if (level.isClientSide) return
        val pos = box.blockPos
        worlds.getOrPut(level) { HashMap() }
            .getOrPut(chunkKey(pos.x shr 4, pos.z shr 4)) { HashMap() }[pos] = WeakReference(box)
    }

    fun remove(box: MusicBoxBlockEntity) {
        val world = worlds[box.level] ?: return
        val pos = box.blockPos
        val key = chunkKey(pos.x shr 4, pos.z shr 4)
        val chunk = world[key] ?: return
        if (chunk[pos]?.get() === box) chunk.remove(pos)
        if (chunk.isEmpty()) world.remove(key)
    }

    fun nearby(level: Level, origin: BlockPos, radius: Int): List<MusicBoxBlockEntity> {
        val world = worlds[level] ?: return emptyList()
        val result = ArrayList<MusicBoxBlockEntity>()
        for (x in ((origin.x - radius) shr 4)..((origin.x + radius) shr 4)) {
            for (z in ((origin.z - radius) shr 4)..((origin.z + radius) shr 4)) {
                val key = chunkKey(x, z)
                val entries = world[key] ?: continue
                val iterator = entries.values.iterator()
                while (iterator.hasNext()) {
                    val box = iterator.next().get()
                    if (box == null || box.isRemoved || box.level !== level) iterator.remove()
                    else result.add(box)
                }
                if (entries.isEmpty()) world.remove(key)
            }
        }
        return result
    }
}
