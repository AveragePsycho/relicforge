package com.jams.relicforge.fate;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (the Fateweaver cornerstone): a weaver's threads, sent every half second while any hold
 * (fate.FateService), so newcomers catch up and threads nobody hears of fade. An empty list cuts them all at once.
 *
 * @param owner the weaver's entity id
 * @param rgb   the threads' colour (the relic's element)
 * @param lines each thread
 */
public record FatePacket(int owner, int rgb, List<Line> lines) {

    /** Thread kinds: two creatures, a creature and a block, a creature and a hazard, a loose end in the weaver's hand. */
    public static final byte SHARED = 0, ANCHOR = 1, HAZARD = 2, LOOSE = 3;

    /** One thread: from creature {@code a} to creature {@code b} (-1: none) or the point {@code x, y, z}. */
    public record Line(int a, int b, double x, double y, double z, byte kind) {}

    public static void encode(FatePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.owner);
        buf.writeInt(msg.rgb);
        buf.writeVarInt(msg.lines.size());
        for (Line l : msg.lines) {
            buf.writeVarInt(l.a);
            buf.writeVarInt(l.b + 1);
            buf.writeDouble(l.x);
            buf.writeDouble(l.y);
            buf.writeDouble(l.z);
            buf.writeByte(l.kind);
        }
    }

    public static FatePacket decode(FriendlyByteBuf buf) {
        int owner = buf.readVarInt(), rgb = buf.readInt();
        int n = Math.min(32, buf.readVarInt());
        List<Line> lines = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            lines.add(new Line(buf.readVarInt(), buf.readVarInt() - 1, buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readByte()));
        }
        return new FatePacket(owner, rgb, lines);
    }

    public static void handle(FatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.vfx.FateThreads.receive(msg));
    }
}
