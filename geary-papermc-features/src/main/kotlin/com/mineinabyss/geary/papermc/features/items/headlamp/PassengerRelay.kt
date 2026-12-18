package com.mineinabyss.geary.papermc.features.items.headlamp

import com.mineinabyss.idofront.nms.aliases.toNMS
import io.netty.buffer.Unpooled
import io.netty.channel.ChannelOutboundHandlerAdapter
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelPromise
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.protocol.game.ClientboundBundlePacket
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket
import org.bukkit.entity.Player
import java.util.concurrent.ConcurrentHashMap

/**
 * Plugins like HMCCosmetics mount packet-only entities on players, so the server's passenger list is not what the client has.
 * This tracks what one viewer's client really got and keeps its carriers riding along.
 * It sits after the unbundler and after other plugins' handlers, and runs on the netty thread
 */
class PassengerRelay : ChannelOutboundHandlerAdapter() {
    private val received = ConcurrentHashMap<Int, IntArray>()
    private val carriers = ConcurrentHashMap<Int, Int>()

    fun mount(vehicle: Int, carrier: Int) {
        carriers[vehicle] = carrier
    }

    fun dismount(vehicle: Int) = carriers.remove(vehicle)

    fun passengers(vehicle: Int): IntArray? = received[vehicle]

    override fun write(ctx: ChannelHandlerContext, msg: Any, promise: ChannelPromise) {
        super.write(ctx, if (msg is ClientboundBundlePacket) ClientboundBundlePacket(msg.subPackets().map(::relay)) else relay(msg), promise)
    }

    private fun <T> relay(packet: T): T = when (packet) {
        is ClientboundSetPassengersPacket -> relay(packet) as T
        is ClientboundRemoveEntitiesPacket -> packet.also { it.entityIds.forEach(received::remove) }
        else -> packet
    }

    private fun relay(packet: ClientboundSetPassengersPacket): ClientboundSetPassengersPacket {
        val carrier = carriers[packet.vehicle]
        val passengers = packet.passengers.filter { it != carrier }.distinct().toIntArray()
        received[packet.vehicle] = passengers
        if (carrier == null || carrier in packet.passengers) return packet

        return passengersPacket(packet.vehicle, passengers + carrier)
    }

    companion object {
        private const val NAME = "geary_headlamp_passengers"

        fun install(player: Player) {
            val pipeline = player.channel.pipeline()
            if (pipeline.get(NAME) == null) pipeline.addAfter("encoder", NAME, PassengerRelay())
        }

        fun uninstall(player: Player) {
            val pipeline = player.channel.pipeline()
            if (pipeline.get(NAME) != null) pipeline.remove(NAME)
        }

        fun of(player: Player) = player.channel.pipeline().get(NAME) as? PassengerRelay

        fun passengersPacket(vehicle: Int, passengers: IntArray): ClientboundSetPassengersPacket {
            val buf = FriendlyByteBuf(Unpooled.buffer())
            buf.writeVarInt(vehicle)
            buf.writeVarIntArray(passengers)
            return ClientboundSetPassengersPacket.STREAM_CODEC.decode(buf)
        }

        private val Player.channel get() = toNMS().connection.connection.channel
    }
}
