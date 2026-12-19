package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (L1, L5): the Bloom's far crowd round one player. {@code cells} are (cellX, cellZ, count, stamp)
 * quads (stamp: the top 16 bits of the body seed its figures are drawn as and step out as, HordeDirector.Host.cellStamp),
 * only those changed since the last packet to this player ({@code full}: every cell in range, the rest forgotten);
 * {@code marches} are (id, x, z, count, heading in milliradians) for each group on the march within range, every one
 * each time (a march missing from the list has arrived or stepped out). {@code night}: the crowd is out on the streets.
 * {@code epoch}: the horde they are from (HordePacket's; another horde's cells are dropped). {@code bandMin, bandMax}:
 * its nav band, so the client puts figures on the same street heights as the server (core.horde.FarFigures.street).
 * A horde that stops sends {@link #stopped}: full, no cells.
 */
public record FarCrowdPacket(int epoch, int bandMin, int bandMax, boolean night, boolean full, int[] cells, int[] marches) {
    public static FarCrowdPacket stopped(int epoch) {
        return new FarCrowdPacket(epoch, 0, 0, false, true, new int[0], new int[0]);
    }

    public static void encode(FarCrowdPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.epoch);
        buf.writeVarInt(p.bandMin);
        buf.writeVarInt(p.bandMax);
        buf.writeBoolean(p.night);
        buf.writeBoolean(p.full);
        buf.writeVarIntArray(p.cells);
        buf.writeVarIntArray(p.marches);
    }

    public static FarCrowdPacket decode(FriendlyByteBuf buf) {
        return new FarCrowdPacket(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readVarIntArray(4 * 1024), buf.readVarIntArray(5 * 256));
    }

    public static void handle(FarCrowdPacket msg, Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.horde.FarCrowd.receive(msg));
    }
}
