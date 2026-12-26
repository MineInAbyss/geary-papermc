package com.mineinabyss.geary.papermc.tracking.items.passive

import com.mineinabyss.idofront.textcomponents.miniMsg
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.inventory.InventoryType
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import java.util.UUID

/**
 * Lives on the player while they are online, or detached through [PassiveSlots.inventoryFor] while others view them offline
 */
class PassiveInventory(
    val playerId: UUID,
    items: PassiveItems,
) : InventoryHolder {
    var unlockedSlots: Int = items.unlockedSlots

    private val backing: Inventory = Bukkit.createInventory(this, InventoryType.DISPENSER, PassiveSlots.config.menuTitle.miniMsg())
        .apply { items.items.forEachIndexed { slot, item -> setItem(slot, item) } }

    val player: Player? get() = Bukkit.getPlayer(playerId)

    override fun getInventory(): Inventory = backing

    fun isUnlocked(slot: Int) = slot in 0 until unlockedSlots

    companion object {
        fun create(player: Player, items: PassiveItems) = PassiveInventory(player.uniqueId, items)
    }
}

// Without false, reading the holder of a block's inventory copies its whole block state
val Inventory.passiveHolder: PassiveInventory? get() = getHolder(false) as? PassiveInventory
