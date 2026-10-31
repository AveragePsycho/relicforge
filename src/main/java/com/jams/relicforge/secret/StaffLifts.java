package com.jams.relicforge.secret;

import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Where the Staff Lifts and service lifts stand (secrets steps 4 and 5): in the Lobby's border walls (borders never move), two blocks along the
 * wall from a doorway, about one doorway in {@link #ONE_IN}, facing whichever side has floor in front. Placed as region
 * plaques are, the first time the chunk loads ({@code backrooms.RegionPlaques}).
 */
public final class StaffLifts {
    private StaffLifts() {}

    /** About one doorway in this many gets a lift beside it. */
    static final int ONE_IN = 14;
    /** About one doorway in this many gets a service lift (secrets step 5). */
    static final int SERVICE_ONE_IN = 18;

    /**
     * The doorway whose first open block is at {@code first} along a border line ({@code at}, {@code alongZ}) on the storey
     * whose feet are at {@code y}: a lift two blocks before it, if this doorway is picked and the wall there will take one.
     */
    public static void beside(ServerLevel level, int at, int y, int first, boolean alongZ) {
        if (!Backrooms.lobby(level)) return;
        long h = Seeds.mix(Seeds.combine(Seeds.combine(level.getSeed(), Seeds.ofString("staff_lift")), Seeds.combine(Seeds.combine(at, y), first)));
        if (Math.floorMod(h, ONE_IN) == 0) place(level, at, y, first - 2, alongZ, ModBlocks.STAFF_LIFT.get());
        // Step 5: a service lift down to the Off-Plan floors, four blocks before about one doorway in SERVICE_ONE_IN.
        long g = Seeds.mix(Seeds.combine(Seeds.combine(level.getSeed(), Seeds.ofString("service_lift")), Seeds.combine(Seeds.combine(at, y), first)));
        if (Math.floorMod(g, SERVICE_ONE_IN) == 0) place(level, at, y, first - 4, alongZ, ModBlocks.SERVICE_LIFT.get());
        // The Staff Lounge's door with no handle, six blocks before about one doorway in Lounge.ONE_IN (worlds that rolled it).
        long l = Seeds.mix(Seeds.combine(Seeds.combine(level.getSeed(), Seeds.ofString("lounge_door")), Seeds.combine(Seeds.combine(at, y), first)));
        if (Math.floorMod(l, Lounge.ONE_IN) == 0 && Lounge.rolled(level.getServer())) place(level, at, y, first - 6, alongZ, ModBlocks.LOUNGE_DOOR.get());
    }

    /** A lift's lower half at {@code along} on the border line, if the wall there will take one. */
    static void place(ServerLevel level, int at, int y, int spot, boolean alongZ, Block block) {
        BlockPos lower = alongZ ? new BlockPos(at, y, spot) : new BlockPos(spot, y, at);
        // Wall at both heights, and wall either side along the line (the lift is set into a wall, not a corner).
        Direction along = alongZ ? Direction.SOUTH : Direction.EAST;
        for (BlockPos p : new BlockPos[] {lower, lower.above(), lower.relative(along.getOpposite()), lower.above().relative(along.getOpposite())})
            if (!solid(level, p)) return;
        // Faces the side with floor in front: feet and head clear over something solid.
        Direction side = alongZ ? Direction.EAST : Direction.SOUTH;
        Direction face = null;
        for (Direction d : new Direction[] {side, side.getOpposite()}) {
            BlockPos f = lower.relative(d);
            if (level.getBlockState(f).isAir() && level.getBlockState(f.above()).isAir() && solid(level, f.below())) {
                face = d;
                break;
            }
        }
        if (face == null) return;
        BlockState lift = block.defaultBlockState().setValue(StaffLiftBlock.FACING, face);
        level.setBlock(lower, lift, Block.UPDATE_CLIENTS);
        level.setBlock(lower.above(), lift.setValue(StaffLiftBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
    }

    private static boolean solid(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.isSolidRender(level, p) && level.getBlockEntity(p) == null;
    }
}
