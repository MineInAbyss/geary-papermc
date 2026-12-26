package com.mineinabyss.geary.papermc.spawning.readers

import com.mineinabyss.geary.papermc.spawning.config.SpawnPosition
import net.minecraft.tags.FluidTags
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.block.BlockFace
import org.bukkit.craftbukkit.block.CraftBlock

object SpawnPositionReader {
    fun spawnPositionFor(location: Location): SpawnPosition {
        val block = location.block
        val state = (block as CraftBlock).blockState
        return when {
            state.fluidState.`is`(FluidTags.WATER) -> SpawnPosition.WATER
            state.fluidState.`is`(FluidTags.LAVA) -> SpawnPosition.LAVA
            block.isPassable && block.getRelative(BlockFace.DOWN).let { it.isSolid || it.type == Material.SNOW } -> SpawnPosition.GROUND
            state.isAir -> SpawnPosition.AIR
            else -> SpawnPosition.IN_BLOCK
        }
    }
}
