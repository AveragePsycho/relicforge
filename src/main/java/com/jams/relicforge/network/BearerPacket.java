package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client: what a relic-bearing mob carries, so watchers draw the faint shimmer that
 * gives it away (in its relics' colours), plus whether it is an elite. An empty list clears it.
 */
public record BearerPacket(int entityId, boolean elite, List<Relic> relics) {

    /** A carried relic's visual identity (as in {@link VfxPacket}). */
    public record Relic(long seed, int rarity, String delivery, List<String> elements) {}

    public static void encode(BearerPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeBoolean(msg.elite);
        buf.writeVarInt(msg.relics.size());
        for (Relic r : msg.relics) {
            buf.writeLong(r.seed);
            buf.writeByte(r.rarity);
            buf.writeUtf(r.delivery, 64);
            buf.writeVarInt(r.elements.size());
            for (String e : r.elements) buf.writeUtf(e, 32);
        }
    }

    public static BearerPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        boolean elite = buf.readBoolean();
        int n = Math.min(4, buf.readVarInt());
        List<Relic> relics = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            long seed = buf.readLong();
            int rarity = buf.readByte();
            String delivery = buf.readUtf(64);
            int k = Math.min(8, buf.readVarInt());
            List<String> elements = new ArrayList<>(k);
            for (int j = 0; j < k; j++) elements.add(buf.readUtf(32));
            relics.add(new Relic(seed, rarity, delivery, elements));
        }
        return new BearerPacket(id, elite, relics);
    }

    public static void handle(BearerPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.vfx.BearerFx.apply(msg));
    }
}
