package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (rf217): a Hive has noticed someone. Everything of it within {@code radius} of its Heart stops at
 * {@code start} (game time) for the hush, then runs faster for a while (core.blight.works.Notice).
 */
public record BlightHushPacket(long hive, BlockPos heart, int radius, long start) {
    public static void encode(BlightHushPacket msg, FriendlyByteBuf buf) {
        buf.writeLong(msg.hive);
        buf.writeBlockPos(msg.heart);
        buf.writeVarInt(msg.radius);
        buf.writeLong(msg.start);
    }

    public static BlightHushPacket decode(FriendlyByteBuf buf) {
        return new BlightHushPacket(buf.readLong(), buf.readBlockPos(), buf.readVarInt(), buf.readLong());
    }

    public static void handle(BlightHushPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.blight.ClientHush.hush(msg));
    }
}
