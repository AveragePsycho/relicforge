package com.jams.relicforge.network;

import com.jams.relicforge.panel.RelicPanels;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server (rf83): open a relic's panel, the selected core slot's or the relic with {@code seed}'s. */
public record OpenPanelPacket(boolean selected, long seed) {
    public static void encode(OpenPanelPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.selected);
        buf.writeLong(msg.seed);
    }

    public static OpenPanelPacket decode(FriendlyByteBuf buf) {
        return new OpenPanelPacket(buf.readBoolean(), buf.readLong());
    }

    public static void handle(OpenPanelPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null) return;
        if (msg.selected) RelicPanels.openSelected(player);
        else RelicPanels.open(player, msg.seed);
    }
}
