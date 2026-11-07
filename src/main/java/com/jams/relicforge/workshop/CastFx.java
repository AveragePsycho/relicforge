package com.jams.relicforge.workshop;

import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.network.CastFxPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.RelicContent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.network.PacketDistributor;

import java.util.List;
import java.util.Map;

/**
 * rf766 (Jams 2026-11-07, "visible liquid melting in a kiln ... pouring liquid into molds that visibly fill"): what a
 * cast looks like in the world, sent to everyone near the kiln ({@link CastFxPacket}, drawn by client.workshop.ClientCastFx).
 * The melt fills the kiln's hollow as the bellows work; the pour runs it out along the Pour Channels into each mold.
 */
public final class CastFx {
    private CastFx() {}

    /** How long the melt takes to rise in the kiln, and the pour to run out. */
    static final int RISE = 160, POUR = 50;

    /** The charge's colour: its materials' tints, weighted by units (the base metal leads). */
    static int colour(Map<String, Integer> clutch) {
        double r = 0, g = 0, b = 0, n = 0;
        for (Map.Entry<String, Integer> e : clutch.entrySet()) {
            ArtifactMaterial m = RelicContent.artifacts().material(e.getKey()).orElse(null);
            int t = m == null ? 0xC8C8D0 : m.tint();
            if (com.jams.relicforge.core.workshop.KilnStore.essence(e.getKey())) { // rf773: essence glows its rank's colour
                try {
                    t = StationFx.colour(com.jams.relicforge.core.relic.Rarity.byId(e.getKey().substring(
                            com.jams.relicforge.core.workshop.KilnStore.ESSENCE.length())));
                } catch (RuntimeException ignored) {
                }
            }
            r += ((t >> 16) & 0xFF) * e.getValue();
            g += ((t >> 8) & 0xFF) * e.getValue();
            b += (t & 0xFF) * e.getValue();
            n += e.getValue();
        }
        if (n == 0) return 0xFF8A3A;
        return ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (b / n);
    }

    /** The kiln at {@code hearth} filled {@code units} of {@code capacity} with a melt of {@code rgb}. */
    public static void melt(ServerLevel level, BlockPos hearth, int units, int capacity, int rgb) {
        melt(level, hearth, units, capacity, rgb, RISE);
    }

    /** rf769: the same, rising (or settling) to that level over {@code ticks}: the kiln's store as it melts or is drawn. */
    public static void melt(ServerLevel level, BlockPos hearth, int units, int capacity, int rgb, int ticks) {
        List<BlockPos> cells = Stations.hollow(level, hearth);
        if (cells.isEmpty()) return;
        float fill = capacity <= 0 ? 0.5f : Math.max(0.15f, Math.min(1f, units / (float) capacity));
        send(level, hearth, new CastFxPacket(CastFxPacket.MELT, hearth, rgb, fill, Math.max(1, ticks), longs(cells), new long[0], new long[0]));
    }

    /** The kiln at {@code hearth} poured into the molds on {@code tables}. */
    public static void pour(ServerLevel level, BlockPos hearth, List<BlockPos> tables, int rgb) {
        pour(level, hearth, tables, rgb, 0);
    }

    /** rf769: a pour that leaves {@code left} (0-1 of the hollow) still molten in the kiln's store: it settles, not drains. */
    public static void pour(ServerLevel level, BlockPos hearth, List<BlockPos> tables, int rgb, float left) {
        List<BlockPos> channels = CastingService.channelCells(level, hearth);
        send(level, hearth, new CastFxPacket(CastFxPacket.POUR, hearth, rgb, left, POUR, new long[0], longs(tables), longs(channels)));
    }

    /** The kiln's melt let out without a pour. */
    public static void drain(ServerLevel level, BlockPos hearth) {
        send(level, hearth, new CastFxPacket(CastFxPacket.DRAIN, hearth, 0, 0, 20, new long[0], new long[0], new long[0]));
    }

    private static void send(ServerLevel level, BlockPos at, CastFxPacket p) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(at)), p);
    }

    private static long[] longs(List<BlockPos> ps) {
        long[] out = new long[ps.size()];
        for (int i = 0; i < out.length; i++) out[i] = ps.get(i).asLong();
        return out;
    }
}
