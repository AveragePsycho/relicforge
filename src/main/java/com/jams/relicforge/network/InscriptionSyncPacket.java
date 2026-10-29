package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (rf90): carved faces in one chunk, so the client can cut their grooves. {@code full}:
 * every face of the chunk (it just came into view); otherwise only these faces changed, and one with no
 * strokes is gone.
 */
public record InscriptionSyncPacket(long chunk, boolean full, List<Entry> entries) {
    private static final int MAX_STROKES = 1 << 14, MAX_WRIT = 1 << 17, MAX_ENTRIES = 4096;

    /**
     * One face: its block, which face, its strokes (encoded, "|" between), how full it is, its focus's colour,
     * whether its carver hid it (rf92: then only the carver, {@code owner} being their UUID's hash, sees it), and
     * whether it's a turret (rf94: its head rises from the top of a pillar), and for a works face (Runeworks) its role
     * (core.rune.works.Works.Role#code, 0 for none) and its module's size (0 when it hasn't formed); for a keystone, its
     * writ (rune.WritService#encoded: anchor, side, how each line reads, the lines; empty for none). A keystone with a
     * Muffle rune beside its module's names the box its module fills ({@code muffleFrom} to {@code muffleTo}, BlockPos
     * longs), where clients hear none of its sounds.
     */
    public record Entry(long pos, byte face, String strokes, float fill, int color, boolean hidden, int owner, boolean turret, byte works,
                        int size, String writ, boolean muffled, long muffleFrom, long muffleTo) {
        public Entry(long pos, byte face, String strokes, float fill, int color, boolean hidden, int owner, boolean turret, byte works,
                     int size, String writ) {
            this(pos, face, strokes, fill, color, hidden, owner, turret, works, size, writ, false, 0, 0);
        }
    }

    public static void encode(InscriptionSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeLong(msg.chunk);
        buf.writeBoolean(msg.full);
        buf.writeVarInt(msg.entries.size());
        for (Entry e : msg.entries) {
            buf.writeLong(e.pos);
            buf.writeByte(e.face);
            buf.writeUtf(e.strokes, MAX_STROKES);
            buf.writeFloat(e.fill);
            buf.writeInt(e.color);
            buf.writeBoolean(e.hidden);
            buf.writeInt(e.owner);
            buf.writeBoolean(e.turret);
            buf.writeByte(e.works);
            buf.writeVarInt(e.size);
            buf.writeUtf(e.writ, MAX_WRIT);
            buf.writeBoolean(e.muffled);
            if (e.muffled) {
                buf.writeLong(e.muffleFrom);
                buf.writeLong(e.muffleTo);
            }
        }
    }

    public static InscriptionSyncPacket decode(FriendlyByteBuf buf) {
        long chunk = buf.readLong();
        boolean full = buf.readBoolean();
        int n = Math.min(buf.readVarInt(), MAX_ENTRIES);
        List<Entry> entries = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            long pos = buf.readLong();
            byte face = buf.readByte();
            String strokes = buf.readUtf(MAX_STROKES);
            float fill = buf.readFloat();
            int color = buf.readInt();
            boolean hidden = buf.readBoolean();
            int owner = buf.readInt();
            boolean turret = buf.readBoolean();
            byte works = buf.readByte();
            int size = buf.readVarInt();
            String writ = buf.readUtf(MAX_WRIT);
            boolean muffled = buf.readBoolean();
            long from = muffled ? buf.readLong() : 0, to = muffled ? buf.readLong() : 0;
            entries.add(new Entry(pos, face, strokes, fill, color, hidden, owner, turret, works, size, writ, muffled, from, to));
        }
        return new InscriptionSyncPacket(chunk, full, entries);
    }

    public static void handle(InscriptionSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.ClientInscriptions.receive(msg));
    }
}
