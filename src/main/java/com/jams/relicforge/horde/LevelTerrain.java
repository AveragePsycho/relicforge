package com.jams.relicforge.horde;

import com.jams.relicforge.core.horde.HordeTerrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * The horde's view of a server level (core.horde.HordeTerrain): reads loaded chunk sections directly, never loads a
 * chunk, and treats unloaded ground as solid (no links lead into it). The nav band is a slice of heights round the
 * yard's or city's streets, so a chunk build reads a few dozen rows, not the whole world height.
 */
final class LevelTerrain implements HordeTerrain {
    private final ServerLevel level;
    private final int minY, maxY;
    private long lastKey = Long.MIN_VALUE;
    private LevelChunk last;

    LevelTerrain(ServerLevel level, int minY, int maxY) {
        this.level = level;
        this.minY = Math.max(minY, level.getMinBuildHeight() + 1);
        this.maxY = Math.min(maxY, level.getMaxBuildHeight() - 2);
    }

    /** Chunks can come and go between ticks: drop the cached one. */
    void forget() {
        lastKey = Long.MIN_VALUE;
        last = null;
    }

    @Override
    public boolean solid(int x, int y, int z) {
        if (y < level.getMinBuildHeight()) return true;
        if (y >= level.getMaxBuildHeight()) return false;
        int cx = x >> 4, cz = z >> 4;
        long k = ChunkPos.asLong(cx, cz);
        if (k != lastKey) {
            last = level.getChunkSource().getChunkNow(cx, cz);
            lastKey = k;
        }
        if (last == null) return true;
        LevelChunkSection s = last.getSection(last.getSectionIndex(y));
        if (s.hasOnlyAir()) return false;
        BlockState st = s.getBlockState(x & 15, y & 15, z & 15);
        return st.blocksMotion();
    }

    /** Sight is stopped by what you can't see through (glass and leaves let it by). */
    @Override
    public boolean opaque(int x, int y, int z) {
        if (!solid(x, y, z)) return false;
        if (last == null) return true;
        BlockState st = last.getSection(last.getSectionIndex(y)).getBlockState(x & 15, y & 15, z & 15);
        return st.canOcclude();
    }

    @Override
    public int minY() {
        return minY;
    }

    @Override
    public int maxY() {
        return maxY;
    }
}
