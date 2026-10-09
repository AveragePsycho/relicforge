package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Server to client: the bodies a blighted creature wears (entity type ids; {@code grown} how many it started with, so each keeps its place) and whether it is a Hive Lord or a Hold's Warden. */
public record BlightFormPacket(int entityId, List<String> worn, int grown, boolean lord, boolean warden) {
    public static void encode(BlightFormPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeBoolean(msg.lord);
        buf.writeBoolean(msg.warden);
        buf.writeVarInt(msg.grown);
        buf.writeVarInt(msg.worn.size());
        for (String w : msg.worn) buf.writeUtf(w, 256);
    }

    public static BlightFormPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        boolean lord = buf.readBoolean();
        boolean warden = buf.readBoolean();
        int grown = Math.min(buf.readVarInt(), 8);
        int n = Math.min(buf.readVarInt(), 8);
        List<String> worn = new ArrayList<>();
        for (int i = 0; i < n; i++) worn.add(buf.readUtf(256));
        return new BlightFormPacket(id, worn, grown, lord, warden);
    }

    public static void handle(BlightFormPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.blight.ClientBlight.form(msg));
    }
}
