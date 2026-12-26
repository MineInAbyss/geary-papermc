package com.mineinabyss.geary.papermc.spawning.helpers

import kotlin.random.Random

/** Picks an element with probability proportional to its [weight], or null when no element has a positive weight */
inline fun <T> List<T>.weightedRandomOrNull(weight: (T) -> Double): T? {
    val candidates = filter { weight(it) > 0.0 }
    var roll = Random.nextDouble() * candidates.sumOf(weight)
    return candidates.firstOrNull {
        roll -= weight(it)
        roll < 0.0
    } ?: candidates.lastOrNull()
}
