package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (rf96): a player took off on True Flight ({@code style} is its index in
 * {@link com.jams.relicforge.core.flight.FlightStyle#ALL}, with the relic's identity so watchers draw its
 * wings in its colours), beat their wings, or landed.
 */
public record FlightPacket(int entityId, int kind, int style, long seed, int rarity, List<String> elements) {
    public static final int START = 0, BEAT = 1, STOP = 2;

    public static FlightPacket beat(int entityId) {
        return new FlightPacket(entityId, BEAT, 0, 0, 0, List.of());
    }

    public static FlightPacket stop(int entityId) {
        return new FlightPacket(entityId, STOP, 0, 0, 0, List.of());
    }

    public static void encode(FlightPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeByte(msg.kind);
        if (msg.kind != START) return;
        buf.writeByte(msg.style);
        buf.writeLong(msg.seed);
        buf.writeByte(msg.rarity);
        buf.writeVarInt(msg.elements.size());
        for (String e : msg.elements) buf.writeUtf(e, 32);
    }

    public static FlightPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        int kind = buf.readByte();
        if (kind != START) return new FlightPacket(id, kind, 0, 0, 0, List.of());
        int style = buf.readByte();
        long seed = buf.readLong();
        int rarity = buf.readByte();
        int n = buf.readVarInt();
        List<String> elements = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String e = buf.readUtf(32);
            if (i < 8) elements.add(e);
        }
        return new FlightPacket(id, kind, style, seed, rarity, elements);
    }

    public static void handle(FlightPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.form.ClientFlight.apply(msg));
    }
}
