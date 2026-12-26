package com.mineinabyss.geary.papermc.spawning.spawn_types

import com.mineinabyss.geary.papermc.spawning.components.SpawnCategory
import com.mineinabyss.geary.serialization.serializers.InnerSerializer
import com.mineinabyss.idofront.events.call
import com.mineinabyss.idofront.typealiases.BukkitEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import org.bukkit.Location
import org.bukkit.util.BoundingBox

@Serializable(with = SpawnType.Serializer::class)
interface SpawnType {
    val key: String
    val category: SpawnCategory

    /** Null when the spawn was refused, e.g. by a cancelled spawn event */
    fun spawnAt(location: Location): BukkitEntity?

    /** The box the entity would occupy if spawned at [location], or null when unknown before spawning. */
    fun boundingBoxAt(location: Location): BoundingBox? = null

    object Serializer : InnerSerializer<String, SpawnType>(
        serialName = "SpawnType",
        inner = String.serializer(),
        transform = { getType(it) ?: error("Unknown spawn type $it") },
        inverseTransform = { it.key }
    )

    companion object {
        fun getType(type: String): SpawnType? {
            val event = GearyReadTypeEvent(type)
            event.call()
            return event.spawnType
        }
    }

    object None : SpawnType {
        override val key = "none"
        override val category = SpawnCategory("none")

        override fun spawnAt(location: Location): BukkitEntity = error("Cannot spawn a 'none' entity")
    }
}
