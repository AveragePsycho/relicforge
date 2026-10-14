package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (Runeworks step 5, rf354): the modules near a player holding an awl, each cycle, for the awl
 * overlay. Each is its keystone, the face it's carved on, its module id, its status key (works.relicforge.status or
 * .problem), items worked in the last minute, and how full of Mana it is (0 to 100).
 */
public record WorksOverlayPacket(List<Entry> entries) {
    public record Entry(long pos, byte face, String kind, String status, int perMinute, int mana) {}

    public static final int MAX = 48;

    public static void encode(WorksOverlayPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entries.size());
        for (Entry e : msg.entries) {
            buf.writeLong(e.pos);
            buf.writeByte(e.face);
            buf.writeUtf(e.kind, 32);
            buf.writeUtf(e.status, 96);
            buf.writeVarInt(e.perMinute);
            buf.writeByte(e.mana);
        }
    }

    public static WorksOverlayPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(MAX, buf.readVarInt());
        List<Entry> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            out.add(new Entry(buf.readLong(), buf.readByte(), buf.readUtf(32), buf.readUtf(96), buf.readVarInt(), buf.readByte()));
        }
        return new WorksOverlayPacket(out);
    }

    public static void handle(WorksOverlayPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.ClientWorksOverlay.show(msg));
    }
}
