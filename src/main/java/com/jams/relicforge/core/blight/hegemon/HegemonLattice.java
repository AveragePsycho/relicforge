package com.jams.relicforge.core.blight.hegemon;

import com.jams.relicforge.core.blight.CruciblePlan;
import com.jams.relicforge.core.blight.ThronePlan;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a Hegemon builds in its Crucible (part 3, section 7): lattice extruded from its Looms (or its cores). Hex
 * columns rise from the floor's grid (cover, and things it walks round); ramps and bridges climb to its high cores
 * (the way up to a Drifter's top core); helical ribs spiral up the walls (high ground that comes and goes). It takes
 * each down again top first. Ramps rise half a block a step (lattice comes in half blocks), so they're walked, not
 * jumped, unless the hall runs out of room. Pure: positions are blocks from the Crucible's origin; the rules about
 * players and routes are checked here ({@link #routes}) and by the server as it places each block.
 */
public final class HegemonLattice {
    private HegemonLattice() {}

    /**
     * What a piece is. rf263 (Jams's answer 66C): pieces with a job, each with a lit heart at its {@code top} that
     * brings it down early when it's broken: a PYLON (banks its Beam round cover), a MAST (shields its nearest core),
     * a FOUNDRY (prints a Lancet); and COVER, a ring of posts round a player it answers.
     */
    public enum Kind {
        COLUMN, RAMP, HELIX, BRIDGE, CAGE, WALL, PYLON, MAST, FOUNDRY, COVER;

        /** Whether it has a heart (at its top) that can be broken. */
        public boolean hasHeart() {
            return this == PYLON || this == MAST || this == FOUNDRY;
        }
    }

    /** Pieces it keeps standing at once; past this it takes the oldest down. */
    public static final int MAX_STANDING = 10;
    /** Most columns in a cluster. */
    public static final int CLUSTER = 3;

    /**
     * A piece: its blocks {x, y, z, half} (half: a bottom slab) in build order (bottom up), and {@code top}, the
     * place it leads to (a ramp's landing; a column's top).
     */
    public record Piece(Kind kind, List<int[]> blocks, int[] top) {
        /** Its blocks in the order they come down: top first. */
        public List<int[]> unbuild() {
            List<int[]> out = new ArrayList<>(blocks);
            out.sort(Comparator.comparingInt((int[] b) -> -b[1]));
            return out;
        }
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFF) << 42) | ((long) (y & 0xFFFFF) << 22) | (z & 0x3FFFFF);
    }

    /** Collects blocks without repeats, keeping the hall's rules: inside, off the entry and the conduits, under the ceiling. */
    private static final class Blocks {
        final CruciblePlan.Plan plan;
        final Map<Long, int[]> out = new LinkedHashMap<>();

        Blocks(CruciblePlan.Plan plan) {
            this.plan = plan;
        }

        void add(int x, int y, int z, boolean half) {
            if (plan != null && (!plan.inside(x, z) || plan.entry(x, z) || plan.conduit(x, z, 0) || y < 0 || y >= plan.ceiling(x, z) - 2)) return;
            long k = key(x, y, z);
            int[] was = out.get(k);
            if (was != null) {
                if (!half) was[3] = 0; // a full block wins over a slab
                return;
            }
            out.put(k, new int[]{x, y, z, half ? 1 : 0});
        }

        /** A walking surface {@code s} blocks over the floor at (x, z): a slab on a half, else a full block under it. */
        void surface(int x, double s, int z) {
            int k = (int) Math.floor(s + 1e-6);
            boolean half = s - k > 0.25;
            if (half) add(x, k, z, true);
            else if (k > 0) add(x, k - 1, z, false);
        }

        List<int[]> list() {
            List<int[]> l = new ArrayList<>(out.values());
            l.sort(Comparator.comparingInt((int[] b) -> b[1]));
            return l;
        }
    }

    /** A hex column at (x, z), {@code r} across, {@code height} tall (solid at r 1; a skin at 2 and up). */
    public static Piece column(CruciblePlan.Plan plan, int x, int z, int r, int height) {
        Blocks b = new Blocks(plan);
        addColumn(b, x, z, r, height);
        return new Piece(Kind.COLUMN, b.list(), new int[]{x, height, z});
    }

    private static void addColumn(Blocks b, int x, int z, int r, int height) {
        for (int y = 0; y < height; y++) {
            for (int dx = -r - 1; dx <= r + 1; dx++) {
                for (int dz = -r - 1; dz <= r + 1; dz++) {
                    double h = ThronePlan.hex(dx, dz);
                    if (h > r + 0.5 || (r >= 2 && h < r - 0.5 && y < height - 1)) continue;
                    b.add(x + dx, y, z + dz, false);
                }
            }
        }
    }

    /** Several columns at once (cover). */
    public static Piece cluster(CruciblePlan.Plan plan, List<int[]> at, int r, int height) {
        Blocks b = new Blocks(plan);
        for (int[] c : at) addColumn(b, c[0], c[1], r, height);
        int[] first = at.isEmpty() ? new int[]{0, 0} : at.get(0);
        return new Piece(Kind.COLUMN, b.list(), new int[]{first[0], height, first[1]});
    }

    /**
     * A ramp {@code width} wide from the floor at (x0, z0) along (ux, uz) up to a landing {@code rise} over the floor
     * after {@code steps} steps: half a block a step where it has room, a full block a step (jumped) where it doesn't.
     * Posts hold it up every 6 steps.
     */
    public static Piece ramp(CruciblePlan.Plan plan, double x0, double z0, double ux, double uz, int rise, int steps, int width) {
        Blocks b = new Blocks(plan);
        steps = Math.max(rise, Math.min(steps, rise * 2));
        int halves = Math.min(steps, 2 * (steps - rise)); // half steps first, full steps after
        double vx = -uz, vz = ux;
        double s = 0;
        double lx = x0, lz = z0;
        for (int i = 1; i <= steps; i++) {
            s += i <= halves ? 0.5 : 1;
            double cx = x0 + ux * i, cz = z0 + uz * i;
            lx = cx;
            lz = cz;
            for (int w = 0; w < width; w++) {
                double o = w - (width - 1) / 2.0;
                int x = (int) Math.round(cx + vx * o), z = (int) Math.round(cz + vz * o);
                b.surface(x, s, z);
                if (i % 6 == 0 && (w == 0 || w == width - 1)) for (int y = 0; y < Math.floor(s) - 1; y++) b.add(x, y, z, false);
            }
        }
        // The landing: a pad at the top, a step on.
        int top = (int) Math.round(s);
        for (int dx = -width / 2 - 1; dx <= width / 2 + 1; dx++) {
            for (int dz = -width / 2 - 1; dz <= width / 2 + 1; dz++) {
                b.surface((int) Math.round(lx + ux * 2 + dx), top, (int) Math.round(lz + uz * 2 + dz));
            }
        }
        return new Piece(Kind.RAMP, b.list(), new int[]{(int) Math.round(lx + ux * 2), top, (int) Math.round(lz + uz * 2)});
    }

    /** Where, at angle {@code a} round the middle, the hall's hex distance is {@code d}. */
    private static double[] at(CruciblePlan.Plan plan, double a, double d) {
        double ux = Math.cos(a), uz = Math.sin(a);
        double t = d / ThronePlan.hex(ux, uz);
        return new double[]{plan.cx() + ux * t, plan.cz() + uz * t};
    }

    /**
     * A helical rib up the wall: {@code width} wide against it, from the floor at angle {@code a0} round the middle,
     * turning {@code sign} (1 or -1), half a block up for each block along, until it's {@code rise} up.
     */
    public static Piece helix(CruciblePlan.Plan plan, double a0, int sign, int rise, int width) {
        Blocks b = new Blocks(plan);
        double along = plan.radius() - 1 - width / 2.0;
        int steps = rise * 2;
        double[] last = at(plan, a0, along);
        for (int i = 1; i <= steps; i++) {
            double a = a0 + sign * i / along;
            double s = i * 0.5;
            for (int w = 0; w < width; w++) {
                double[] p = at(plan, a, plan.radius() - 1 - w);
                b.surface((int) Math.round(p[0]), s, (int) Math.round(p[1]));
            }
            last = at(plan, a, along);
        }
        return new Piece(Kind.HELIX, b.list(), new int[]{(int) Math.round(last[0]), rise, (int) Math.round(last[1])});
    }

    /** A flat bridge {@code width} wide at {@code y} (its surface) from (x0, z0) to (x1, z1). */
    public static Piece bridge(CruciblePlan.Plan plan, double x0, double z0, double x1, double z1, int y, int width) {
        Blocks b = new Blocks(plan);
        double len = Math.hypot(x1 - x0, z1 - z0);
        if (len < 1e-6) return new Piece(Kind.BRIDGE, List.of(), new int[]{(int) x1, y, (int) z1});
        double ux = (x1 - x0) / len, uz = (z1 - z0) / len, vx = -uz, vz = ux;
        for (double t = 0; t <= len + 1e-6; t += 0.5) {
            for (int w = 0; w < width; w++) {
                double o = w - (width - 1) / 2.0;
                b.surface((int) Math.round(x0 + ux * t + vx * o), y, (int) Math.round(z0 + uz * t + vz * o));
            }
        }
        return new Piece(Kind.BRIDGE, b.list(), new int[]{(int) Math.round(x1), y, (int) Math.round(z1)});
    }

    /**
     * A cage round (x, y, z): bars every other block on its four sides (you can still slip out between them) and a
     * lattice roof, {@code half} out each way and {@code height} tall.
     */
    public static Piece cage(CruciblePlan.Plan plan, int x, int y, int z, int half, int height) {
        Blocks b = new Blocks(plan);
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                boolean side = Math.abs(dx) == half || Math.abs(dz) == half;
                if (side && Math.floorMod(dx + dz, 2) == 0) for (int dy = 0; dy < height; dy++) b.add(x + dx, y + dy, z + dz, false);
                b.add(x + dx, y + height, z + dz, false);
            }
        }
        return new Piece(Kind.CAGE, b.list(), new int[]{x, y + height + 1, z});
    }

    /** A wall from (x0, z0) to (x1, z1), {@code height} tall, one thick. */
    public static Piece wall(CruciblePlan.Plan plan, int x0, int z0, int x1, int z1, int y, int height) {
        Blocks b = new Blocks(plan);
        double len = Math.max(1, Math.hypot(x1 - x0, z1 - z0));
        for (double t = 0; t <= len + 1e-6; t += 0.5) {
            int x = (int) Math.round(x0 + (x1 - x0) * t / len), z = (int) Math.round(z0 + (z1 - z0) * t / len);
            for (int dy = 0; dy < height; dy++) b.add(x, y + dy, z, false);
        }
        return new Piece(Kind.WALL, b.list(), new int[]{x1, y + height, z1});
    }

    // --- the rules ------------------------------------------------------------------------------------------------

    /** Whether a lattice block stops you walking through (x, z) at floor level: anything at head height, or a full block at the feet. */
    public static boolean blocksFloor(int[] b) {
        return b[1] == 1 || (b[1] == 0 && b[3] == 0);
    }

    /**
     * Whether, with {@code blocked} floor cells (packed by {@link #cell}) shut, there's still a way on foot from the
     * entry to at least one of {@code targets}: it never seals off every route to its cores.
     */
    public static boolean routes(CruciblePlan.Plan plan, Set<Long> blocked, List<int[]> targets) {
        if (targets.isEmpty()) return true;
        Set<Long> want = new HashSet<>();
        for (int[] t : targets) want.add(cell(t[0], t[1]));
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        int[] start = {2, 0};
        queue.add(start);
        seen.add(cell(start[0], start[1]));
        int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            if (want.contains(cell(c[0], c[1]))) return true;
            for (int[] s : steps) {
                int x = c[0] + s[0], z = c[1] + s[1];
                long k = cell(x, z);
                if (seen.contains(k) || blocked.contains(k) || !plan.inside(x, z)) continue;
                seen.add(k);
                queue.add(new int[]{x, z});
            }
        }
        return false;
    }

    public static long cell(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /** Floor cells within {@code r} of (x, z): where you'd stand to fight what's over it. */
    public static List<int[]> around(int x, int z, int r) {
        List<int[]> out = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) if (dx * dx + dz * dz <= r * r) out.add(new int[]{x + dx, z + dz});
        return out;
    }

    // --- what to build next -------------------------------------------------------------------------------------

    /** A core is high when you can't reach it from the floor: its middle this far up or more. */
    public static final double HIGH = Hegemon.REACH + 2;

    /**
     * What it builds next, given its {@code cores} (where they are, from the origin), its {@code body} (the ground
     * under its middle), the room it takes ({@code keepOff}: no column rises in it) and what it has standing. A high
     * core with no way up gets one first (a ramp from the floor, or a rib up the wall and a bridge across where
     * there's no room for a ramp); else columns for cover, or a rib up the wall. Empty: nothing this time.
     */
    public static List<Piece> next(CruciblePlan.Plan plan, SeededRandom rng, List<V3> cores, V3 body, double keepOff, List<Piece> standing) {
        for (V3 c : cores) {
            if (c.y() < HIGH) continue;
            boolean served = false;
            for (Piece p : standing) {
                if ((p.kind() == Kind.RAMP || p.kind() == Kind.BRIDGE) && Math.hypot(p.top()[0] - c.x(), p.top()[2] - c.z()) < 7
                        && Math.abs(p.top()[1] - (c.y() - 3)) < 4) served = true;
            }
            if (!served) return access(plan, rng, c, standing);
        }
        long columns = standing.stream().filter(p -> p.kind() == Kind.COLUMN).count();
        if (columns < 4 && rng.chance(0.6)) {
            List<int[]> grid = new ArrayList<>(plan.grid());
            List<int[]> picked = new ArrayList<>();
            for (int tries = 0; tries < 24 && picked.size() < 2 + rng.nextInt(CLUSTER - 1) && !grid.isEmpty(); tries++) {
                int[] g = grid.remove(rng.nextInt(grid.size()));
                if (Math.hypot(g[0] - body.x(), g[1] - body.z()) < keepOff) continue;
                if (taken(standing, g[0], g[1], 3)) continue;
                if (!picked.isEmpty() && Math.hypot(g[0] - picked.get(0)[0], g[1] - picked.get(0)[1]) > CruciblePlan.GRID * 2.5) continue;
                picked.add(g);
            }
            if (!picked.isEmpty()) return List.of(cluster(plan, picked, 1 + rng.nextInt(2), 4 + rng.nextInt(9)));
        }
        if (rng.chance(0.7)) {
            int rise = Math.min(plan.height() / 2, 6 + rng.nextInt(11));
            return List.of(helix(plan, rng.nextDouble() * Math.PI * 2, rng.chance(0.5) ? 1 : -1, rise, 2));
        }
        return List.of();
    }

    private static boolean taken(List<Piece> standing, int x, int z, int r) {
        for (Piece p : standing) for (int[] b : p.blocks()) if (Math.abs(b[0] - x) <= r && Math.abs(b[2] - z) <= r) return true;
        return false;
    }

    /** A way up to core {@code c}: a ramp in from the wall side to a landing just outside it, or a rib and a bridge. */
    public static List<Piece> access(CruciblePlan.Plan plan, SeededRandom rng, V3 c, List<Piece> standing) {
        int rise = Math.max(2, (int) Math.round(c.y() - 3));
        double ox = c.x() - plan.cx(), oz = c.z() - plan.cz();
        double len = Math.hypot(ox, oz);
        double a = len < 2 ? rng.nextDouble() * Math.PI * 2 : Math.atan2(oz, ox);
        double ux = Math.cos(a), uz = Math.sin(a);
        // The landing sits 3 out from the core; the ramp climbs toward it from further out.
        double lx = c.x() + ux * 3, lz = c.z() + uz * 3;
        int room = 0;
        while (room < rise * 2 + 2 && plan.inside(lx + ux * (room + 3), lz + uz * (room + 3)) && !plan.entry(lx + ux * (room + 3), lz + uz * (room + 3))) room++;
        if (room - 2 >= rise * 1.5) {
            int steps = Math.min(room - 2, rise * 2);
            double sx = lx + ux * (steps + 2), sz = lz + uz * (steps + 2);
            return List.of(ramp(plan, sx, sz, -ux, -uz, rise, steps, 3));
        }
        // No room: a rib up the wall to its height, ending at the core's angle, and a bridge in to it.
        int sign = rng.chance(0.5) ? 1 : -1;
        double along = plan.radius() - 2;
        double a0 = a - sign * rise * 2 / along;
        Piece rib = helix(plan, a0, sign, rise, 2);
        Piece span = bridge(plan, rib.top()[0], rib.top()[2], lx, lz, rise, 3);
        return List.of(rib, span);
    }
}
