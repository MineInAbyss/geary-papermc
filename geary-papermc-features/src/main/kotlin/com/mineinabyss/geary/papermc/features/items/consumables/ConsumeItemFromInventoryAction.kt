package com.mineinabyss.geary.papermc.features.items.consumables

import com.mineinabyss.geary.actions.Action
import com.mineinabyss.geary.actions.ActionGroupContext
import com.mineinabyss.geary.papermc.item
import com.mineinabyss.idofront.serialization.SerializableItemStack
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack

/**
 * Consumes from the item stack the action group started on when it matches [type], even after `become`.
 * Otherwise consumes from the first matching stack in the player's inventory, checking the hands first
 */
@Serializable
@SerialName("geary:consume_item")
class ConsumeItemFromInventoryAction(
    val type: SerializableItemStack,
    val amount: Int = 1,
) : Action {
    override fun ActionGroupContext.execute() {
        val matchedItem = usedItem()?.takeIf { !it.isEmpty && type.matches(it) } ?: findInInventory() ?: return
        matchedItem.amount -= amount
    }

    private fun ActionGroupContext.usedItem(): ItemStack? = origin?.get<ItemStack>() ?: item

    private fun ActionGroupContext.findInInventory(): ItemStack? {
        val entity = entity ?: return null
        val inventory = entity.get<Player>()?.inventory ?: return null
        val matches = with(entity.world) { type.consumableMatcher() }

        return sequenceOf(inventory.itemInMainHand, inventory.itemInOffHand)
            .plus(inventory.filterNotNull())
            .firstOrNull { !it.isEmpty && matches(it) }
    }
}
