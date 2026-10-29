package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Server to client (New Leaf, the Margin): the Rubrics and Seals lit now, for what the client decides (sprinting). */
public record MarginKeysPacket(List<String> keys) {
    public static void encode(MarginKeysPacket m, FriendlyByteBuf buf) {
        int n = Math.min(16, m.keys.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) buf.writeUtf(m.keys.get(i), 64);
    }

    public static MarginKeysPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(16, buf.readVarInt());
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < n; i++) keys.add(buf.readUtf(64));
        return new MarginKeysPacket(keys);
    }

    public static void handle(MarginKeysPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.leaf.MarginKeysClient.set(msg.keys()));
    }
}
