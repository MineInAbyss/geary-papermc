package com.mineinabyss.geary.papermc.spawning.choosing.mobcaps

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent
import com.google.common.cache.CacheBuilder
import com.mineinabyss.geary.papermc.spawning.components.SpawnCategory
import com.mineinabyss.geary.papermc.spawning.config.SpawnConfig
import com.mineinabyss.geary.papermc.spawning.config.SpawnEntry
import com.mineinabyss.geary.papermc.tracking.entities.toGearyOrNull
import io.lumine.mythic.bukkit.MythicBukkit
import net.minecraft.world.phys.AABB
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.craftbukkit.CraftWorld
import org.bukkit.craftbukkit.entity.CraftEntity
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

    private val mythicLoaded: Boolean by lazy {
        Bukkit.getPluginManager().getPlugin("MythicMobs")?.isEnabled == true
    }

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
    private val worldMobs = HashMap<UUID, WorldMobs>()

    fun getCategory(entity: Entity): SpawnCategory =
        entityCategoryCache.get(entity.uniqueId) { computeCategory(entity) }

    private fun computeCategory(entity: Entity): SpawnCategory {
        val cat = entity.toGearyOrNull()?.get<SpawnCategory>() ?: run mmCat@{
            if (!mythicLoaded) return@mmCat null
            val registry = MythicBukkit.inst().mobManager.mobRegistry
            val mob = registry.getActiveMob(entity.uniqueId).getOrNull() ?: return@mmCat null
            val category = mobSpawnCategoryCache.get(mob.mobType) {
                mob.type.config.getString("SpawnCategory") ?: "default"
            }
            return@mmCat SpawnCategory(category)
        }
        return cat ?: SpawnCategory.of(entity)
    }

    private fun scanWorld(world: World, tick: Int): WorldMobs {
        val mobs = WorldMobs(tick, ::categoryUnlessRemoved)
        for (entity in (world as CraftWorld).handle.entities.all) {
            val bukkit = entity.bukkitEntity
            if (bukkit !is LivingEntity || bukkit is Player) continue
            mobs.add(bukkit, entity.boundingBox)
        }
        return mobs
    }

    private fun categoryUnlessRemoved(mob: LivingEntity): SpawnCategory? =
        if ((mob as CraftEntity).handle.isRemoved) null else getCategory(mob)

    private fun freshMobs(world: World, tick: Int): WorldMobs? =
        worldMobs[world.uid]?.takeIf { tick - it.tick < SNAPSHOT_REFRESH_TICKS }

    // Covers spawns as well as mobs loading in with their chunk
    @EventHandler
    fun EntityAddToWorldEvent.onAddToWorld() {
        val mob = entity as? LivingEntity ?: return
        if (mob is Player) return
        val mobs = freshMobs(world, Bukkit.getCurrentTick())
        // Without a count to trigger the next scan, an outdated list would keep growing
        if (mobs == null) worldMobs.remove(world.uid)
        else mobs.add(mob, (mob as CraftEntity).handle.boundingBox)
    }

    @EventHandler
    fun WorldUnloadEvent.onUnload() {
        worldMobs.remove(world.uid)
    }

    // Counts the mobs World.getNearbyLivingEntities would return at the time of the last scan, plus those added to the world since
    fun calculateCategoriesNear(location: Location): MutableMap<SpawnCategory, Int> {
        val world = location.world
        val tick = Bukkit.getCurrentTick()
        val mobs = freshMobs(world, tick) ?: scanWorld(world, tick).also { worldMobs[world.uid] = it }

        val radius = searchRadius.toDouble()
        val x = location.x
        val y = location.y
        val z = location.z
        return mobs.countCategories(AABB(x - radius, y - radius, z - radius, x + radius, y + radius, z + radius))
    }

    fun countsNear(location: Location): MutableMap<SpawnCategory, Int> {
        val key = SectionKey(location.world.uid, location.blockX shr 4, location.blockY shr 4, location.blockZ shr 4)
        return sectionCountsCache.get(key) { calculateCategoriesNear(location) }
    }

    /** Filters [spawns] to those under their category cap given [counts], skipping entries whose backing mob cannot be resolved. */
    fun filterAllowed(spawns: List<SpawnEntry>, counts: Map<SpawnCategory, Int>): List<SpawnEntry> {
        return spawns.filter { spawn ->
            val category = runCatching { spawn.type.category }.getOrNull() ?: return@filter false
            val currentCount = counts.getOrDefault(category, 0)
            val limit = caps.getOrDefault(category, defaultCapLimit)
            currentCount < limit
        }
    }

    private companion object {
        // 1 s at 20 TPS
        const val SNAPSHOT_REFRESH_TICKS = 20
    }
}
