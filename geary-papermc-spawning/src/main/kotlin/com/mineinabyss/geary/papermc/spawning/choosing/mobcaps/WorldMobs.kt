package com.mineinabyss.geary.papermc.spawning.choosing.mobcaps

import com.mineinabyss.geary.papermc.spawning.components.SpawnCategory
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import net.minecraft.world.phys.AABB
import org.bukkit.entity.LivingEntity
import kotlin.math.floor
import kotlin.math.max

/**
 * Mobs in a world as of [tick], plus any added since.
 * [categoryOf] returns null for mobs that should not count
 */
internal class WorldMobs(val tick: Int, private val categoryOf: (LivingEntity) -> SpawnCategory?) {
    // Resolved on first count, MythicMobs only registers a mob after it was added to the world
    private class Mob(val entity: LivingEntity, val box: AABB, var category: SpawnCategory? = null)

    // Keyed by the column holding the centre of each hitbox
    private val columns = Long2ObjectOpenHashMap<ArrayList<Mob>>()
    private var widestHalfWidth = 0.0

    fun add(entity: LivingEntity, box: AABB) {
        widestHalfWidth = max(widestHalfWidth, max(box.maxX - box.minX, box.maxZ - box.minZ) / 2)
        val key = columnKey(columnOf((box.minX + box.maxX) / 2), columnOf((box.minZ + box.maxZ) / 2))
        val column = columns.get(key) ?: ArrayList<Mob>().also { columns.put(key, it) }
        column.add(Mob(entity, box))
    }

    // Mobs match on hitbox overlap, so columns are searched past the box by the widest hitbox
    fun countCategories(searchBox: AABB): MutableMap<SpawnCategory, Int> {
        val counts = HashMap<SpawnCategory, Int>()
        val zRange = columnOf(searchBox.minZ - widestHalfWidth)..columnOf(searchBox.maxZ + widestHalfWidth)
        for (columnX in columnOf(searchBox.minX - widestHalfWidth)..columnOf(searchBox.maxX + widestHalfWidth)) for (columnZ in zRange) {
            val column = columns.get(columnKey(columnX, columnZ)) ?: continue
            for (i in column.indices) {
                val mob = column[i]
                if (!mob.box.intersects(searchBox)) continue
                val category = mob.category ?: categoryOf(mob.entity)?.also { mob.category = it } ?: continue
                counts.merge(category, 1, Int::plus)
            }
        }
        return counts
    }

    private fun columnOf(coord: Double): Int = floor(coord).toInt() shr COLUMN_SHIFT

    private fun columnKey(columnX: Int, columnZ: Int): Long = (columnX.toLong() shl 32) or (columnZ.toLong() and 0xFFFFFFFFL)

    private companion object {
        // 64 block columns, a 220 block cap radius visits about 64 of them
        const val COLUMN_SHIFT = 6
    }
}
