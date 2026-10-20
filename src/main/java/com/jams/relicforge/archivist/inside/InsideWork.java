package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.fight.TakenGround;
import com.jams.relicforge.core.archivist.inside.FleshPlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
import com.jams.relicforge.core.archivist.inside.layout.Ground;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Ring one's blocks kept in step with the fight: a door that opens or reseals, a battery's crystal as its charge moves,
 * a spawner turning gold, a district's crust washing off ({@link #restamp}), redrawn from {@link InsidePlan} a slice a
 * tick where its chunks are loaded and marked to be redrawn when they next load where not. And taken ground grafted on
 * ({@link #graft}). Both repeat on the copies a ring's length either side, where players near the seam see them.
 */
final class InsideWork {
    private InsideWork() {}

    /** Blocks looked at a tick (most need nothing). */
    static final int BUDGET = 8192;
    /** Graft blocks set a tick. */
    static final int GRAFT_BUDGET = 4096;
    /** The heights a restamp redraws: the floor's underside to the walls' caps. */
    static final int LO = InsidePlan.BASE, HI = RingPlan.FLOOR + RingPlan.WALL;
    /** Taken ground is cut to this far from its middle, so it never runs into the district's organs. */
    static final int GRAFT_R = 18;

    /** A box to redraw (inclusive). */
    private record Box(int x0, int z0, int x1, int z1, int y0, int y1) {}

    private static final class Pass {
        final Box box;
        int x, z;

        Pass(Box box) {
            this.box = box;
            this.x = box.x0;
            this.z = box.z0;
        }
    }

    private static final Deque<Pass> PASSES = new ArrayDeque<>();

    /** Ground being grafted: where each block goes. */
    private record Setting(Deque<Map.Entry<BlockPos, BlockState>> blocks) {}

    private static final Deque<Setting> SETTING = new ArrayDeque<>();

    static void clear() {
        PASSES.clear();
        SETTING.clear();
    }

    static boolean busy() {
        return !PASSES.isEmpty() || !SETTING.isEmpty();
    }

    // ---- redrawing --------------------------------------------------------------------------------------------------

    /** Redraws the ring's blocks in ring box [r0, r1] by [z0, z1] (and its copies either side). */
    static void restamp(ServerLevel level, int r0, int z0, int r1, int z1, int y0, int y1) {
        restamp(level, RingPlan.LEN, r0, z0, r1, z1, y0, y1);
    }

    /** The same on a ring {@code len} round (world z). */
    static void restamp(ServerLevel level, int len, int r0, int z0, int r1, int z1, int y0, int y1) {
        InsideState s = InsideState.of(level.getServer());
        for (int k = -1; k <= 1; k++) {
            int x0 = r0 + k * len, x1 = r1 + k * len;
            for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
                for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                    if (level.hasChunk(cx, cz)) {
                        PASSES.add(new Pass(new Box(Math.max(x0, cx << 4), Math.max(z0, cz << 4), Math.min(x1, (cx << 4) + 15),
                                Math.min(z1, (cz << 4) + 15), y0, y1)));
                    } else if (s.pending.add(ChunkPos.asLong(cx, cz))) {
                        s.setDirty();
                    }
                }
            }
        }
    }

    /**
     * Redraws ring one's box [r0, r1] by [z0, z1] where its chunks are loaded only (its copies either side too): for what
     * changes often by the clock (the sphincter gates), which an unloaded chunk need not be marked for.
     */
    static void restampLoaded(ServerLevel level, int r0, int z0, int r1, int z1, int y0, int y1) {
        for (int k = -1; k <= 1; k++) {
            int x0 = r0 + k * RingPlan.LEN, x1 = r1 + k * RingPlan.LEN;
            for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
                for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                    if (!level.hasChunk(cx, cz)) continue;
                    PASSES.add(new Pass(new Box(Math.max(x0, cx << 4), Math.max(z0, cz << 4), Math.min(x1, (cx << 4) + 15),
                            Math.min(z1, (cz << 4) + 15), y0, y1)));
                }
            }
        }
    }

    /** Redraws a feature's footprint. */
    static void restamp(ServerLevel level, RingPlan.Feature f) {
        int pad = f.radius() + 2;
        if (f.kind() == RingPlan.Kind.DOOR) {
            restamp(level, f.r() - RingPlan.BULKHEAD_THICK, -RingPlan.DOOR_R - 3, f.r() + RingPlan.BULKHEAD_THICK, RingPlan.DOOR_R + 3,
                    RingPlan.FLOOR, RingPlan.FLOOR + RingPlan.DOOR_R * 2 + 4);
            return;
        }
        restamp(level, f.r() - pad, f.z() - pad, f.r() + pad, f.z() + pad, LO, RingPlan.FLOOR + 10);
    }

    /** Redraws a ring two feature's footprint (its z is across from the band's middle). */
    static void restampTwo(ServerLevel level, RingPlan.Feature f) {
        int z = Bands.TWO_Z + f.z(), base = StacksPlan.levelY(StacksPlan.level(f));
        if (f.kind() == RingPlan.Kind.DOOR) {
            int half = Bands.TWO_HALF + RingPlan.WALL_THICK;
            restamp(level, Bands.TWO_LEN, f.r() - 2, Bands.TWO_Z - half, f.r() + 2, Bands.TWO_Z + half, RingPlan.FLOOR, RingPlan.FLOOR + RingPlan.WALL);
            return;
        }
        int pad = f.radius() + 2;
        restamp(level, Bands.TWO_LEN, f.r() - pad, z - pad, f.r() + pad, z + pad, base - 1, base + 12);
    }

    /** Redraws a whole ring two district (its rails and floor once its desks are cleansed). */
    static void restampDistrictTwo(ServerLevel level, int d) {
        int s = StacksPlan.start(d), half = Bands.TWO_HALF + RingPlan.WALL_THICK;
        restamp(level, Bands.TWO_LEN, s, Bands.TWO_Z - half, s + StacksPlan.DLEN - 1, Bands.TWO_Z + half - 1, LO, HI);
    }

    /** Redraws a ring three feature's footprint (its z is across from the band's middle). */
    static void restampThree(ServerLevel level, RingPlan.Feature f) {
        int z = Bands.THREE_Z + f.z();
        if (f.kind() == RingPlan.Kind.DOOR) {
            int half = Bands.THREE_HALF + RingPlan.WALL_THICK;
            restamp(level, Bands.THREE_LEN, f.r() - 2, Bands.THREE_Z - half, f.r() + 2, Bands.THREE_Z + half, RingPlan.FLOOR, RingPlan.FLOOR + RingPlan.WALL);
            return;
        }
        int pad = f.radius() + 2;
        restamp(level, Bands.THREE_LEN, f.r() - pad, z - pad, f.r() + pad, z + pad, RingPlan.FLOOR - 1, RingPlan.FLOOR + 10);
    }

    /** Redraws a whole ring three district's pages (their ink stills once it's sealed or its racks are cleansed). */
    static void restampDistrictThree(ServerLevel level, int d) {
        int s = ScriptoriumPlan.start(d), half = Bands.THREE_HALF;
        restamp(level, Bands.THREE_LEN, s, Bands.THREE_Z - half, s + ScriptoriumPlan.DLEN - 1, Bands.THREE_Z + half - 1, RingPlan.FLOOR, RingPlan.FLOOR + 1);
    }

    /** Redraws a box of ring three's district d: along l0..l1, across zl0..zl1 (half open, layout coordinates), heights y0..y1. */
    static void restampThreeBox(ServerLevel level, int d, int l0, int zl0, int l1, int zl1, int y0, int y1) {
        int s = ScriptoriumPlan.start(d);
        restamp(level, Bands.THREE_LEN, s + l0, Bands.THREE_Z + zl0, s + l1 - 1, Bands.THREE_Z + zl1 - 1, y0, y1);
    }

    /** Redraws a box of the Heart's chamber (it isn't a loop: no copies either side). */
    static void restampHeart(ServerLevel level, int x0, int z0, int x1, int z1, int y0, int y1) {
        InsideState s = InsideState.of(level.getServer());
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                if (level.hasChunk(cx, cz)) {
                    PASSES.add(new Pass(new Box(Math.max(x0, cx << 4), Math.max(z0, cz << 4), Math.min(x1, (cx << 4) + 15),
                            Math.min(z1, (cz << 4) + 15), y0, y1)));
                } else if (s.pending.add(ChunkPos.asLong(cx, cz))) {
                    s.setDirty();
                }
            }
        }
    }

    /** Ring two's bulkhead layout; 1 closed the gallery arches round its doors (Jams playtest 2026-10-19). */
    static final int STACKS_LAYOUT = 1;

    /** Ring two's bulkheads redrawn once in a world laid out before {@link #STACKS_LAYOUT}. */
    static void stacksLayout(ServerLevel level) {
        InsideState s = InsideState.of(level.getServer());
        if (s.stacksLayout >= STACKS_LAYOUT) return;
        s.stacksLayout = STACKS_LAYOUT;
        s.setDirty();
        int half = Bands.TWO_HALF + RingPlan.WALL_THICK;
        for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
            int x = StacksPlan.start(d);
            restamp(level, x - 1, Bands.TWO_Z - half, x + 3, Bands.TWO_Z + half, RingPlan.FLOOR, level.getMaxBuildHeight() - 1);
        }
    }

    /** Which layout the rings' blocks were laid with (0 the fixed plans; the seeded layouts, G1A-G4A, raise it; 5 ring one's cysts as blisters; 6 floor veins climbing steps). Bump to redraw every band. */
    static final int SEEDED_LAYOUT = 6;

    /**
     * Every band redrawn once in a world laid out before {@link #SEEDED_LAYOUT}: loaded chunks now, the rest marked to be
     * redrawn when they next load (cheap: only marks).
     */
    static void seededLayout(ServerLevel level) {
        InsideState s = InsideState.of(level.getServer());
        if (s.layout >= SEEDED_LAYOUT) return;
        s.layout = SEEDED_LAYOUT;
        s.setDirty();
        for (int d = 0; d < RingPlan.DISTRICTS; d++) restampDistrict(level, d);
        int half = Bands.TWO_HALF + RingPlan.WALL_THICK;
        restamp(level, Bands.TWO_LEN, 0, Bands.TWO_Z - half, Bands.TWO_LEN - 1, Bands.TWO_Z + half - 1, LO, HI);
        half = Bands.THREE_HALF + RingPlan.WALL_THICK;
        restamp(level, Bands.THREE_LEN, 0, Bands.THREE_Z - half, Bands.THREE_LEN - 1, Bands.THREE_Z + half - 1, LO, HI);
        // the Heart's chamber too (its plates and crust wear the blocks redo's looks)
        int hr = Bands.HEART_R + 4;
        restamp(level, Bands.HEART_X - hr, Bands.HEART_Z - hr, Bands.HEART_X + hr, Bands.HEART_Z + hr, LO, RingPlan.FLOOR + Bands.HEART_HIGH);
    }

    /** Redraws a whole district (its crust washing off once its spawners are cleansed). */
    static void restampDistrict(ServerLevel level, int d) {
        int s = RingPlan.start(d), e = RingPlan.start((d + 1) % RingPlan.DISTRICTS);
        int len = Math.floorMod(e - s, RingPlan.LEN);
        restamp(level, s, -RingPlan.HALF - RingPlan.WALL_THICK, s + len - 1, RingPlan.HALF + RingPlan.WALL_THICK - 1, LO, HI);
    }

    /** A chunk that was marked while unloaded has loaded: redraw it. */
    static void loaded(ServerLevel level, ChunkPos cp) {
        InsideState s = InsideState.of(level.getServer());
        if (!s.pending.remove(cp.toLong())) return;
        s.setDirty();
        int hi = Bands.ring(cp.getMiddleBlockZ()) == 4 ? RingPlan.FLOOR + Bands.HEART_HIGH : HI;
        PASSES.add(new Pass(new Box(cp.getMinBlockX(), cp.getMinBlockZ(), cp.getMaxBlockX(), cp.getMaxBlockZ(), LO, hi)));
    }

    static void tick(MinecraftServer server) {
        ServerLevel level = Inside.level(server);
        if (level == null) {
            clear();
            return;
        }
        int budget = BUDGET;
        InsideState s = InsideState.of(server);
        InsidePlan.View view = s.view();
        Set<Block> ours = InsideChunkGenerator.palette();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        while (budget > 0 && !PASSES.isEmpty()) {
            Pass pass = PASSES.peek();
            Box b = pass.box;
            if (!level.hasChunk(b.x0 >> 4, b.z0 >> 4)) {
                // unloaded since: redraw it when it loads
                if (s.pending.add(ChunkPos.asLong(b.x0 >> 4, b.z0 >> 4))) s.setDirty();
                PASSES.poll();
                continue;
            }
            while (budget > 0 && pass.x <= b.x1) {
                int x = pass.x, z = pass.z;
                if (!grafted(s, x, z)) {
                    Fill[] fills = new Fill[b.y1 - b.y0 + 1];
                    int[] tags = new int[fills.length];
                    InsidePlan.fill(x, z, 1, 1, b.y0, b.y1 + 1, view, (bx, by, bz, f, t) -> {
                        fills[by - b.y0] = f;
                        tags[by - b.y0] = t;
                    });
                    for (int i = 0; i < fills.length; i++) {
                        p.set(x, b.y0 + i, z);
                        BlockState want = fills[i] == null ? null : InsideChunkGenerator.state(fills[i], tags[i], x, b.y0 + i, z);
                        BlockState have = level.getBlockState(p);
                        if (want == null) {
                            // only what the plan put there is cleared, never what someone built
                            if (!have.isAir() && ours.contains(have.getBlock())) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                        } else if (have != want) {
                            level.setBlock(p, want, 2);
                        }
                    }
                    budget -= fills.length;
                } else {
                    budget--;
                }
                if (++pass.z > b.z1) {
                    pass.z = b.z0;
                    pass.x++;
                }
            }
            if (pass.x > b.x1) PASSES.poll();
        }
        graftTick(level);
    }

    /** Whether column (x, z) lies in grafted ground (left as the core was; its blocks are the players' to break). */
    static boolean grafted(InsideState s, int x, int z) {
        if (s.grafts.isEmpty() || !graftable(x, z)) return false;
        int r = RingPlan.wrap(x);
        for (InsideState.Graft g : s.grafts) {
            int[] at = g.at();
            int dr = RingPlan.toward(at[0], r), dz = z - at[1];
            if (dr * dr + dz * dz <= (g.radius() + 1) * (g.radius() + 1)) return true;
        }
        return false;
    }

    /** Whether block (x, y, z) may be broken: in grafted ground above the floor's underside, or not the body's at all. */
    static boolean breakable(MinecraftServer server, BlockPos pos) {
        InsideState s = InsideState.of(server);
        if (graftable(pos.getX(), pos.getZ())) for (InsideState.Graft g : s.grafts) {
            int[] at = g.at();
            int dr = RingPlan.toward(at[0], RingPlan.wrap(pos.getX())), dz = pos.getZ() - at[1];
            if (dr * dr + dz * dz <= g.radius() * g.radius() && pos.getY() > RingPlan.FLOOR - g.depth()) return true;
        }
        return !InsidePlan.solid(InsidePlan.at(pos.getX(), pos.getY(), pos.getZ(), s.view()));
    }

    /**
     * Whether taken ground may lie in column (x, z): ring one's plain floor by its layout, clear of the organs. Only such
     * columns are left to a graft (the obstacles and organs round it go on being redrawn, and stay unbreakable).
     */
    static boolean graftable(int x, int z) {
        return Math.abs(z + 0.5) < RingPlan.HALF && FleshPlan.ground(x, z) == Ground.FLOOR
                && RingPlan.at(RingPlan.wrap(x) + 0.5, z + 0.5, 1.5) == null;
    }

    // ---- grafting ---------------------------------------------------------------------------------------------------

    /**
     * Grafts taken core {@code core} (kept by Act 1's taking, {@code surface} its old ground level) into the next slot,
     * a slice a tick, its old surface level with the floor. Returns the slot's {r, z}, or null if it can't be (no kept
     * blocks, or every slot taken: then it's not grafted, and boarders land on the slot it would have had).
     */
    static int[] graft(ServerLevel level, int core, int surface) {
        MinecraftServer server = level.getServer();
        InsideState s = InsideState.of(server);
        java.util.List<int[]> slots = RingPlan.graftSlots();
        if (s.grafted.contains(core)) {
            for (InsideState.Graft g : s.grafts) if (g.core() == core) return g.at();
        }
        if (s.nextSlot() >= slots.size()) return null;
        TakenGround.Snapshot g = TakenGround.load(server, core);
        if (g == null || g.size() == 0) return null;
        int slot = s.nextSlot();
        int[] at = slots.get(slot);
        long sx = 0, sz = 0;
        for (int i = 0; i < g.size(); i++) {
            sx += g.dx(i);
            sz += g.dz(i);
        }
        int cx = (int) (sx / g.size()), cz = (int) (sz / g.size());
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        Map<Long, Boolean> open = new HashMap<>();
        InsidePlan.View view = s.view();
        int radius = 0, depth = 0;
        for (int i = 0; i < g.size(); i++) {
            int ox = g.dx(i) - cx, oz = g.dz(i) - cz, oy = g.y0() + g.dy(i) - surface;
            if (ox * ox + oz * oz > GRAFT_R * GRAFT_R || oy < -(RingPlan.FLOOR - InsidePlan.BASE - 1)) continue;
            int x = at[0] + ox, z = at[1] + oz;
            // only onto open floor, never over the district's organs or into its walls
            boolean free = open.computeIfAbsent(((long) x << 32) ^ (z & 0xFFFFFFFFL), k -> openFloor(view, x, z));
            if (!free) continue;
            BlockState b = g.state(i);
            if (b.isAir()) continue;
            blocks.put(new BlockPos(x, RingPlan.FLOOR + oy, z), b);
            radius = Math.max(radius, (int) Math.ceil(Math.hypot(ox, oz)));
            depth = Math.max(depth, -oy);
        }
        if (blocks.isEmpty()) return null;
        s.grafts.add(new InsideState.Graft(slot, core, radius, depth + 1));
        s.grafted.add(core);
        s.setDirty();
        SETTING.add(new Setting(new ArrayDeque<>(blocks.entrySet())));
        return at;
    }

    private static boolean openFloor(InsidePlan.View view, int x, int z) {
        // only onto the layout's plain floor: never over an obstacle (a crust wall, a cyst, a pit, a canal, a gate)
        if (!graftable(x, z)) return false;
        Fill f = InsidePlan.at(x, InsidePlan.top(x, z), z, view);
        return f == Fill.TISSUE || f == Fill.CRUST || f == Fill.VEIN;
    }

    private static void graftTick(ServerLevel level) {
        int budget = GRAFT_BUDGET;
        while (budget > 0 && !SETTING.isEmpty()) {
            Setting st = SETTING.peek();
            while (budget-- > 0 && !st.blocks().isEmpty()) {
                Map.Entry<BlockPos, BlockState> e = st.blocks().poll();
                level.setBlock(e.getKey(), e.getValue(), 2 | 16);
            }
            if (st.blocks().isEmpty()) SETTING.poll();
        }
    }

    /** Sets down all the ground still being grafted, now (someone is about to land on it). */
    static void finishGrafts(ServerLevel level) {
        while (!SETTING.isEmpty()) {
            Setting st = SETTING.poll();
            for (Map.Entry<BlockPos, BlockState> e : st.blocks()) level.setBlock(e.getKey(), e.getValue(), 2 | 16);
        }
    }
}
