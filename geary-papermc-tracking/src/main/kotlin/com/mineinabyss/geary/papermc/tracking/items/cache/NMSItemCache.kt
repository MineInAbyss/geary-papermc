package com.mineinabyss.geary.papermc.tracking.items.cache

import com.mineinabyss.geary.datatypes.GearyEntity
import com.mineinabyss.geary.papermc.tracking.items.GearyItemProvider
import com.mineinabyss.geary.papermc.tracking.items.systems.LoginListener
import com.mineinabyss.idofront.nms.aliases.NMSItemStack
import com.mineinabyss.idofront.nms.aliases.toBukkit
import com.mineinabyss.idofront.nms.nbt.WrappedPDC
import com.mineinabyss.idofront.nms.nbt.fastPDC
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.component.CustomData
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.inventory.ItemStack

class NMSItemCache(
    holder: GearyEntity,
    val itemProvider: GearyItemProvider,
) : PlayerItemCache<NMSItemStack>(holder, 64) {
    override fun readItemInfo(item: NMSItemStack): ItemInfo {
        return LoginListener.readItemInfo(item)
    }

    override fun convertToItemStack(item: NMSItemStack): ItemStack {
        return item.toBukkit()
    }

    override fun deserializeItem(item: NMSItemStack): GearyEntity? {
        // Every copy of the stack shares this tag, so it must not be edited in place
        val live = item.fastPDC?.compoundTag ?: return null
        val pdc = WrappedPDC(live.copy())

        return itemProvider.deserializeItemStackToEntity(pdc).also {
            // Minecraft compares slots to older copies every tick, which is only cheap while they share the same tag
            if (pdc.compoundTag != live) CustomData.update(DataComponents.CUSTOM_DATA, item) {
                it.put(CraftItemStack.PDC_CUSTOM_DATA_KEY, pdc.compoundTag)
            }
        }
    }

    /**
     * The underlying item pointer does not get updated when throwing an item out of inventory,
     * it's just emptied, so we do an extra check to see if an item has been emptied, but isn't empty in the cache
     */
    override fun skipUpdate(slot: Int, newItem: NMSItemStack?): Boolean {
        return (getCachedItem(slot) === newItem) && !(get(slot) != null && newItem?.isEmpty == true)
    }

    override fun skipReserialization(slot: Int, newItem: NMSItemStack?): Boolean {
        // Ensure we don't skip when item is removed, as above
        if (get(slot) != null && newItem?.isEmpty == true) return false

        val cached = getCachedItem(slot)
        if (cached == null || newItem == null) return false
        return NMSItemStack.matches(cached, newItem)
    }
}
