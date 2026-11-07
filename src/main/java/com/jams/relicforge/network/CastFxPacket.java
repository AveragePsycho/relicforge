package com.jams.relicforge.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (rf766): what a kiln's melt looks like in the world, for everyone near it. {@code MELT}: the hollow
 * ({@code cells}) fills to {@code fill} (0-1) with molten {@code rgb} over {@code ticks}. {@code POUR}: it runs out over
 * {@code ticks} along the Pour Channels ({@code channels}) into the molds on the Casting Tables ({@code tables}), which
 * fill and cool. {@code DRAIN}: it's let out (a walked-away or burst melt).
 */
public record CastFxPacket(int kind, BlockPos hearth, int rgb, float fill, int ticks, long[] cells, long[] tables, long[] channels) {
    public static final int MELT = 0, POUR = 1, DRAIN = 2;
    private static final int MAX = 256;

    public static void encode(CastFxPacket m, FriendlyByteBuf buf) {
        buf.writeByte(m.kind);
        buf.writeBlockPos(m.hearth);
        buf.writeInt(m.rgb);
        buf.writeFloat(m.fill);
        buf.writeVarInt(m.ticks);
        longs(buf, m.cells);
        longs(buf, m.tables);
        longs(buf, m.channels);
    }

    private static void longs(FriendlyByteBuf buf, long[] v) {
        buf.writeVarInt(v.length);
        for (long l : v) buf.writeLong(l);
    }

    private static long[] longs(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), MAX);
        long[] v = new long[n];
        for (int i = 0; i < n; i++) v[i] = buf.readLong();
        return v;
    }

    public static CastFxPacket decode(FriendlyByteBuf buf) {
        int kind = buf.readByte();
        BlockPos hearth = buf.readBlockPos();
        int rgb = buf.readInt();
        float fill = buf.readFloat();
        int ticks = buf.readVarInt();
        return new CastFxPacket(kind, hearth, rgb, fill, ticks, longs(buf), longs(buf), longs(buf));
    }

    public static void handle(CastFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.workshop.ClientCastFx.take(msg));
    }
}
