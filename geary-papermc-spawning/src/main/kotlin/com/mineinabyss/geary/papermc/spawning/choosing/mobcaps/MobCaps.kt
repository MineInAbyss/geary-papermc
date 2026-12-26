package com.mineinabyss.geary.papermc.spawning.choosing.mobcaps

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent
import com.google.common.cache.CacheBuilder
import com.mineinabyss.geary.papermc.spawning.components.SpawnCategory
import com.mineinabyss.geary.papermc.spawning.config.SpawnConfig
import com.mineinabyss.geary.papermc.spawning.config.SpawnEntry
import com.mineinabyss.geary.papermc.tracking.entities.toGearyOrNull
import com.mineinabyss.idofront.nms.aliases.toNMS
import com.mineinabyss.idofront.plugin.Plugins
import io.lumine.mythic.bukkit.MythicBukkit
import net.minecraft.world.phys.AABB
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.craftbukkit.util.CraftLocation
import org.bukkit.entity.Entity
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.world.WorldUnloadEvent
import java.util.UUID
import kotlin.jvm.optionals.getOrNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

class MobCaps(
    config: SpawnConfig,
) : Listener {
    private val caps: Map<SpawnCategory, Int> = config.playerCaps
    private val defaultCapLimit: Int = config.defaultCap
    private val searchRadius: Int = config.range.playerCapRadius

    private val mythicLoaded: Boolean by lazy { Plugins.isEnabled("MythicMobs") }

    // MythicMobs config string reads are slow, so cache by mob type
    private val mobSpawnCategoryCache = CacheBuilder.newBuilder()
        .expireAfterWrite(1.minutes.toJavaDuration())
        .maximumSize(1000)
        .build<String, String>()

    private val entityCategoryCache = CacheBuilder.newBuilder()
        .expireAfterWrite(30.seconds.toJavaDuration())
        .build<UUID, SpawnCategory>()

    // Counts are shared by everyone in the same 16x16x16 section while they stay fresh,
    // and callers bump them as they spawn so the cap still holds between scans
    private val sectionCountsCache = CacheBuilder.newBuilder()
        .expireAfterWrite(2.seconds.toJavaDuration())
        .build<SectionKey, MutableMap<SpawnCategory, Int>>()

    private data class SectionKey(val world: UUID, val x: Int, val y: Int, val z: Int)

    // Main thread only
    private val worldMobsCache = CacheBuilder.newBuilder()
        .expireAfterWrite(1.seconds.toJavaDuration())
        .build<UUID, WorldMobs>()

    fun getCategory(entity: Entity): SpawnCategory =
        entityCategoryCache.get(entity.uniqueId) { computeCategory(entity) }

    private fun computeCategory(entity: Entity): SpawnCategory =
        entity.toGearyOrNull()?.get<SpawnCategory>() ?: mythicCategory(entity) ?: SpawnCategory.of(entity)

    private fun mythicCategory(entity: Entity): SpawnCategory? {
        if (!mythicLoaded) return null
        val mob = MythicBukkit.inst().mobManager.mobRegistry.getActiveMob(entity.uniqueId).getOrNull() ?: return null
        return SpawnCategory(mobSpawnCategoryCache.get(mob.mobType) {
            mob.type.config.getString("SpawnCategory") ?: "default"
        })
    }

    private fun scanWorld(world: World) = WorldMobs(::categoryUnlessRemoved).apply {
        world.toNMS().entities.all.forEach { addIfMob(it.bukkitEntity) }
    }

    private fun categoryUnlessRemoved(mob: LivingEntity): SpawnCategory? =
        if (mob.toNMS().isRemoved) null else getCategory(mob)

    private fun WorldMobs.addIfMob(entity: Entity) {
        if (entity is LivingEntity && entity !is Player) add(entity, entity.toNMS().boundingBox)
    }

    // Covers spawns as well as mobs loading in with their chunk
    @EventHandler
    fun EntityAddToWorldEvent.onAddToWorld() {
        worldMobsCache.getIfPresent(world.uid)?.addIfMob(entity)
    }

    @EventHandler
    fun WorldUnloadEvent.onUnload() {
        worldMobsCache.invalidate(world.uid)
    }

    // Counts the mobs World.getNearbyLivingEntities would return at the time of the last scan, plus those added to the world since
    private fun calculateCategoriesNear(location: Location): MutableMap<SpawnCategory, Int> {
        val diameter = searchRadius * 2.0
        return worldMobsCache.get(location.world.uid) { scanWorld(location.world) }
            .countCategories(AABB.ofSize(CraftLocation.toVec3(location), diameter, diameter, diameter))
    }

    fun countsNear(location: Location): MutableMap<SpawnCategory, Int> {
        val key = SectionKey(location.world.uid, location.blockX shr 4, location.blockY shr 4, location.blockZ shr 4)
        return sectionCountsCache.get(key) { calculateCategoriesNear(location) }
    }

    /** Whether [spawn] is under its category cap given [counts], false when its backing mob cannot be resolved */
    fun isUnderCap(spawn: SpawnEntry, counts: Map<SpawnCategory, Int>): Boolean {
        val category = runCatching { spawn.type.category }.getOrNull() ?: return false
        return counts.getOrDefault(category, 0) < caps.getOrDefault(category, defaultCapLimit)
    }
}
