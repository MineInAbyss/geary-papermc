package com.mineinabyss.geary.papermc.features.items.headlamp

import com.mineinabyss.idofront.nms.aliases.toNMS
import net.minecraft.core.Holder
import net.minecraft.core.registries.Registries
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.clock.ClockNetworkState
import net.minecraft.world.clock.WorldClock
import org.bukkit.entity.Player
import java.util.UUID

/**
 * Drives the wearer's lamp through the mineinabyss:headlamp clock, whose datapack timeline turns its tick into night vision colour for core/lightmap.fsh.
 * Each preset code owns a timeline region with a fade in, a hold and a fade out, and a running clock plays a fade on the client without further packets.
 * The server copies stay paused at tick 0, so a full clock sync on join, respawn or world change switches the client's lamp off
 */
class HeadlampClock(private val server: MinecraftServer) {
    private val clock: Holder<WorldClock>? = server.registryAccess()
        .lookupOrThrow(Registries.WORLD_CLOCK)
        .get(CLOCK_KEY)
        .orElse(null)

    private class Sent(val code: Int, val on: Boolean, val running: Boolean, val at: Int) {
        val state get() = ClockNetworkState(regionStart(code) + if (!on) FADE_OUT_OFFSET else if (running) 0 else HOLD_OFFSET, 0f, if (running) 1f else 0f)
    }

    private val sent = mutableMapOf<UUID, Sent>()

    val available get() = clock != null

    init {
        server.allLevels.forEach(::prepare)
    }

    /** Paper can give each world its own clock manager, which would otherwise run the clock */
    fun prepare(level: ServerLevel) {
        val clock = clock ?: return
        level.clockManager().setPaused(clock, true)
        level.clockManager().setTotalTicks(clock, 0)
    }

    /** Null once the lamp is off */
    fun apply(player: Player, code: Int?) {
        val clock = clock ?: return
        val (last, now) = sent[player.uniqueId] to server.tickCount
        val next = when {
            code == null -> when {
                last == null -> return
                last.on -> Sent(last.code, on = false, running = true, now)
                now - last.at >= FADE_OUT_TICKS -> null
                else -> return
            }
            last == null || !last.on -> Sent(code, on = true, running = true, now)
            // The running clock has to stop on the hold before it reaches the fade out
            last.code != code || (last.running && now - last.at >= FADE_IN_TICKS) || now - last.at >= RESEND_TICKS -> Sent(code, on = true, running = false, now)
            else -> return
        }
        if (next == null) sent.remove(player.uniqueId) else sent[player.uniqueId] = next
        send(player, clock, next?.state ?: OFF)
    }

    fun switchOff(player: Player) {
        val clock = clock ?: return
        if (sent.remove(player.uniqueId) != null) send(player, clock, OFF)
    }

    private fun send(player: Player, clock: Holder<WorldClock>, state: ClockNetworkState) {
        val handle = player.toNMS()
        handle.connection.send(ClientboundSetTimePacket(handle.level().gameTime, mapOf(clock to state)))
    }

    /** Call after the client was sent the server's clocks */
    fun forget(player: Player) {
        sent.remove(player.uniqueId)
    }

    companion object {
        private val CLOCK_KEY = ResourceKey.create(Registries.WORLD_CLOCK, Identifier.fromNamespaceAndPath("mineinabyss", "headlamp"))

        // Timeline layout of packs_data/headlamp, tick 0 is the night vision default and every code gets REGION_TICKS after it
        private const val REGION_TICKS = 64
        private const val FADE_IN_TICKS = 4
        private const val HOLD_OFFSET = 16
        private const val FADE_OUT_OFFSET = 32
        private const val FADE_OUT_TICKS = 8

        // Covers any full clock sync the events miss
        private const val RESEND_TICKS = 40

        private val OFF = ClockNetworkState(0, 0f, 0f)

        private fun regionStart(code: Int) = 1L + REGION_TICKS * code
    }
}
