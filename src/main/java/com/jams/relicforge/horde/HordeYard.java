package com.jams.relicforge.horde;

import com.jams.relicforge.core.horde.CityField;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * The horde test yard (outbreak brief B step 3), laid west of where the operator stands:
 * <pre>
 *   x: -118 ............. -50 ........ -14 .. 0 .. +10
 *      open lot (crowd    choke: a      5-high   you, on a
 *      appears here)      3-wide gap    wall     platform
 *                         + glass pane
 * </pre>
 * walled round 8 high (past any pile), floored with stone. Its city cells are stocked so the crowd appears out at
 * the west end and comes for whoever stands at the east end: through the gap (or the glass), then over the wall.
 * The yard's blocks are placed with no neighbour updates; it is a playtest rig, op only. What it replaced is kept and
 * put back when its horde stops (R1: a yard laid while flying stayed in the sky, and far figures stood on it).
 */
public final class HordeYard {
    private HordeYard() {}

    public static final int WEST = -118, EAST = 10, HALF = 40, HIGH = 12;

    /** Builds the yard at {@code o} (the operator's feet) and starts its horde with {@code count} infected. */
    public static HordeService.Instance build(ServerLevel level, BlockPos o, int count) {
        return build(level, o, count, null);
    }

    /** As above with the crowd's seed fixed (the benchmark); null: from the level seed. */
    public static HordeService.Instance build(ServerLevel level, BlockPos o, int count, Long seed) {
        BlockState air = Blocks.AIR.defaultBlockState(), floor = Blocks.POLISHED_ANDESITE.defaultBlockState(),
                wall = Blocks.STONE_BRICKS.defaultBlockState(), glass = Blocks.GLASS_PANE.defaultBlockState(),
                mark = Blocks.YELLOW_CONCRETE.defaultBlockState();
        // The horde running here now goes first: a yard it ran in is put back before this one is laid over it.
        HordeService.stop(level);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        Restore keep = new Restore(level);
        for (int x = WEST - 1; x <= EAST + 1; x++)
            for (int z = -HALF - 1; z <= HALF + 1; z++) {
                boolean rim = x == WEST - 1 || x == EAST + 1 || z == -HALF - 1 || z == HALF + 1;
                for (int y = -2; y <= HIGH; y++) {
                    BlockState s = y < 0 ? floor : rim && y <= 7 ? wall : air;
                    keep.set(m.set(o.getX() + x, o.getY() + y, o.getZ() + z), s, 2 | 16);
                }
            }
        // The choke: two blocks of building leave a 3-wide gap at z -1..1; half the gap's width is glass.
        for (int x = -54; x <= -46; x++)
            for (int z = -HALF; z <= HALF; z++)
                if (Math.abs(z) > 1)
                    for (int y = 0; y <= 5; y++) keep.set(m.set(o.getX() + x, o.getY() + y, o.getZ() + z), wall, 2 | 16);
        for (int z = -1; z <= 1; z++)
            for (int y = 0; y <= 1; y++)
                if (z == 1) keep.set(m.set(o.getX() - 50, o.getY() + y, o.getZ() + z), glass, 2 | 16);
        // The wall: 5 high, 2 thick, right across, flat on top so a crowd that crests it can stand there.
        for (int x = -15; x <= -14; x++)
            for (int z = -HALF; z <= HALF; z++)
                for (int y = 0; y <= 4; y++) keep.set(m.set(o.getX() + x, o.getY() + y, o.getZ() + z), wall, 2 | 16);
        // Your platform: one block up, marked yellow.
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++) keep.set(m.set(o.getX() + x, o.getY(), o.getZ() + z), mark, 2 | 16);

        AABB box = new AABB(o.getX() + WEST - 2, o.getY() - 4, o.getZ() - HALF - 2, o.getX() + EAST + 2, o.getY() + HIGH, o.getZ() + HALF + 2);
        HordeService.Instance in = HordeService.start(level, o.getY() - 4, o.getY() + HIGH, box, seed);
        in.alwaysNight = true;
        in.yard = keep;
        // City cells over the yard; the crowd is stocked in the western ones (well out of sight of the platform).
        int cx0 = Math.floorDiv(o.getX() + WEST, CityField.CELL), cx1 = Math.floorDiv(o.getX() + EAST, CityField.CELL);
        int cz0 = Math.floorDiv(o.getZ() - HALF, CityField.CELL), cz1 = Math.floorDiv(o.getZ() + HALF, CityField.CELL);
        java.util.List<Long> stock = new java.util.ArrayList<>();
        for (int cx = cx0; cx <= cx1; cx++)
            for (int cz = cz0; cz <= cz1; cz++) {
                in.city().addCell(cx, cz, 0);
                if ((cx + 1) * CityField.CELL <= o.getX() - 56) stock.add(CityField.key(cx, cz));
            }
        if (stock.isEmpty()) stock.add(CityField.key(cx0, cz0));
        for (int i = 0; i < stock.size(); i++) in.city().add(stock.get(i), count / stock.size() + (i < count % stock.size() ? 1 : 0));
        return in;
    }

    /** The blocks a yard replaced, put back (with no neighbour updates, as laid) when its horde stops. */
    public static final class Restore {
        private final ServerLevel level;
        private final it.unimi.dsi.fastutil.longs.LongArrayList at = new it.unimi.dsi.fastutil.longs.LongArrayList();
        private final java.util.ArrayList<BlockState> was = new java.util.ArrayList<>();
        private final it.unimi.dsi.fastutil.longs.LongOpenHashSet seen = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        private boolean done;

        Restore(ServerLevel level) {
            this.level = level;
        }

        /** Lays {@code s} at {@code p}, keeping what was there the first time this spot is laid. */
        void set(BlockPos p, BlockState s, int flags) {
            BlockState old = level.getBlockState(p);
            if (old == s) return;
            long k = p.asLong();
            if (seen.add(k)) { at.add(k); was.add(old); }
            level.setBlock(p, s, flags);
        }

        /** Blocks laid. */
        public int size() {
            return at.size();
        }

        /** Puts every replaced block back (once). */
        public void restore() {
            if (done) return;
            done = true;
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int i = at.size() - 1; i >= 0; i--) level.setBlock(m.set(at.getLong(i)), was.get(i), 2 | 16);
        }
    }
}
