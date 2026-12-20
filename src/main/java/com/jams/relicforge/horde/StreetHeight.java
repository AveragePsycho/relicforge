package com.jams.relicforge.horde;

import com.jams.relicforge.core.horde.FarFigures;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Where a far figure stands (R1), read the same way on the server (HordeService's groundAt) and the client
 * (client.horde.FarCrowd) from a level: {@link FarFigures#street} over the motion-blocking heightmap and the nav band,
 * with blocks read as the nav reads them (blocksMotion solid, fluids wet). The heightmap alone put figures on roofs
 * past the band, on water, on a test yard's floor 200 blocks up: places the walking crowd has no node.
 */
public final class StreetHeight {
    private StreetHeight() {}

    /** Street height at (x, z) in a band, or FarFigures.UNLOADED / NO_STAND. */
    public static int at(Level level, int x, int z, int bandMin, int bandMax) {
        return at(level, x, z, bandMin, bandMax, Integer.MAX_VALUE);
    }

    /** As above, the scan starting no higher than {@code top} (the street under a roof, FarFigures.spots). */
    public static int at(Level level, int x, int z, int bandMin, int bandMax, int top) {
        if (!level.hasChunk(x >> 4, z >> 4)) return FarFigures.UNLOADED;
        int hm = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int lo = level.getMinBuildHeight(), hi = level.getMaxBuildHeight();
        return FarFigures.street(x, z, hm, Math.max(bandMin, lo), Math.min(bandMax, hi - 2), top, (bx, by, bz) -> {
            if (by < lo) return FarFigures.Blocks.SOLID;
            if (by >= hi) return FarFigures.Blocks.AIR;
            return kind(level.getBlockState(p.set(bx, by, bz)));
        });
    }

    /** A block as a standing body meets it. */
    public static int kind(BlockState st) {
        if (st.blocksMotion()) return FarFigures.Blocks.SOLID;
        return st.getFluidState().isEmpty() ? FarFigures.Blocks.AIR : FarFigures.Blocks.WET;
    }
}
