package com.mineinabyss.geary.papermc.features.items.headlamp

import com.mineinabyss.idofront.entities.toPlayer
import com.mineinabyss.idofront.nms.aliases.toNMS
import io.papermc.paper.datacomponent.DataComponentTypes
import net.kyori.adventure.key.Key
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.phys.Vec3
import org.bukkit.Color
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.craftbukkit.CraftWorld
import org.bukkit.entity.ItemDisplay
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.util.Transformation
import org.joml.Math
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.UUID
import net.minecraft.world.entity.Display.ItemDisplay as NMSItemDisplay

class HeadlampCarriers {
    private data class View(val wearer: UUID, val viewer: UUID)

    private class Carrier(val entity: NMSItemDisplay, val slot: Int, val vehicle: Int) {
        val display = entity.bukkitEntity as ItemDisplay
        var age = 0
    }

    private val carriers = mutableMapOf<View, Carrier>()

    fun sync(wearerCodes: Map<Player, Int>, viewers: Collection<Player>) {
        val lamps = wearerCodes.keys.filter { it.gameMode != GameMode.SPECTATOR && !it.isDead }.map { it to it.location }
        val wanted = viewers.flatMap { viewer ->
            val origin = viewer.location
            // The client drops a passenger when it forgets the vehicle, so a lamp only exists while the wearer is tracked
            val views = lamps.asSequence()
                .filter { (_, at) -> at.world == origin.world && at.distanceSquared(origin) <= VIEW_RANGE * VIEW_RANGE }
                .filter { (wearer) -> wearer != viewer && viewer in wearer.trackedBy }
                .sortedBy { (wearer, at) -> at.distance(origin) - if (View(wearer.uniqueId, viewer.uniqueId) in carriers) SWAP_LEAD else 0.0 }
                .take(MAX_LAMPS_PER_VIEWER).map { (wearer) -> View(wearer.uniqueId, viewer.uniqueId) }.toList()
            val taken = views.mapNotNullTo(mutableSetOf()) { carriers[it]?.slot }
            views.map { it to (carriers[it]?.slot ?: (0 until MAX_SLOTS).first { slot -> slot !in taken }.also(taken::add)) }
        }.toMap()

        removeWhere { it !in wanted }
        for ((view, slot) in wanted) {
            val wearer = view.wearer.toPlayer() ?: continue
            val viewer = view.viewer.toPlayer() ?: continue
            val code = wearerCodes.getValue(wearer)
            val carrier = carriers.getOrPut(view) { spawn(wearer, viewer, slot, code) }
            // Only a changed colour marks the data dirty
            carrier.display.glowColorOverride = glowColor(slot, code)
            sendChanges(viewer, carrier)
        }
    }

    fun tick() {
        for ((view, carrier) in carriers) {
            val wearer = view.wearer.toPlayer() ?: continue
            val viewer = view.viewer.toPlayer() ?: continue
            carrier.age++

            aimOf(wearer).takeIf { it != carrier.display.transformation }?.run {
                carrier.display.interpolationDelay = 0
                carrier.display.transformation = this
                sendChanges(viewer, carrier)
            }
            if (carrier.age == LINK_DELAY_TICKS) link(wearer, viewer, carrier)
        }
    }

    /** The viewer's client just re-created the wearer without its passengers */
    fun retrack(wearer: Player, viewer: Player) {
        carriers[View(wearer.uniqueId, viewer.uniqueId)]?.age = 0
    }

    fun untrack(wearer: Player, viewer: Player) = removeWhere { it == View(wearer.uniqueId, viewer.uniqueId) }

    fun release(player: Player) = removeWhere { it.wearer == player.uniqueId || it.viewer == player.uniqueId }

    fun clear() = removeWhere { true }

