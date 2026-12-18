package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (outbreak brief B): one horde snapshot as core.horde.HordeWire bytes, plus the ids that left this
 * player's view since the last one (made elites, folded back, out of range), so the client drops their bodies at once.
 *
 * <p>{@code epoch} names the horde the snapshot is from. A new horde (a city's starting again, the test yard) counts
 * its agents and its ticks from the start, so without it the client took the new horde's agents for the old one's
 * bodies and, their samples looking out of date, left those standing where the old horde ended.
 */
public record HordePacket(int epoch, byte[] snapshot, int[] gone) {
    public static void encode(HordePacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.epoch);
        buf.writeByteArray(p.snapshot);
        buf.writeVarIntArray(p.gone);
    }

    public static HordePacket decode(FriendlyByteBuf buf) {
        return new HordePacket(buf.readVarInt(), buf.readByteArray(1 << 16), buf.readVarIntArray(4096));
    }

    public static void handle(HordePacket msg, Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.horde.HordeClient.receive(msg));
    }
}
