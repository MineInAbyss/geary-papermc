package com.mineinabyss.geary.papermc.features.items.headlamp

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("geary:headlamp")
class Headlamp(val level: Int = 3) {
    init {
        require(level >= 1) { "Headlamp level must be at least 1" }
    }
}
