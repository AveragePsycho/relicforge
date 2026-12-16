package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (L1, L5): the Bloom's far crowd round one player. {@code cells} are (cellX, cellZ, count) triples,
 * only those changed since the last packet to this player ({@code full}: every cell in range, the rest forgotten);
 * {@code marches} are (id, x, z, count, heading in milliradians) for each group on the march within range, every one
 * each time (a march missing from the list has arrived or stepped out). {@code night}: the crowd is out on the streets.
 */
public record FarCrowdPacket(boolean night, boolean full, int[] cells, int[] marches) {
    public static void encode(FarCrowdPacket p, FriendlyByteBuf buf) {
        buf.writeBoolean(p.night);
        buf.writeBoolean(p.full);
        buf.writeVarIntArray(p.cells);
        buf.writeVarIntArray(p.marches);
    }

    public static FarCrowdPacket decode(FriendlyByteBuf buf) {
        return new FarCrowdPacket(buf.readBoolean(), buf.readBoolean(), buf.readVarIntArray(3 * 1024), buf.readVarIntArray(5 * 256));
    }

    public static void handle(FarCrowdPacket msg, Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.horde.FarCrowd.receive(msg));
    }
}
