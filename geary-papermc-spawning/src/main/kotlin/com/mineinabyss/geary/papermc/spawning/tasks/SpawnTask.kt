package com.mineinabyss.geary.papermc.spawning.tasks

import com.mineinabyss.geary.papermc.spawning.MobSpawner
import com.mineinabyss.geary.papermc.spawning.choosing.PlayerPositions
import com.mineinabyss.geary.papermc.spawning.choosing.SpawnChooser
import com.mineinabyss.geary.papermc.spawning.choosing.SpawnLocationChooser
import com.mineinabyss.geary.papermc.spawning.choosing.mobcaps.MobCaps
import com.mineinabyss.geary.papermc.spawning.config.SpawnConfig
import com.mineinabyss.geary.papermc.spawning.config.SpawnPosition
import com.mineinabyss.geary.papermc.spawning.readers.SpawnPositionReader
import com.mineinabyss.idofront.messaging.ComponentLogger
import com.mineinabyss.idofront.time.inWholeTicks
import kotlinx.coroutines.Job
import org.bukkit.Bukkit
import org.bukkit.GameMode.SPECTATOR
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin

class SpawnTask(
    config: SpawnConfig,
    plugin: Plugin,
    private val logger: ComponentLogger,
    private val locationChooser: SpawnLocationChooser,
    spawnChooser: SpawnChooser,
    private val mobSpawner: MobSpawner,
    private val mobCaps: MobCaps,
) {
    private val runTimeTicks: Map<SpawnPosition, Long> = spawnChooser.positionsWithSpawns
        .associateWith { config.runTimes[it]?.inWholeTicks?.coerceAtLeast(1) ?: 1 }
    private val spawnAttempts: Int = config.maxSpawnAttemptsPerPlayer
    private val spawnDelayTicks = config.spawnDelay.inWholeTicks.coerceAtLeast(1)

    val job: Job = Job().also { job ->
        val task = Bukkit.getScheduler().runTaskTimer(plugin, Runnable { run() }, 20, spawnDelayTicks)
        job.invokeOnCompletion { task.cancel() }
    }

    fun run() {
        val onlinePlayers = Bukkit.getOnlinePlayers().filter { !it.isDead && it.gameMode != SPECTATOR }
        val positions = PlayerPositions(onlinePlayers.map { it.location })

        onlinePlayers.forEach { player ->
            runCatching { spawnAround(player, positions) }.onFailure {
                logger.e { "Spawning around ${player.name} failed: ${it.stackTraceToString()}" }
            }
        }
    }

    private fun spawnAround(player: Player, positions: PlayerPositions) {
        val attemptedPositions = runTimeTicks.keys.filterTo(mutableSetOf()) { isDue(player, it) }
        // Candidates are within maxDistance of the player, assumed inside playerCapRadius, so they share one count
        val playerLoc = player.location
        val categoryCounts = lazy { mobCaps.countsNear(playerLoc) }
        repeat(spawnAttempts) {
            if (attemptedPositions.isEmpty()) return
            val spawnLoc = locationChooser.chooseSpawnLocationNear(positions, playerLoc) ?: return@repeat
            val type = SpawnPositionReader.spawnPositionFor(spawnLoc)

            if (attemptedPositions.remove(type)) {
                mobSpawner.attemptSpawnAt(spawnLoc, type, categoryCounts)
            }
        }
    }

    // The hash offsets each player and position, so they are not all due on the same tick
    private fun isDue(player: Player, position: SpawnPosition): Boolean {
        val offset = (player.uniqueId to position).hashCode()
        return (Bukkit.getCurrentTick() + offset).mod(runTimeTicks.getValue(position)) < spawnDelayTicks
    }
}
