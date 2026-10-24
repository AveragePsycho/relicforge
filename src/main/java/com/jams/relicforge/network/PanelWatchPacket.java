package com.jams.relicforge.network;

import com.jams.relicforge.panel.Panels;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client to server (live panels): the panel about {@code subject} is now on screen ({@code open}) or has
 * closed. While it's on screen the server sends it again whenever what it shows changes.
 */
public record PanelWatchPacket(String subject, boolean open) {
    public static void encode(PanelWatchPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.subject, 128);
        buf.writeBoolean(msg.open);
    }

    public static PanelWatchPacket decode(FriendlyByteBuf buf) {
        return new PanelWatchPacket(buf.readUtf(128), buf.readBoolean());
    }

    public static void handle(PanelWatchPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player != null) Panels.watch(player, msg.subject, msg.open);
    }
}
