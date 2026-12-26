package com.mineinabyss.geary.papermc.features.items.consumables

import com.mineinabyss.geary.actions.ActionGroupContext
import com.mineinabyss.geary.actions.Condition
import com.mineinabyss.idofront.serialization.SerializableItemStack
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.bukkit.entity.Player

@Serializable
@SerialName("geary:has_consumable")
class HasConsumableCondition(
    val type: SerializableItemStack,
    val minAmount: Int = 1,
): Condition {
    override fun ActionGroupContext.execute(): Boolean {
        val entity = entity ?: return false
        val inventory = entity.get<Player>()?.inventory ?: return false
        val matches = with(entity.world) { type.consumableMatcher() }
        val matchedItem = inventory.firstOrNull { it != null && matches(it) } ?: return false
        return matchedItem.amount >= minAmount
    }
}
