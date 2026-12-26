package com.mineinabyss.geary.spawning

import com.mineinabyss.geary.papermc.spawning.choosing.PlayerPositions
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.bukkit.Location
import org.bukkit.World
import org.junit.jupiter.api.Test
import kotlin.random.Random

class PlayerPositionsTests {
    private val world = mockk<World>()
    private val otherWorld = mockk<World>()

    @Test
    fun `ignores players in other worlds`() {
        val positions = PlayerPositions(listOf(Location(otherWorld, 0.0, 0.0, 0.0)))

        positions.anyWithin(Location(world, 0.0, 0.0, 0.0), 20.0) shouldBe false
        positions.anyWithin(Location(otherWorld, 0.0, 0.0, 0.0), 20.0) shouldBe true
    }

    @Test
    fun `matches a brute force search`() {
        val random = Random(7)
        fun randomLocation() = Location(world, random.nextDouble(-300.0, 300.0), random.nextDouble(-64.0, 64.0), random.nextDouble(-300.0, 300.0))
        val players = List(200) { randomLocation() }
        val positions = PlayerPositions(players)

        repeat(2000) {
            val location = randomLocation()
            val distance = random.nextDouble(1.0, 60.0)
            positions.anyWithin(location, distance) shouldBe players.any { it.distanceSquared(location) < distance * distance }
        }
    }
}
