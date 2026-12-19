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

    /**
     * One pass over the chunk's sections (Spark 2026-12-17: the nav used to read each block through the palette several
     * times a build). Rows under the world are solid, rows over it air; an unloaded chunk can't be read.
     */
    @Override
    public boolean fillSolid(int cx, int cz, int y0, int y1, long[] bits) {
        return fillSolid(cx, cz, y0, y1, bits, null);
    }

    /**
     * How high a block state's collision top is, in sixteenths (1..16): a bottom slab 8, a daylight detector 6; full
     * blocks, stairs and anything taller (fences, walls) 16. Read off the state's own shape, once per state.
     */
    static int top(BlockState st) {
        byte t = TOPS.getByte(st);
        if (t != 0) return t;
        int v = 16;
        try {
            var shape = st.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO);
            if (!shape.isEmpty()) {
                double max = shape.max(net.minecraft.core.Direction.Axis.Y);
                if (max < 1) v = Math.max(1, Math.min(16, (int) Math.ceil(max * 16 - 1e-6)));
            }
        } catch (RuntimeException e) {
            v = 16;   // a block whose shape needs a real level: count it full, as before
        }
        synchronized (TOPS) {
            TOPS.put(st, (byte) v);
        }
        return v;
    }

    /** Collision tops by state (states are interned; at most a few thousand). */
    private static final it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap<BlockState> TOPS =
            new it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap<>();

    /** Whether a solid block stands lower than a full block (the nav's partial bits). */
    static boolean partial(BlockState st) {
        return st.blocksMotion() && top(st) < 16;
    }

    @Override
    public int topSixteenths(int x, int y, int z) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return 16;
        LevelChunk c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (c == null) return 16;
        LevelChunkSection s = c.getSection(c.getSectionIndex(y));
        if (s.hasOnlyAir()) return 16;
        return top(s.getBlockState(x & 15, y & 15, z & 15));
    }

    @Override
    public boolean fillSolid(int cx, int cz, int y0, int y1, long[] bits, long[] partial) {
        LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
        if (c == null) return false;
        int bottom = level.getMinBuildHeight(), top = level.getMaxBuildHeight();
        for (int y = y0; y < Math.min(bottom, y1 + 1); y++) {
            int base = (y - y0) << 8;
            for (int i = 0; i < 256; i++) bits[(base + i) >>> 6] |= 1L << (base + i);
        }
        int from = Math.max(y0, bottom), to = Math.min(y1, top - 1);
        if (from > to) return true;
        // Row by row over the band only. (PalettedContainer.getAll can't be used here: in 1.20.1 it calls back once per
        // distinct palette entry, not once per block, so the nav saw next to nothing solid.)
        for (int si = c.getSectionIndex(from); si <= c.getSectionIndex(to); si++) {
            LevelChunkSection s = c.getSection(si);
            if (s.hasOnlyAir()) continue;
            int sy = net.minecraft.core.SectionPos.sectionToBlockCoord(c.getSectionYFromSectionIndex(si));
            int ly0 = Math.max(from, sy) - sy, ly1 = Math.min(to, sy + 15) - sy;
            for (int ly = ly0; ly <= ly1; ly++) {
                int base = (sy + ly - y0) << 8;
                for (int z = 0; z < 16; z++)
                    for (int x = 0; x < 16; x++) {
                        BlockState st = s.getBlockState(x, ly, z);
                        if (!st.blocksMotion()) continue;
                        int b = base | z << 4 | x;
                        bits[b >>> 6] |= 1L << b;
                        if (partial != null && top(st) < 16) partial[b >>> 6] |= 1L << b;
                    }
            }
        }
        return true;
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
