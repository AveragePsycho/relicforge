package com.jams.relicforge.blight;

import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.core.blight.works.OutpostRoom;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Blight in the Backrooms' levels (rf234, question 49B): outposts. A level's walls and floors can't be cut, so a
 * Hive there takes a room and lines it ({@link OutpostRoom}) instead of digging a chamber and raising Works; its Hold
 * grows in the pocket behind a gate in the room ({@link Holds}); and while its Heart stands, the rooms round it stop
 * shuffling ({@code BackroomsShuffle.pinned}). When it dies the pin lifts and the next shuffle clears the room.
 */
public final class Outposts {
    private Outposts() {}

    /** Outposts start this much stronger (the levels are dangerous already), and found half as often. */
    static final int START_BONUS = 15;
    static final double FOUND_CHANCE = 0.5;
    /** Lining placed per Works step, and how much a Hive lines in all (more as it grows). */
    static final int PER_STEP = 3;
    /** How long a room's plan stands before it is looked at again (the level may have moved round it). */
    static final long REPLAN = 6000;

    public static boolean is(Level level) {
        return BackroomsLevels.is(level);
    }

    static int most(int strain) {
        return Math.min(500, 60 + strain * 4);
    }

    /** The level as an outpost sees it. */
    static OutpostRoom.Grid grid(ServerLevel level) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        return new OutpostRoom.Grid() {
            @Override
            public boolean air(int x, int y, int z) {
                m.set(x, y, z);
                return level.isLoaded(m) && level.getBlockState(m).isAir();
            }

            @Override
            public boolean solid(int x, int y, int z) {
                m.set(x, y, z);
                if (!level.isLoaded(m)) return false;
                BlockState s = level.getBlockState(m);
                return !s.isAir() && !HiveWorks.works(s) && !s.is(ModBlocks.BLIGHT_HEART.get()) && s.isCollisionShapeFullBlock(level, m);
            }
        };
    }

    /** Where an outpost could take root in the column at (x, z): the floor of a big enough room near {@code nearY}. */
    static BlockPos site(ServerLevel level, int x, int z, int nearY) {
        OutpostRoom.Grid g = grid(level);
        int top = Math.min(level.getMaxBuildHeight() - OutpostRoom.HEADROOM, nearY + 12), bottom = Math.max(level.getMinBuildHeight() + 1, nearY - 12);
        for (int y = top; y >= bottom; y--) {
            if (!g.air(x, y, z) || !g.solid(x, y - 1, z)) continue;
            if (OutpostRoom.room(g, x, y, z) && !Hives.built(level, new BlockPos(x, y, z))) return new BlockPos(x, y, z);
        }
        return null;
    }

    /** A new outpost: its Heart on the room's floor, a lit pillar from it to the ceiling. */
    static void found(ServerLevel level, Hives.Hive h) {
        int a = h.aspect.ordinal();
        level.setBlock(h.heart, ModBlocks.BLIGHT_HEART.get().defaultBlockState().setValue(BlightBlocks.ASPECT, a), 3);
        BlockPos.MutableBlockPos p = h.heart.mutable();
        for (int y = 1; y <= OutpostRoom.UP; y++) {
            p.setY(h.heart.getY() + y);
            if (!level.getBlockState(p).isAir()) break;
            level.setBlock(p, HiveWorks.block(y % 3 == 0 ? Part.GLYPH : Part.PILLAR, a), 2);
        }
    }

    private record Plan(long at, List<OutpostRoom.Spot> spots) {}

    private static final Map<Long, Plan> PLANS = new HashMap<>();

    /** One Works step for an outpost: a few more blocks of its room's lining, nearest the Heart first. */
    static void grow(ServerLevel level, Hives hs, Hives.Hive h, long now) {
        if (h.sealed(now)) return;
        Plan plan = PLANS.get(h.id);
        if (plan == null || now - plan.at() > REPLAN) {
            plan = new Plan(now, OutpostRoom.lining(grid(level), h.heart.getX(), h.heart.getY(), h.heart.getZ()));
            PLANS.put(h.id, plan);
        }
        int most = most(h.strain(now)), placed = 0, a = h.aspect.ordinal();
        OutpostRoom.Grid g = grid(level);
        int budget = BlightLoad.scaled(PER_STEP);
        for (int i = 0; i < plan.spots().size() && i < most && placed < budget; i++) {
            OutpostRoom.Spot s = plan.spots().get(i);
            BlockPos at = new BlockPos(s.x(), s.y(), s.z());
            if (!g.air(s.x(), s.y(), s.z())) continue; // lined already, or something stands there now
            if (!touches(g, s)) continue; // the level moved: no wall to line any more
            level.setBlock(at, HiveWorks.block(s.part(), a), 2);
            placed++;
        }
    }

    private static boolean touches(OutpostRoom.Grid g, OutpostRoom.Spot s) {
        for (Direction d : Direction.values()) if (g.solid(s.x() + d.getStepX(), s.y() + d.getStepY(), s.z() + d.getStepZ())) return true;
        return false;
    }

    static void forget(long hive) {
        PLANS.remove(hive);
    }

    /** Whether a living outpost's Heart stands in the box (a region of a level): if so, it holds still. */
    public static boolean pins(ServerLevel level, int x0, int z0, int x1, int z1) {
        for (Hives.Hive h : Hives.of(level).all()) {
            int x = h.heart.getX(), z = h.heart.getZ();
            if (x >= x0 - OutpostRoom.REACH && x <= x1 + OutpostRoom.REACH && z >= z0 - OutpostRoom.REACH && z <= z1 + OutpostRoom.REACH) return true;
        }
        return false;
    }
}
