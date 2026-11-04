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
    public record Entry(long pos, byte face, String kind, String status, int perMinute, int mana, List<long[]> gaps) {
        public Entry(long pos, byte face, String kind, String status, int perMinute, int mana) {
            this(pos, face, kind, status, perMinute, mana, List.of());
        }
    }

    /** A grand work's missing organ ({@link Entry#gaps}: pos, kind): a Kiln beside its foot, a pylon out in its Halo. */
    public static final int GAP_KILN = 0, GAP_PYLON = 1;
    public static final int MAX_GAPS = 16;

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
            int g = Math.min(MAX_GAPS, e.gaps.size());
            buf.writeByte(g);
            for (int i = 0; i < g; i++) {
                buf.writeLong(e.gaps.get(i)[0]);
                buf.writeByte((int) e.gaps.get(i)[1]);
            }
        }
    }

    public static WorksOverlayPacket decode(FriendlyByteBuf buf) {
        int n = Math.min(MAX, buf.readVarInt());
        List<Entry> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            long pos = buf.readLong();
            byte face = buf.readByte();
            String kind = buf.readUtf(32), status = buf.readUtf(96);
            int perMinute = buf.readVarInt(), mana = buf.readByte();
            int g = Math.min(MAX_GAPS, buf.readByte());
            List<long[]> gaps = new ArrayList<>(g);
            for (int k = 0; k < g; k++) gaps.add(new long[] {buf.readLong(), buf.readByte()});
            out.add(new Entry(pos, face, kind, status, perMinute, mana, gaps));
        }
        return new WorksOverlayPacket(out);
    }

    public static void handle(WorksOverlayPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.ClientWorksOverlay.show(msg));
    }
}
