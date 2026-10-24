package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client, on joining: where this world's lost words lie in each grand work's writ (rune.WritLeaves#places;
 * never the words themselves), so the Smith's Guide scratches those chambers out.
 */
public record GrandLostPacket(String places) {
    public static void encode(GrandLostPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.places, 4096);
    }

    public static GrandLostPacket decode(FriendlyByteBuf buf) {
        return new GrandLostPacket(buf.readUtf(4096));
    }

    public static void handle(GrandLostPacket msg, Supplier<NetworkEvent.Context> ctx) {
        com.jams.relicforge.core.guide.visual.WritDemo.lostPlaces(msg.places);
    }
}
