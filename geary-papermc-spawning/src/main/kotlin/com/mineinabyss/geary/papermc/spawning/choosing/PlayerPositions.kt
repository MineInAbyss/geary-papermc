package com.mineinabyss.geary.papermc.spawning.choosing

import org.bukkit.Location
import org.bukkit.World
import kotlin.math.floor

/** Player [locations] bucketed into cells, so a search only measures the distance to those around it */
class PlayerPositions(locations: List<Location>) {
    private data class Cell(val world: World, val x: Int, val z: Int)

    private val cells = locations.groupBy { Cell(it.world, cellOf(it.x), cellOf(it.z)) }

    fun anyWithin(location: Location, distance: Double): Boolean =
        (cellOf(location.x - distance)..cellOf(location.x + distance)).any { x ->
            (cellOf(location.z - distance)..cellOf(location.z + distance)).any { z ->
                cells[Cell(location.world, x, z)].orEmpty().any { it.distanceSquared(location) < distance * distance }
            }
        }

    private fun cellOf(coord: Double) = floor(coord / CELL_SIZE).toInt()

    private companion object {
        const val CELL_SIZE = 32
    }
}
