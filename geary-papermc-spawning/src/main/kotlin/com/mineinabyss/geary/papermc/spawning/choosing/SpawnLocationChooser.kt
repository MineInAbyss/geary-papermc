package com.mineinabyss.geary.papermc.spawning.choosing

import com.mineinabyss.geary.papermc.spawning.config.SpawnConfig
import com.mineinabyss.idofront.location.up
import com.mineinabyss.idofront.util.randomOrMin
import org.bukkit.Location
import org.bukkit.craftbukkit.CraftWorld
import kotlin.math.abs
import kotlin.random.Random

class SpawnLocationChooser(
    config: SpawnConfig,
) {
    val config = config.range
    private val horizontalRange = this.config.minDistance..this.config.maxDistance
    private val verticalRange = this.config.minDistance..this.config.maxVerticalDistance
    private val minDistanceSq = (this.config.minDistance * this.config.minDistance).toDouble()

    fun chooseSpawnLocationNear(players: PlayerPositions, location: Location): Location? {
        // Pick near current player
        val spawnLocation = location.clone().add(
            randomSign() * horizontalRange.randomOrMin().toDouble(),
            randomSign() * verticalRange.randomOrMin().toDouble(),
            randomSign() * horizontalRange.randomOrMin().toDouble(),
        )

        // Block reads below would otherwise sync-load the chunk.
        // Location.isChunkLoaded looks up the chunk holder, a table nothing else here touches, while this reads the same map as the block reads below
        val level = (spawnLocation.world as CraftWorld).handle
        if (level.getChunkIfLoaded(spawnLocation.blockX shr 4, spawnLocation.blockZ shr 4) == null) return null

        if (Random.nextDouble() < 0.2) {
            spawnLocation.y = tryGetHighestBlockWithinYRange(spawnLocation, config.maxVerticalDistance).y
        }

        // Ensure not near ANY player
        if (players.anyWithin(spawnLocation, minDistanceSq)) return null

        return spawnLocation
    }

    fun tryGetHighestBlockWithinYRange(location: Location, range: Int): Location {
        val newLoc = location.clone()
        val highestY = newLoc.world.getHighestBlockAt(newLoc).y.toDouble() + 1
        if (abs(highestY - newLoc.y) <= range) return newLoc.apply { y = highestY }
        if (!newLoc.block.isPassable) return newLoc

        (newLoc.y.toInt() downTo newLoc.y.toInt() - range).forEach {
            newLoc.y = it.toDouble()
            if (!newLoc.block.isPassable) return newLoc.up(1)
        }
        return location
    }

    private fun randomSign() = if (Random.nextBoolean()) 1 else -1
}
