package com.jams.relicforge.network;

import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.StatService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server: spend points on an attribute (the character sheet's + button; shift spends five). */
public record SpendPointPacket(int attribute, int count) {
    public static void encode(SpendPointPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.attribute);
        buf.writeByte(msg.count);
    }

    public static SpendPointPacket decode(FriendlyByteBuf buf) {
        return new SpendPointPacket(buf.readByte(), buf.readByte());
    }

    public static void handle(SpendPointPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null || msg.attribute < 0 || msg.attribute >= Attribute.values().length) return;
        SpatialCore.get(player).ifPresent(core -> {
            if (core.stats().spend(Attribute.values()[msg.attribute], Math.max(1, Math.min(10, msg.count))) > 0) {
                StatService.sync(player, core);
            }
        });
    }
}
