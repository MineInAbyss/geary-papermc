package com.mineinabyss.geary.papermc.features.items.headlamp

import com.github.shynixn.mccoroutine.bukkit.launch
import com.mineinabyss.dependencies.addCloseable
import com.mineinabyss.dependencies.get
import com.mineinabyss.dependencies.module
import com.mineinabyss.geary.papermc.GearyPaperConfig
import com.mineinabyss.geary.papermc.features.common.inventory.passiveComponents
import com.mineinabyss.idofront.features.listeners
import com.mineinabyss.idofront.features.plugin
import com.mineinabyss.idofront.time.ticks
import io.papermc.paper.event.player.PlayerTrackEntityEvent
import io.papermc.paper.event.player.PlayerUntrackEntityEvent
import kotlinx.coroutines.delay
import net.minecraft.server.MinecraftServer
import org.bukkit.Bukkit
import org.bukkit.craftbukkit.CraftWorld
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerRespawnEvent
import org.bukkit.event.world.WorldLoadEvent

private const val SYNC_TICKS = 5

val HeadlampFeature = module("headlamp") {
    val carriers = HeadlampCarriers()
    val clock = HeadlampClock(MinecraftServer.getServer())
    val maxLevel = get<GearyPaperConfig>().items.headlamp.maxLevel
    if (!clock.available) plugin.logger.warning("Headlamp clock mineinabyss:headlamp is missing, headlamps stay off")

    listeners(HeadlampListener(clock, carriers))
    Bukkit.getOnlinePlayers().forEach(PassengerRelay::install)

    val job = plugin.launch {
        var tick = 0
        while (true) {
            if (tick++ % SYNC_TICKS == 0) {
                val online = Bukkit.getOnlinePlayers()
                val codes = online.mapNotNull { player -> player.headlampLevel?.let { player to minOf(it, maxLevel) - 1 } }.toMap()
                online.forEach { clock.apply(it, codes[it]) }
                carriers.sync(codes, online)
            }
            carriers.tick()
            delay(1.ticks)
        }
    }

    addCloseable {
        job.cancel()
        carriers.clear()
        Bukkit.getOnlinePlayers().forEach(clock::switchOff)
        Bukkit.getOnlinePlayers().forEach(PassengerRelay::uninstall)
    }
}

private val Player.headlampLevel get() = passiveComponents<Headlamp>().maxOfOrNull { it.level }
