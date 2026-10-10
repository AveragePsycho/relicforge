package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (rf219): for one beat from {@code start} (game time), the glyph wall at {@code pos} resolves into
 * {@code text} on its {@code face} (core.blight.works.Echo).
 */
public record BlightWritingPacket(BlockPos pos, Direction face, String text, long start) {
    public static void encode(BlightWritingPacket msg, FriendlyByteBuf buf) {
        buf.writeBlockPos(msg.pos);
        buf.writeEnum(msg.face);
        buf.writeUtf(msg.text, 256);
        buf.writeLong(msg.start);
    }

    public static BlightWritingPacket decode(FriendlyByteBuf buf) {
        return new BlightWritingPacket(buf.readBlockPos(), buf.readEnum(Direction.class), buf.readUtf(256), buf.readLong());
    }

    public static void handle(BlightWritingPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.blight.ClientWriting.show(msg));
    }
}
