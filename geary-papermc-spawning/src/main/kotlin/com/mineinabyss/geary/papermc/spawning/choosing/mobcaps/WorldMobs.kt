package com.mineinabyss.geary.papermc.spawning.choosing.mobcaps

import com.mineinabyss.geary.papermc.spawning.components.SpawnCategory
import net.minecraft.world.phys.AABB
import org.bukkit.entity.LivingEntity
import kotlin.math.floor

/** [categoryOf] returns null for mobs that should not count */
internal class WorldMobs(private val categoryOf: (LivingEntity) -> SpawnCategory?) {
    private data class Column(val x: Int, val z: Int)

    private inner class Mob(val entity: LivingEntity, val box: AABB) {
        // Resolved on first count, MythicMobs only registers a mob after it was added to the world
        var category: SpawnCategory? = null
            get() = field ?: categoryOf(entity).also { field = it }
    }

    private val columns = HashMap<Column, MutableList<Mob>>()
    private var widestHalfWidth = 0.0

    fun add(entity: LivingEntity, box: AABB) {
        widestHalfWidth = maxOf(widestHalfWidth, box.xsize / 2, box.zsize / 2)
        val center = box.center
        columns.getOrPut(Column(columnOf(center.x), columnOf(center.z))) { mutableListOf() } += Mob(entity, box)
    }

    fun countCategories(searchBox: AABB): MutableMap<SpawnCategory, Int> {
        // Mobs match on hitbox overlap, so their centre can be outside the box by up to half the widest hitbox
        val reach = searchBox.inflate(widestHalfWidth)
        val counts = mutableMapOf<SpawnCategory, Int>()
        for (x in columnOf(reach.minX)..columnOf(reach.maxX)) {
            for (z in columnOf(reach.minZ)..columnOf(reach.maxZ)) {
                columns[Column(x, z)]?.forEach { mob ->
                    if (mob.box.intersects(searchBox)) mob.category?.let { counts.merge(it, 1, Int::plus) }
                }
            }
        }
        return counts
    }

    private fun columnOf(coord: Double) = floor(coord / COLUMN_SIZE).toInt()

    private companion object {
        // A 220 block cap radius visits about 64 of them
        const val COLUMN_SIZE = 64
    }
}
