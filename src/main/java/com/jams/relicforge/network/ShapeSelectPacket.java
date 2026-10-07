package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server (rf120): picked a shape (or the full body, "apex") on a metamorph relic's wheel, for core slot {@code slot}. */
public record ShapeSelectPacket(int slot, String shape) {
    public static void encode(ShapeSelectPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.slot);
        buf.writeUtf(msg.shape, 64);
    }

    public static ShapeSelectPacket decode(FriendlyByteBuf buf) {
        return new ShapeSelectPacket(buf.readByte(), buf.readUtf(64));
    }

    public static void handle(ShapeSelectPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null) com.jams.relicforge.shape.ShapeService.select(player, msg.slot, msg.shape);
    }
}
