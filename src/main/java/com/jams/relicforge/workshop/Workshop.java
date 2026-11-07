package com.jams.relicforge.workshop;

import com.jams.relicforge.block.RelicForgeBlock;
import com.jams.relicforge.block.Station;
import com.jams.relicforge.block.StationTier;
import com.jams.relicforge.block.WorkshopStationBlock;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.StationLevel;
import com.jams.relicforge.core.workshop.WorkshopTier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Map;

/**
 * Finds a workshop: the Hearth and the nearest of each station within {@link #RADIUS} blocks of it.
 * The workshop's tier is its weakest block among those a forging needs.
 */
public final class Workshop {
    private Workshop() {}

    public static final int RADIUS = 6;

    /** What's around one Hearth: the nearest block of each station, and each one's tier. */
    public record Scan(BlockPos hearth, WorkshopTier hearthTier, Map<Station, BlockPos> stations, Map<Station, WorkshopTier> tiers) {
        public boolean has(Station s) {
            return stations.containsKey(s);
        }

        /** Bitmask of the five stations present (bit 0 the furnace ... bit 4 the trough). */
        public int mask() {
            int m = 0;
            for (Station s : Station.values()) if (s != Station.HEARTH && s.oldPath() && has(s)) m |= 1 << (s.ordinal() - 1);
            return m;
        }

        /**
         * The tier a forging works at: the Hearth's and every needed station's, whichever is lowest. rf750: each reads its
         * level (1-2 Crude, 3-4 Tempered, 5 Resonant); the Bellows and the Quench Trough are fixtures now and the Soul
         * Font isn't on the old path, so none of them counts.
         */
        public WorkshopTier tier(boolean resonance) {
            WorkshopTier t = hearthTier;
            for (Map.Entry<Station, WorkshopTier> e : tiers.entrySet()) {
                if (e.getKey() == Station.RESONANCE_ALTAR && !resonance) continue;
                if (e.getKey() == Station.BELLOWS_FURNACE || e.getKey() == Station.QUENCH_TROUGH || !e.getKey().oldPath()) continue;
                if (e.getValue().ordinal() < t.ordinal()) t = e.getValue();
            }
            return t;
        }

        /** Whether every station the work needs is here. */
        public boolean complete(boolean resonance) {
            for (Station s : Station.values()) {
                if (s == Station.HEARTH || !s.oldPath() || (s == Station.RESONANCE_ALTAR && !resonance)) continue;
                if (!has(s)) return false;
            }
            return true;
        }
    }

    public static Scan scan(Level level, BlockPos hearth) {
        Map<Station, BlockPos> found = new EnumMap<>(Station.class);
        Map<Station, WorkshopTier> tiers = new EnumMap<>(Station.class);
        Map<Station, Double> best = new EnumMap<>(Station.class);
        for (BlockPos p : BlockPos.betweenClosed(hearth.offset(-RADIUS, -RADIUS, -RADIUS), hearth.offset(RADIUS, RADIUS, RADIUS))) {
            BlockState st = level.getBlockState(p);
            if (!(st.getBlock() instanceof WorkshopStationBlock b)) continue;
            double d = p.distSqr(hearth);
            if (d < best.getOrDefault(b.station(), Double.MAX_VALUE)) {
                best.put(b.station(), d);
                found.put(b.station(), p.immutable());
            }
        }
        // rf750: each station's tier is its level now, read from what it's built of and what stands round it.
        for (Map.Entry<Station, BlockPos> e : found.entrySet()) tiers.put(e.getKey(), tierAt(level, e.getValue()));
        WorkshopTier ht = tierAt(level, hearth);
        return new Scan(hearth.immutable(), ht, found, tiers);
    }

    /** The nearest Hearth within reach of a station, or null. */
    @Nullable
    public static BlockPos hearthNear(Level level, BlockPos station) {
        BlockPos out = null;
        double best = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(station.offset(-RADIUS, -RADIUS, -RADIUS), station.offset(RADIUS, RADIUS, RADIUS))) {
            if (level.getBlockState(p).getBlock() instanceof RelicForgeBlock && p.distSqr(station) < best) {
                best = p.distSqr(station);
                out = p.immutable();
            }
        }
        return out;
    }

    /**
     * The tier of the block at {@code pos} (crude if it has none). rf750: a forge station's is its level's
     * ({@link Stations}); the alchemy lab's blocks keep their own tier.
     */
    public static WorkshopTier tierAt(Level level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        if (Stations.Kind.of(st) != null) {
            Stations.Reading r = Stations.read(level, pos);
            return r == null ? WorkshopTier.CRUDE : StationLevel.tier(r.relicLevel());
        }
        if (st.getBlock() instanceof WorkshopStationBlock) return WorkshopTier.CRUDE; // the Bellows, the Quench Trough: fixtures
        return st.hasProperty(StationTier.PROPERTY) ? st.getValue(StationTier.PROPERTY).tier : WorkshopTier.CRUDE;
    }

    public static Station stationOf(Stage stage) {
        return Station.of(stage);
    }
}
