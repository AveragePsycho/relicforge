package com.jams.relicforge.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client (Runeworks): a stack set off along a channel. {@code points} are where it slides through (x, y, z
 * each), evenly half a block apart, and it takes {@code ticks} to cover them all.
 */
public record TransitPacket(ItemStack item, int ticks, float[] points) {
    private static final int MAX_POINTS = 3 * 1024;

    public static void encode(TransitPacket msg, FriendlyByteBuf buf) {
        buf.writeItem(msg.item);
        buf.writeVarInt(msg.ticks);
        buf.writeVarInt(msg.points.length);
        for (float f : msg.points) buf.writeFloat(f);
    }

    public static TransitPacket decode(FriendlyByteBuf buf) {
        ItemStack item = buf.readItem();
        int ticks = buf.readVarInt();
        int n = Math.min(buf.readVarInt(), MAX_POINTS);
        float[] pts = new float[n];
        for (int i = 0; i < n; i++) pts[i] = buf.readFloat();
        return new TransitPacket(item, ticks, pts);
    }

    public static void handle(TransitPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.rune.ClientWorks.transit(msg));
    }

    /** Waypoints flattened. */
    public static float[] flat(List<double[]> pts) {
        float[] out = new float[pts.size() * 3];
        for (int i = 0; i < pts.size(); i++) {
            out[i * 3] = (float) pts.get(i)[0];
            out[i * 3 + 1] = (float) pts.get(i)[1];
            out[i * 3 + 2] = (float) pts.get(i)[2];
        }
        return out;
    }

    public static List<double[]> unflat(float[] f) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i + 2 < f.length; i += 3) out.add(new double[] {f[i], f[i + 1], f[i + 2]});
        return out;
    }
}
