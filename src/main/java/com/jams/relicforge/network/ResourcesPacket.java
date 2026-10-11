package com.jams.relicforge.network;

import com.jams.relicforge.client.ClientCoreState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (rf238): what the player holds of each data resource an equipped relic uses (core.resource), and
 * how long each overheated one stays locked. Sent whole whenever any of them moves.
 */
public record ResourcesPacket(List<Entry> entries) {
    public record Entry(String key, float value, int locked) {}

    public static void encode(ResourcesPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entries.size());
        for (Entry e : msg.entries) {
            buf.writeUtf(e.key, 256);
            buf.writeFloat(e.value);
            buf.writeVarInt(e.locked);
        }
    }

    public static ResourcesPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(64, buf.readVarInt());
        List<Entry> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(new Entry(buf.readUtf(256), buf.readFloat(), buf.readVarInt()));
        return new ResourcesPacket(out);
    }

    public static void handle(ResourcesPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ClientCoreState.applyResources(msg.entries);
    }
}
