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

/** Workshop reach: how far a Casting Forge serves its tables, and the tier a station's block works at. */
public final class Workshop {
    private Workshop() {}

    public static final int RADIUS = 6;

    /** The nearest Casting Forge within reach of a station, or null. */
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
