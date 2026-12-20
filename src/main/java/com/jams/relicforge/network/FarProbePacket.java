package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (R7): {@code /relicforge horde probe} found far figure {@code figure} of cell {@code cell}; the client
 * prints the light it last drew that figure with next to what its own level says there now (the server's reading is
 * in the probe's own lines). Op debugging only.
 */
public record FarProbePacket(long cell, int figure) {
    public static void encode(FarProbePacket p, FriendlyByteBuf buf) {
        buf.writeLong(p.cell);
        buf.writeVarInt(p.figure);
    }

    public static FarProbePacket decode(FriendlyByteBuf buf) {
        return new FarProbePacket(buf.readLong(), buf.readVarInt());
    }

    public static void handle(FarProbePacket msg, Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.horde.FarCrowd.probe(msg.cell(), msg.figure()));
    }
}
