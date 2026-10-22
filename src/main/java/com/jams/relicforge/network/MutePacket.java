package com.jams.relicforge.network;

import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server: step a reactive or passive relic (by seat) on, silent, off (right-click in the radial menu). */
public record MutePacket(int slot) {
    public static void encode(MutePacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.slot);
    }

    public static MutePacket decode(FriendlyByteBuf buf) {
        return new MutePacket(buf.readByte());
    }

    public static void handle(MutePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || msg.slot < 0 || msg.slot >= SpatialCore.SEATS) return;
        SpatialCore.get(player).ifPresent(core -> core.cycleQuiet(msg.slot)); // rf494: on, silent, off
    }
}
