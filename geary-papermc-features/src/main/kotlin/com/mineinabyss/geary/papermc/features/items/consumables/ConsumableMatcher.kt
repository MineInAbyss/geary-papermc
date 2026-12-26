package com.mineinabyss.geary.papermc.features.items.consumables

import com.mineinabyss.geary.modules.WorldScoped
import com.mineinabyss.geary.papermc.datastore.decodePrefabs
import com.mineinabyss.geary.papermc.tracking.items.components.SetItem
import com.mineinabyss.geary.prefabs.PrefabKey
import com.mineinabyss.geary.prefabs.entityOfOrNull
import com.mineinabyss.idofront.serialization.SerializableItemStack
import org.bukkit.inventory.ItemStack

/** Same as [SerializableItemStack.matches], but builds the template only for stacks that carry its prefab */
context(world: WorldScoped)
internal fun SerializableItemStack.consumableMatcher(): (ItemStack) -> Boolean {
    val key = prefab?.let(PrefabKey::ofOrNull)
    val hasItem = key != null && world.entityOfOrNull(key)?.has<SetItem>() == true
    // Unset components may remove the prefab data from the template
    if (key == null || !hasItem || unsetComponents.isNotEmpty()) return ::matches
    return { key in it.persistentDataContainer.decodePrefabs() && matches(it) }
}
