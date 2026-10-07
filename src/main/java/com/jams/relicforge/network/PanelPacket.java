package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (rf83): a relic's panel as it stands (core.ui.panel.Panel as JSON). {@code open}
 * opens it; otherwise it only refreshes the panel already open on that relic.
 */
public record PanelPacket(String json, boolean open) {
    private static final int MAX = 1 << 18;

    public static void encode(PanelPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.json, MAX);
        buf.writeBoolean(msg.open);
    }

    public static PanelPacket decode(FriendlyByteBuf buf) {
        return new PanelPacket(buf.readUtf(MAX), buf.readBoolean());
    }

    public static void handle(PanelPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.panel.PanelScreen.receive(msg.json, msg.open));
    }
}
