package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.dome.Dome;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;

/** Small questions the fight asks of the ground: where its surface is, and whether a spot is somebody's home. */
public final class Ground {
    private Ground() {}

    /** No taking, bleed or station within this many blocks of where someone respawns, or of the world's spawn. */
    static final int HOME = 56;
    /** A chunk holding this many block entities (chests, furnaces, ...) is someone's base: the fight goes round it. */
    static final int BASE_BLOCK_ENTITIES = 4;

    /** The top of the solid ground in a column, under any trees, plants or snow; the column must be loaded. */
    public static int surface(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y, z);
        int floor = level.getMinBuildHeight() + 1;
        while (p.getY() > floor) {
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && !s.canBeReplaced() && s.getFluidState().isEmpty()) break;
            p.move(0, -1, 0);
        }
        return p.getY();
    }

    /** The top of anything in a column: the highest non-air block. */
    static int top(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
    }

    public static boolean loaded(ServerLevel level, int x, int z) {
        return level.hasChunk(x >> 4, z >> 4);
    }

    /** Where players come back to life, and the world's spawn: places the fight leaves alone. */
    public static List<BlockPos> homes(ServerLevel level) {
        List<BlockPos> out = new ArrayList<>();
        out.add(level.getSharedSpawnPos());
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            if (p.getRespawnPosition() != null && level.dimension().equals(p.getRespawnDimension())) out.add(p.getRespawnPosition());
        }
        return out;
    }

    /** Whether the box {x0, z0, x1, z1} keeps clear of every home, and of chunks full of block entities. */
    public static boolean spare(ServerLevel level, int[] box, List<BlockPos> homes) {
        for (BlockPos h : homes) {
            if (h.getX() >= box[0] - HOME && h.getX() <= box[2] + HOME && h.getZ() >= box[1] - HOME && h.getZ() <= box[3] + HOME) return false;
        }
        for (int cx = box[0] >> 4; cx <= box[2] >> 4; cx++) {
            for (int cz = box[1] >> 4; cz <= box[3] >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                if (level.getChunk(cx, cz).getBlockEntitiesPos().size() >= BASE_BLOCK_ENTITIES) return false;
            }
        }
        return true;
    }

    /** Whether a point is well inside the dome (the fight's ground stays off the apron and the wall). */
    public static boolean inside(int x, int z, int margin) {
        return !Dome.wall() || Dome.column(x, z) < Dome.radius() - Dome.APRON - Dome.BLEND - margin;
    }

    static long chunk(int x, int z) {
        return ChunkPos.asLong(x >> 4, z >> 4);
    }
}
