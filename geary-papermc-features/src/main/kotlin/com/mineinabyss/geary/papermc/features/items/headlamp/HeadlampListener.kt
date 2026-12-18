package com.mineinabyss.geary.papermc.features.items.headlamp

import io.papermc.paper.event.player.PlayerTrackEntityEvent
import io.papermc.paper.event.player.PlayerUntrackEntityEvent
import org.bukkit.craftbukkit.CraftWorld
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerRespawnEvent
import org.bukkit.event.world.WorldLoadEvent

class HeadlampListener(private val clock: HeadlampClock, private val carriers: HeadlampCarriers) : Listener {
    @EventHandler
    fun PlayerQuitEvent.onQuit() {
        carriers.release(player)
        clock.forget(player)
    }

    @EventHandler
    fun PlayerTrackEntityEvent.onTrack() {
        val wearer = entity as? Player ?: return
        carriers.retrack(wearer, player)
    }

    @EventHandler
    fun PlayerUntrackEntityEvent.onUntrack() {
        val wearer = entity as? Player ?: return
        carriers.untrack(wearer, player)
    }

    @EventHandler
    fun WorldLoadEvent.onWorldLoad() = clock.prepare((world as CraftWorld).handle)

    @EventHandler
    fun PlayerJoinEvent.onJoin() {
        PassengerRelay.install(player)
        clock.forget(player)
    }

    @EventHandler
    fun PlayerRespawnEvent.onRespawn() = clock.forget(player)

    @EventHandler
    fun PlayerChangedWorldEvent.onChangeWorld() {
        clock.forget(player)
        carriers.release(player)
    }
}