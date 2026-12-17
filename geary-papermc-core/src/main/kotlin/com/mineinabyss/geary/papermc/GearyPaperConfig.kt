package com.mineinabyss.geary.papermc

import ca.spottedleaf.moonrise.common.util.TickThread
import co.touchlab.kermit.Severity
import com.charleskorn.kaml.YamlComment
import com.mineinabyss.geary.modules.Geary
import com.mineinabyss.geary.papermc.regions.RegionProviderType
import com.mineinabyss.idofront.serialization.SerializableDataTypes
import com.mineinabyss.idofront.serialization.SerializableItemStack
import kotlinx.serialization.Serializable
import org.bukkit.Material
import org.bukkit.entity.EntityType
import org.spigotmc.AsyncCatcher

@Serializable
class GearyPaperConfig(
    val entities: EntityTrackingConfig = EntityTrackingConfig(),
    val items: ItemTrackingConfig = ItemTrackingConfig(),
    val loading: Loading = Loading(),
    @YamlComment("Whether to enable Minecraft-specific features for Geary like event bridging. Requires item and entity tracking to be enabled.")
    val minecraftFeatures: Boolean = true,
    @YamlComment("Whether to enable Geary actions (ex. used for item configs.)")
    val actions: Boolean = true,
    val catch: Catching = Catching(),
    val mobTypeConversion: MobTypeConversion = MobTypeConversion.IGNORE,
    @YamlComment("List of mob types to remove if they are not entities with Geary prefabs (i.e. vanilla entities)")
    val removeVanillaMobTypes: Set<EntityType> = emptySet(),
    val logLevel: Severity = Severity.Info,
    val resourcePack: ResourcePack = ResourcePack(),
    @YamlComment("Whether to enable Geary's spawning system")
    val spawning: Boolean = true,
    @YamlComment("Region plugin for spawn regions, spread spawn sections and build checks: AUTO, CARTRIDGE or WORLDGUARD. AUTO uses Cartridge when it has regions and WorldGuard is not installed, otherwise WorldGuard if installed")
    val regionProvider: RegionProviderType = RegionProviderType.AUTO,
    val menus: MenusConfig = MenusConfig(),
) {
    @Serializable
    data class Loading(
        @YamlComment("Whether to load prefab files located in the Geary plugin folder.")
        val prefabs: Boolean = true,
        @YamlComment("Whether to register recipes defined in Geary prefabs")
        val recipes: Boolean = true,
    )
}

@Serializable
class PassiveSlotsConfig(
    @YamlComment("How many of the 9 passive slots new players start with unlocked")
    val defaultUnlockedSlots: Int = 2,
    @YamlComment("Title of the passive slots menu opened from the recipe book button")
    val menuTitle: String = "Passive slots",
    @YamlComment("Item shown in locked slots, remove to leave them empty, they reject items either way")
    val lockedSlotItem: SerializableItemStack? = SerializableItemStack(
        type = Material.BARRIER,
        tooltipDisplay = SerializableDataTypes.TooltipDisplay(hideTooltip = true),
    ),
)

@Serializable
class Catching(
    //TODO reimplement other catchers
//    @YamlComment("Whether to throw an error when an entity read operation occurs outside of the server thread.")
//    val asyncRead: CatchType = CatchType.IGNORE,
    @YamlComment("Whether to throw an error when an entity write operation occurs outside of the server thread.")
    val asyncWrite: CatchType = CatchType.ERROR,
    @YamlComment("Whether to throw an error when converting bukkit concepts to geary entities outside of the server thread.")
    val asyncEntityConversion: CatchType = CatchType.IGNORE,
//    val asyncRecordsAccess: CatchType = CatchType.IGNORE,
//    val asyncArchetypeProviderAccess: CatchType = CatchType.IGNORE,
) {
    companion object {
        fun asyncCheck(type: CatchType, message: String) {
            when (type) {
                CatchType.ERROR -> AsyncCatcher.catchOp(message)
                CatchType.WARN -> if (!TickThread.isTickThread()) {
                    Geary.w(message)
                    IllegalStateException("(Ignoring) $message").printStackTrace()
                }

                CatchType.IGNORE -> Unit
            }
        }
    }
}

enum class CatchType {
    ERROR, IGNORE, WARN
}


enum class MobTypeConversion {
    MIGRATE, REMOVE, IGNORE
}

@Serializable
data class ItemTrackingConfig(
    val enabled: Boolean = true,
    @YamlComment("If an item has no prefabs encoded, try to find its prefab by matching custom model data.")
    val migrateByCustomModelData: Boolean = false,
    val autoDiscoverVanillaRecipes: Boolean = false,
    val passiveSlots: PassiveSlotsConfig = PassiveSlotsConfig(),
    val headlamp: HeadlampConfig = HeadlampConfig(),
)

@Serializable
class HeadlampConfig(
    @YamlComment("Highest geary:headlamp level, brighter items are capped to it. At most 32, the pack decodes levels from 5 bits")
    val maxLevel: Int = 5,
) {
    init {
        require(maxLevel in 1..32) { "Headlamp maxLevel must be between 1 and 32" }
    }
}

@Serializable
data class EntityTrackingConfig(
    @YamlComment("Whether players should be tracked as entities in Geary")
    val trackPlayers: Boolean = true,
    @YamlComment("Whether all other Minecraft entities should be tracked as entities in Geary")
    val trackOtherEntities: Boolean = true,
    @YamlComment("Remove mobs whose saved prefabs no longer exist instead of leaving them as their vanilla base type",)
    val removeMobsWithMissingPrefabs: Boolean = false,
)

@Serializable
data class ResourcePack(
    val generate: Boolean = true,
    @YamlComment("The path to generate the pack to from `plugins/Geary`", "Adding .zip to path will export as a zip instead of directory")
    val outputPath: String = "resourcepack.zip",
    @YamlComment("Points to a resourcepack in zip or directory format to merge into Geary's pack")
    val includedPackPath: String = "",
)

@Serializable
data class MenusConfig(
    @YamlComment("Emojy title of the main menu, the sections open below it")
    val mainTitle: String = ":space_-8::geary_menu:",
    @YamlComment("Emojy title of a section grid, 8 columns wide with the buttons in the right column")
    val gridTitle: String = ":space_-8::geary_grid_menu:",
    @YamlComment("Emojy title of the search dialog")
    val searchTitle: String = ":space_-24::geary_search_menu:",
    @YamlComment("SCROLLING moves one row at a time, PAGINATED swaps the whole grid")
    val scrollMode: ScrollMode = ScrollMode.SCROLLING,
    @YamlComment("Item model the generated resourcepack builds the scrollbar under, see guiy's ScrollbarTrack.kt for the custom model data it reads", "Its textures are read from <model>/<vertical|horizontal>/<start|middle|end|single|thumb>")
    val scrollbarModel: String = "mineinabyss:ui/scrollbar",
    @YamlComment("Textures the generated resourcepack puts on the grid buttons")
    val textures: MenuTextures = MenuTextures(),
)

@Serializable
data class MenuTextures(
    val groupByFoldersOn: String = "mineinabyss:ui/geary/geary_folders_on",
    val groupByFoldersOff: String = "mineinabyss:ui/geary/geary_folders_off",
)

enum class ScrollMode { SCROLLING, PAGINATED }
