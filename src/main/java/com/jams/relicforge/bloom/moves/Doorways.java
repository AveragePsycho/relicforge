package com.jams.relicforge.bloom.moves;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Doorways near a Dweller: a door, or a one-wide gap two high with a lintel over it and wall on both sides. A Dweller
 * waits beside one (Corner Wait) and hangs its strands across an open one (Strand Curtain).
 */
final class Doorways {
    private Doorways() {}

    /** A doorway at floor level {@code p}: the axis the walls run along (the way through is across it), or null. */
    @Nullable
    static Direction.Axis at(ServerLevel level, BlockPos p, boolean doors) {
        BlockState here = level.getBlockState(p);
        boolean door = here.is(BlockTags.DOORS);
        if (door && !doors) return null;
        if (!door && (!clear(level, p) || !clear(level, p.above()))) return null;
        if (!solid(level, p.below()) || !solid(level, p.above(2))) return null;
        if (solid(level, p.east()) && solid(level, p.west()) && solid(level, p.east().above()) && solid(level, p.west().above())
                && clear(level, p.north()) && clear(level, p.south())) return Direction.Axis.X;
        if (solid(level, p.north()) && solid(level, p.south()) && solid(level, p.north().above()) && solid(level, p.south().above())
                && clear(level, p.east()) && clear(level, p.west())) return Direction.Axis.Z;
        return null;
    }

    private static boolean clear(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    private static boolean solid(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).isCollisionShapeFullBlock(level, p);
    }

    private static List<BlockPos> find(ServerLevel level, BlockPos centre, int r, boolean doors) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dy = -2; dy <= 2; dy++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    m.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
                    if (!level.isLoaded(m)) continue;
                    if (at(level, m, doors) != null) out.add(m.immutable());
                }
        return out;
    }

    /** An open doorway (no door in it) within {@code r}, or null. */
    @Nullable
    static BlockPos open(ServerLevel level, BlockPos centre, int r, RandomSource random) {
        List<BlockPos> l = find(level, centre, r, false);
        return l.isEmpty() ? null : l.get(random.nextInt(l.size()));
    }

    /** A spot to stand flush beside a doorway within {@code r} (inside the room, against the wall), or null. */
    @Nullable
    static BlockPos beside(ServerLevel level, BlockPos centre, int r, RandomSource random) {
        List<BlockPos> l = find(level, centre, r, true);
        if (l.isEmpty()) return null;
        BlockPos d = l.get(random.nextInt(l.size()));
        Direction.Axis axis = at(level, d, true);
        if (axis == null) return null;
        // Through the doorway is across the wall's axis; the spot is one step through and one step along the wall.
        Direction through = axis == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
        Direction along = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int s1 : new int[]{1, -1})
            for (int s2 : new int[]{1, -1}) {
                BlockPos p = d.relative(through, s1).relative(along, s2);
                if (!clear(level, p) || !clear(level, p.above()) || !solid(level, p.below())) continue;
                double dist = p.distSqr(centre);
                if (dist < bestD) {
                    bestD = dist;
                    best = p;
                }
            }
        return best;
    }
}
