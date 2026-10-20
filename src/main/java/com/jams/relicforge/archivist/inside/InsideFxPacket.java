package com.jams.relicforge.archivist.inside;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client: one of the inside's visual cues ({@link InsideCues}'s constants) to draw with Lodestone, by
 * client.archivist.inside.InsideVfx. {@code x/y/z} its anchor; {@code pts} further points as offsets from it (x, y, z
 * triples: a beam's far end, a sweep's path); {@code a} and {@code b} two numbers and {@code c} a whole one, whose meaning is
 * the cue's (a radius, a phase, a block state id, a style).
 */
public record InsideFxPacket(int cue, double x, double y, double z, float[] pts, float a, float b, int c) {
    /** At most this many extra points in one cue. */
    public static final int MAX_POINTS = 32;

    public static void encode(InsideFxPacket m, FriendlyByteBuf buf) {
        buf.writeByte(m.cue);
        buf.writeDouble(m.x);
        buf.writeDouble(m.y);
        buf.writeDouble(m.z);
        int n = Math.min(MAX_POINTS, m.pts.length / 3);
        buf.writeByte(n);
        for (int i = 0; i < n * 3; i++) buf.writeFloat(m.pts[i]);
        buf.writeFloat(m.a);
        buf.writeFloat(m.b);
        buf.writeVarInt(m.c);
    }

    public static InsideFxPacket decode(FriendlyByteBuf buf) {
        int cue = buf.readUnsignedByte();
        double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
        int n = Math.min(MAX_POINTS, buf.readUnsignedByte());
        float[] pts = new float[n * 3];
        for (int i = 0; i < pts.length; i++) pts[i] = buf.readFloat();
        return new InsideFxPacket(cue, x, y, z, pts, buf.readFloat(), buf.readFloat(), buf.readVarInt());
    }

    public static void handle(InsideFxPacket m, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.archivist.inside.InsideVfx.play(m));
    }
}