    private fun removeWhere(predicate: (View) -> Boolean) = carriers.entries.removeIf { (view, carrier) ->
        predicate(view).also { removed ->
            if (!removed) return@also
            val viewer = view.viewer.toPlayer() ?: return@also
            PassengerRelay.of(viewer)?.dismount(carrier.vehicle)
            viewer.send(ClientboundRemoveEntitiesPacket(carrier.entity.id))
        }
    }

    private fun spawn(wearer: Player, viewer: Player, slot: Int, code: Int): Carrier {
        val entity = NMSItemDisplay(EntityTypes.ITEM_DISPLAY, (wearer.world as CraftWorld).handle)
        val carrier = Carrier(entity, slot, wearer.entityId)
        // The default size of 0 turns client frustum culling off, so walls stay lit while the wearer is behind the viewer
        carrier.display.apply {
            setItemStack(ITEM)
            isGlowing = true
            interpolationDuration = INTERPOLATION_TICKS
            transformation = aimOf(wearer)
            glowColorOverride = glowColor(slot, code)
        }

        PassengerRelay.of(viewer)?.mount(wearer.entityId, entity.id)
        val at = wearer.location
        viewer.send(ClientboundAddEntityPacket(entity.id, entity.uuid, at.x, at.y, at.z, 0f, 0f, EntityTypes.ITEM_DISPLAY, 0, Vec3.ZERO, 0.0))
        sendChanges(viewer, carrier)
        return carrier
    }

    private fun sendChanges(viewer: Player, carrier: Carrier) {
        val changes = carrier.entity.entityData.packDirty() ?: return
        viewer.send(ClientboundSetEntityDataPacket(carrier.entity.id, changes))
    }

    private fun link(wearer: Player, viewer: Player, carrier: Carrier) {
        val passengers = PassengerRelay.of(viewer)?.passengers(wearer.entityId) ?: wearer.passengers.map { it.entityId }.toIntArray()
        viewer.send(PassengerRelay.passengersPacket(wearer.entityId, passengers + carrier.entity.id))
    }

    private fun Player.send(packet: Packet<*>) = toNMS().connection.send(packet)

    /** The display rides at the top of the wearer's bounding box, and Minecraft yaw is clockwise */
    private fun aimOf(wearer: Player): Transformation {
        val rotation = Quaternionf().rotationYXZ(Math.toRadians(-wearer.yaw), Math.toRadians(wearer.pitch), 0f)
        val forehead = rotation.transform(Vector3f(0f, LAMP_ABOVE_EYES, LAMP_IN_FRONT_OF_EYES))
        return Transformation(Vector3f(0f, (wearer.eyeHeight - wearer.height).toFloat(), 0f).add(forehead), rotation, Vector3f(1f), Quaternionf())
    }

    private fun glowColor(slot: Int, code: Int) = Color.fromRGB(GLOW_RG or (code * MAX_SLOTS + slot))

    companion object {
        private val ITEM = ItemStack(Material.PAPER).apply { setData(DataComponentTypes.ITEM_MODEL, Key.key("mineinabyss", "headlamp_carrier")) }

        // Must match LAMP_MAX and LAMP_GLOW_RG in lamp_common.glsl
        const val MAX_SLOTS = 8
        private const val GLOW_RG = 0x4D1A00

        // Every lamp a viewer sees costs them about 0.2 ms per frame on a fast GPU, so only the nearest few are sent
        private const val MAX_LAMPS_PER_VIEWER = 3

        // Blocks another wearer has to be nearer before replacing a shown lamp, so two at a similar distance do not flicker
        private const val SWAP_LEAD = 4.0

        private const val LAMP_ABOVE_EYES = 0.2f
        private const val LAMP_IN_FRONT_OF_EYES = 0.3f

        // Past the brightest level's reach of about 26 blocks
        private const val VIEW_RANGE = 48.0

        // Hides the 20 Hz rotation updates at the cost of about 100 ms of lag
        private const val INTERPOLATION_TICKS = 2

        // The client only has the display a tick or so after the spawn packet
        private const val LINK_DELAY_TICKS = 3
    }
}
