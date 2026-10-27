package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** The Kit fan picked a sundry (S4 A): use Kit slot {@code index}. */
public record KitUsePacket(int index) {
    public static void encode(KitUsePacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.index);
    }

    public static KitUsePacket decode(FriendlyByteBuf buf) {
        return new KitUsePacket(buf.readByte());
    }

    public static void handle(KitUsePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || player.isSpectator() || !player.isAlive()) return;
        com.jams.relicforge.sundry.Kit.use(player, msg.index);
    }
}
