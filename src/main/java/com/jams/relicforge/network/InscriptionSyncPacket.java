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
     * writ (rune.WritService#encoded: anchor, side, how each line reads, the lines; empty for none).
     */
    public record Entry(long pos, byte face, String strokes, float fill, int color, boolean hidden, int owner, boolean turret, byte works,
                        int size, String writ) {}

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
        }
    }

    public static InscriptionSyncPacket decode(FriendlyByteBuf buf) {
        long chunk = buf.readLong();
        boolean full = buf.readBoolean();
        int n = Math.min(buf.readVarInt(), MAX_ENTRIES);
        List<Entry> entries = new ArrayList<>(n);
        for (int i = 0; i < n; i++) entries.add(new Entry(buf.readLong(), buf.readByte(), buf.readUtf(MAX_STROKES), buf.readFloat(), buf.readInt(),
                buf.readBoolean(), buf.readInt(), buf.readBoolean(), buf.readByte(), buf.readVarInt(), buf.readUtf(MAX_WRIT)));
        return new InscriptionSyncPacket(chunk, full, entries);
    }

    public static void handle(InscriptionSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.ClientInscriptions.receive(msg));
    }
}
