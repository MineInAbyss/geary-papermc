package com.mineinabyss.geary.spawning

import com.mineinabyss.geary.papermc.spawning.choosing.mobcaps.WorldMobs
import com.mineinabyss.geary.papermc.spawning.components.SpawnCategory
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import net.minecraft.world.phys.AABB
import org.bukkit.entity.LivingEntity
import org.junit.jupiter.api.Test
import java.util.IdentityHashMap
import kotlin.random.Random

class WorldMobsTests {
    private val hostile = SpawnCategory("hostile")
    private val passive = SpawnCategory("passive")
    private val categories = IdentityHashMap<LivingEntity, SpawnCategory>()
    private val mobs = WorldMobs(0) { categories[it] }

    private fun add(box: AABB, category: SpawnCategory?): LivingEntity {
        val entity = mockk<LivingEntity>()
        if (category != null) categories[entity] = category
        mobs.add(entity, box)
        return entity
    }

    private fun mobAt(x: Double, y: Double, z: Double, width: Double = 0.6) =
        AABB(x - width / 2, y, z - width / 2, x + width / 2, y + 1.8, z + width / 2)

    private fun cube(x: Double, y: Double, z: Double, radius: Double) =
        AABB(x - radius, y - radius, z - radius, x + radius, y + radius, z + radius)

    @Test
    fun `mobs added after a count show up in the next one`() {
        add(mobAt(0.0, 64.0, 0.0), hostile)
        mobs.countCategories(cube(0.0, 64.0, 0.0, 220.0)) shouldBe mapOf(hostile to 1)

        add(mobAt(100.0, 64.0, -100.0), hostile)
        add(mobAt(-100.0, 64.0, 100.0), passive)

        mobs.countCategories(cube(0.0, 64.0, 0.0, 220.0)) shouldBe mapOf(hostile to 2, passive to 1)
        mobs.countCategories(cube(32.0, 64.0, 0.0, 220.0)) shouldBe mapOf(hostile to 2, passive to 1)
    }

    @Test
    fun `mobs without a category are left out until they have one`() {
        val mob = add(mobAt(0.0, 64.0, 0.0), category = null)
        mobs.countCategories(cube(0.0, 64.0, 0.0, 220.0)) shouldBe emptyMap()

        categories[mob] = hostile

        mobs.countCategories(cube(0.0, 64.0, 0.0, 220.0)) shouldBe mapOf(hostile to 1)
    }

    @Test
    fun `counts a wide mob whose centre is in a column outside the cube`() {
        add(mobAt(70.0, 64.0, 0.0, width = 20.0), hostile)

        mobs.countCategories(cube(31.0, 64.0, 0.0, 32.0)) shouldBe mapOf(hostile to 1)
        mobs.countCategories(cube(27.0, 64.0, 0.0, 32.0)) shouldBe emptyMap()
    }

    @Test
    fun `matches a brute force count`() {
        val random = Random(7)
        val added = List(1000) {
            val box = mobAt(random.nextDouble(-600.0, 600.0), random.nextDouble(-256.0, 256.0), random.nextDouble(-600.0, 600.0), random.nextDouble(0.3, 12.0))
            box to if (random.nextBoolean()) hostile else passive
        }
        added.forEach { (box, category) -> add(box, category) }

        repeat(500) {
            val search = cube(random.nextDouble(-700.0, 700.0), random.nextDouble(-256.0, 256.0), random.nextDouble(-700.0, 700.0), random.nextDouble(1.0, 220.0))
            val expected = added.filter { (box) -> box.intersects(search) }.groupingBy { it.second }.eachCount()

            mobs.countCategories(search) shouldBe expected
        }
    }
}
