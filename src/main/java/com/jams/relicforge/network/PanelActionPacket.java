package com.jams.relicforge.network;

import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.panel.RelicPanels;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Client to server (rf83): a widget was used on the panel of relic {@code seed} (checked by RelicPanels). */
public record PanelActionPacket(long seed, String page, String widget, String value) {
    public static void encode(PanelActionPacket msg, FriendlyByteBuf buf) {
        buf.writeLong(msg.seed);
        buf.writeUtf(msg.page, 64);
        buf.writeUtf(msg.widget, 64);
        buf.writeUtf(msg.value, PanelAction.MAX_VALUE);
    }

    public static PanelActionPacket decode(FriendlyByteBuf buf) {
        return new PanelActionPacket(buf.readLong(), buf.readUtf(64), buf.readUtf(64), buf.readUtf(PanelAction.MAX_VALUE));
    }

    public static void handle(PanelActionPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer player = ctx.get().getSender();
        if (player == null) return;
        RelicPanels.act(player, msg.seed, new PanelAction(msg.page, msg.widget, msg.value));
    }
}
