package com.jams.relicforge.network;

import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.panel.Panels;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server (rf83): a widget was used on the panel about {@code subject} (checked by Panels). */
public record PanelActionPacket(String subject, String page, String widget, String value) {
    public static void encode(PanelActionPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.subject, 128);
        buf.writeUtf(msg.page, 64);
        buf.writeUtf(msg.widget, 64);
        buf.writeUtf(msg.value, PanelAction.MAX_VALUE);
    }

    public static PanelActionPacket decode(FriendlyByteBuf buf) {
        return new PanelActionPacket(buf.readUtf(128), buf.readUtf(64), buf.readUtf(64), buf.readUtf(PanelAction.MAX_VALUE));
    }

    public static void handle(PanelActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null) return;
        Panels.act(player, msg.subject, new PanelAction(msg.page, msg.widget, msg.value));
    }
}
