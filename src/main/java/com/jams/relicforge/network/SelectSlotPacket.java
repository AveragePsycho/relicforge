package com.jams.relicforge.network;

import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client picked a slot in the radial menu. */
public record SelectSlotPacket(int slot) {
    public static void encode(SelectSlotPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.slot);
    }

    public static SelectSlotPacket decode(FriendlyByteBuf buf) {
        return new SelectSlotPacket(buf.readByte());
    }

    public static void handle(SelectSlotPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null) SpatialCore.get(player).ifPresent(core -> core.setSelected(msg.slot));
    }
}
