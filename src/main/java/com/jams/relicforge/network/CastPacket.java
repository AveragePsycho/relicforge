package com.jams.relicforge.network;

import com.jams.relicforge.cast.CastingService;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Cast key pressed or released for a slot. Release only matters for channels. */
public record CastPacket(int slot, boolean pressed) {
    public static void encode(CastPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.slot);
        buf.writeBoolean(msg.pressed);
    }

    public static CastPacket decode(FriendlyByteBuf buf) {
        return new CastPacket(buf.readByte(), buf.readBoolean());
    }

    public static void handle(CastPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || msg.slot < 0 || msg.slot >= SpatialCore.SEATS) return;
        SpatialCore.get(player).ifPresent(core -> {
            if (msg.pressed) CastingService.press(player, core, msg.slot);
            else CastingService.release(player, core, msg.slot);
        });
    }
}
