package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Generator warps (strange side, GW0-GW8): small operators that bend how an Off-Plan piece samples its level's plan.
 * A piece carries at most one <b>space</b> warp (where each block is read from) and one <b>tile</b> warp (what is read
 * there). Both are pure and seeded, so every chunk of a piece agrees with every other.
 *
 * <ul>
 *   <li>{@link Kind#SCALE_UP} / {@link Kind#SCALE_DOWN} (GW3): the plan read at half or twice the step, around the
 *       piece's middle; floors stay one block thick, rooms above them grow or squash.</li>
 *   <li>{@link Kind#STRETCH} (GW4): one axis read three to five times slower, so rooms and corridors run on and on.</li>
 *   <li>{@link Kind#MEANDER} (GW5): each column read from a spot nudged by a slow noise field, so walls step and wander.</li>
 *   <li>{@link Kind#MIRROR} (GW8): the far half of the piece is the near half reflected, met with no wall.</li>
 *   <li>{@link Kind#FLIP} (OP2c, the Upside down mutation): the ground storey built ceiling-down, lamps shining up
 *       out of the ceiling tiles underfoot, carpet overhead, doors hung upside down; its doorways stay where you walk.</li>
 *   <li>{@link Kind#SPLICE} (GW1): a second level's columns mixed in by a noise mask.</li>
 *   <li>{@link Kind#MATERIALS} (GW2): the piece's floors, walls and ceilings redone in another level's materials.</li>
 *   <li>{@link Kind#INTERLEAVE} (GW6): its ground storey from its own level, every storey above from another.</li>
 * </ul>
 *
 * <p>{@link Kind#UNFINISHED} (OP1, B20 on) goes over the rest: bare concrete walls that stop at a chalk height or
 * never got built, floors of screed with setting-out lines every eight blocks, ceilings missing in patches.
 *
 * <p><b>What survives a warp.</b> Plain blocks (floor, wall, ceiling, shelving, lamps set in a ceiling) read fine
 * however they are sampled. Anything made of several blocks, or that faces a way (doors, stairs, cars, beds,
 * furniture), is kept only where the warp is a plain shift round it; anywhere else it becomes air. So a doorway warped
 * out of shape is a hole, never half a door.
 *
 * <p><b>Staying connected.</b> The piece's border ring is drawn unwarped, so its doorways are where the seam halls
 * expect them, and from each ground-storey doorway a passage is cut inward until it meets open floor ({@link #carved}).
 */
public final class Warps {
    private Warps() {}

    public enum Kind {
        SCALE_UP(true), SCALE_DOWN(true), STRETCH(true), MEANDER(true), MIRROR(true), FLIP(true),
        SPLICE(false), MATERIALS(false), INTERLEAVE(false),
        /** OP1's Unfinished stratum: laid over whatever else the piece has (not a family of its own). */
        UNFINISHED(false),
        // ---- GW9-GW13, Redacted pieces (version 3 slots): one at most, laid over the rest ----
        /** GW9: tiles gone, and shafts through every storey onto a puddle on the ground storey's black floor. */
        ERODED(false),
        /** GW10: the Abyss leaking up: water over the ground storey's floor, its furniture sunk, air bladders under the ceiling. */
        TIDE(false),
        /** GW11: a cleared room round a table holding the whole floor as a model ({@link OffPlanLevel} draws the model). */
        RECURSION(false),
        /** GW12: no ceiling: a grass floor, one oak, office walls standing open to a low painted sky. */
        OUTSIDE(false),
        /** GW13: a Plenum Main misfiled through the piece, running wall to wall overhead. */
        GRAFT(false);

        /** Whether it moves where blocks are read from (a space warp), rather than what is read (a tile warp). */
        public final boolean space;

        Kind(boolean space) {
            this.space = space;
        }

        /** Whether it goes over the piece's other warps (Unfinished, GW9-GW13) rather than being one of them. */
        public boolean overlay() {
            return compareTo(UNFINISHED) >= 0;
        }

        /** GW9-GW13. */
        public boolean odd() {
            return compareTo(ERODED) >= 0;
        }
    }

    /**
     * One warp on a piece: its kind, the other level it reads (splice, materials, interleave) with that level's region
     * and epoch, an axis (0 x, 1 z) and factor (stretch), and a seed for its noise.
     */
    public record Warp(Kind kind, String other, int rx, int rz, int epoch, int axis, int factor, long seed) {
        public String describe() {
            return switch (kind) {
                case SPLICE, MATERIALS, INTERLEAVE -> kind.name().toLowerCase() + ":" + other;
                case STRETCH -> "stretch" + (axis == 0 ? "x" : "z") + factor;
                case MIRROR -> "mirror" + (axis == 0 ? "x" : "z");
                default -> kind.name().toLowerCase();
            };
        }
    }

    /** The odd overlays a Redacted piece can carry (GW9-GW13). */
    public static final List<Kind> ODD = List.of(Kind.ERODED, Kind.TIDE, Kind.RECURSION, Kind.OUTSIDE, Kind.GRAFT);
    /** GW11: the floor model's side (each piece three cells, the seams one), and the cleared room round its table. */
    public static final int MODEL = OffPlanLevel.SIDE * 4 + 1, MODEL_ROOM = MODEL + 4;
    /** GW9: how much of an eroded piece is shafts, and how much more has tiles gone. */
    static final double SHAFT = 0.68, CRUMBLE = 0.52;

    /** Most passages cut in from a doorway. */
    public static final int CARVE = 14;
    /** Meander reach and wavelength; splice mask wavelength. */
    static final int MEANDER_REACH = 3, MEANDER_WAVE = 18, SPLICE_WAVE = 14;

    /** Rolls a piece's warps: one or two, never two of the same family. {@code own} is its level; others come from {@code pool}. */
    public static List<Warp> roll(SeededRandom r, String own, List<String> pool) {
        List<Warp> out = new ArrayList<>();
        boolean two = r.chance(0.4);
        boolean spaceFirst = r.chance(0.6);
        for (int i = 0; i < (two ? 2 : 1); i++) {
            boolean space = (i == 0) == spaceFirst;
            out.add(space ? rollSpace(r) : rollTile(r, own, pool));
        }
        return List.copyOf(out);
    }

    static Warp rollSpace(SeededRandom r) {
        Kind[] ks = {Kind.SCALE_UP, Kind.SCALE_DOWN, Kind.STRETCH, Kind.MEANDER, Kind.MIRROR};
        // FLIP is the Upside down mutation's, not a Misfiled roll.
        Kind k = ks[r.nextInt(ks.length)];
        return new Warp(k, "", 0, 0, 0, r.nextInt(2), 3 + r.nextInt(3), r.nextLong());
    }

    static Warp rollTile(SeededRandom r, String own, List<String> pool) {
        Kind[] ks = {Kind.SPLICE, Kind.MATERIALS, Kind.INTERLEAVE};
        Kind k = ks[r.nextInt(ks.length)];
        List<String> others = new ArrayList<>(pool);
        others.remove(own);
        String other = others.get(r.nextInt(others.size()));
        return new Warp(k, other, 2000 + r.nextInt(4000), 2000 + r.nextInt(4000), Epochs.MODERN | (1 + r.nextInt(1 << 20)), 0, 0, r.nextLong());
    }

    // ---- the piece ------------------------------------------------------------------------------------

    /**
     * A warped piece: its own plan read at region (rx, rz) and epoch, drawn into a window {@code size} blocks square of a
     * level {@code height} tall. Local coordinates run from the window's corner; y from the seam floor.
     */
    public static final class Piece {
        final LevelPlan plan;
        final int rx, rz, epoch, drop, size, height;
        final Warp space, tile, unfinished, odd;
        final Function<String, LevelPlan> plans;

        public Piece(LevelPlan plan, int rx, int rz, int epoch, int drop, int size, int height, List<Warp> warps,
                     Function<String, LevelPlan> plans) {
            this.plan = plan;
            this.rx = rx;
            this.rz = rz;
            this.epoch = epoch;
            this.drop = drop;
            this.size = size;
            this.height = height;
            Warp s = null, t = null, u = null, o = null;
            for (Warp w : warps) {
                if (w.kind() == Kind.UNFINISHED) u = w;
                else if (w.kind().odd()) o = w;
                else if (w.kind().space) s = w;
                else t = w;
            }
            this.space = s;
            this.tile = t;
            this.unfinished = u;
            this.odd = o;
            this.plans = plans;
        }

        // ---- space ----

        /** Local column (lx, lz) to the local column of the plan it reads ({x, z}; may run past the window). */
        int[] map(int lx, int lz) {
            if (space == null) return new int[] {lx, lz};
            int c = size / 2;
            return switch (space.kind()) {
                case SCALE_UP -> new int[] {c + Math.floorDiv(lx - c, 2), c + Math.floorDiv(lz - c, 2)};
                case SCALE_DOWN -> new int[] {c + (lx - c) * 2, c + (lz - c) * 2};
                case STRETCH -> space.axis() == 0 ? new int[] {c + Math.floorDiv(lx - c, space.factor()), lz}
                        : new int[] {lx, c + Math.floorDiv(lz - c, space.factor())};
                case MEANDER -> new int[] {lx + nudge(space.seed(), lx, lz), lz + nudge(space.seed() ^ 0x5bd1e995L, lx, lz)};
                case MIRROR -> space.axis() == 0 ? new int[] {lx < c ? lx : size - 1 - lx, lz} : new int[] {lx, lz < c ? lz : size - 1 - lz};
                default -> new int[] {lx, lz};
            };
        }

        /** Local y to the y it reads. */
        int mapY(int y) {
            if (space != null && space.kind() == Kind.FLIP) {
                int top = storey(plan.id()) - 1;
                return y <= top ? top - y : y;
            }
            if (space == null || y <= 0) return y;
            return switch (space.kind()) {
                case SCALE_UP -> 1 + (y - 1) / 2;
                case SCALE_DOWN -> 1 + (y - 1) * 2;
                default -> y;
            };
        }

        /** Whether the warp is a plain shift round (lx, y, lz): its neighbours read the neighbours of what it reads. */
        boolean shifted(int lx, int y, int lz) {
            if (space == null) return true;
            int[] m = map(lx, lz);
            int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] s : steps) {
                int[] n = map(lx + s[0], lz + s[1]);
                if (n[0] - m[0] != s[0] || n[1] - m[1] != s[1]) return false;
            }
            int my = mapY(y);
            return mapY(y + 1) - my == 1 && (y == 0 || my - mapY(y - 1) == 1);
        }

        // ---- reading ----

        /** A box of the plan read whole: world-x/z {@code x0..x0+w-1}, {@code z0..}, all y. */
        static final class Box {
            final int x0, z0, w, d, h;
            final int[] tiles;

            Box(LevelPlan plan, int x0, int z0, int w, int d, int epoch) {
                this.x0 = x0;
                this.z0 = z0;
                this.w = w;
                this.d = d;
                this.h = plan.height();
                this.tiles = new int[w * d * h];
                java.util.Arrays.fill(tiles, Tile.FILLER);
                plan.fill(x0, z0, w, d, (a, b) -> epoch, (x, y, z, t) -> {
                    int i = x - x0, k = z - z0;
                    if (i >= 0 && i < w && k >= 0 && k < d && y >= 0 && y < h) tiles[(i * d + k) * h + y] = t;
                });
            }

            int at(int x, int y, int z) {
                int i = x - x0, k = z - z0;
                if (i < 0 || i >= w || k < 0 || k >= d || y < 0 || y >= h) return Tile.FILLER;
                return tiles[(i * d + k) * h + y];
            }
        }

        /**
         * Draws local columns {@code lx0..lx1-1} x {@code lz0..lz1-1} (clipped to the window), every y, warped, ring and
         * passages included, into {@code out} (local coordinates).
         */
        public void draw(int lx0, int lz0, int lx1, int lz1, LevelPlan.Out out) {
            lx0 = Math.max(0, lx0);
            lz0 = Math.max(0, lz0);
            lx1 = Math.min(size, lx1);
            lz1 = Math.min(size, lz1);
            if (lx0 >= lx1 || lz0 >= lz1) return;
            int[][] warped = warped(lx0, lz0, lx1, lz1, height);
            int w = lx1 - lx0, d = lz1 - lz0;
            // The ring, unwarped.
            boolean ring = lx0 == 0 || lz0 == 0 || lx1 == size || lz1 == size;
            Box id = ring ? box(plan, rx, rz, lx0, lz0, lx1, lz1, epoch) : null;
            BitSet cut = carved();
            for (int i = 0; i < w; i++) {
                for (int k = 0; k < d; k++) {
                    int lx = lx0 + i, lz = lz0 + k;
                    boolean edge = lx == 0 || lz == 0 || lx == size - 1 || lz == size - 1;
                    int[] col = warped[i * d + k];
                    for (int y = 0; y < height; y++) {
                        int t;
                        if (edge) t = id.at(rx * plan.span() + lx, y + drop, rz * plan.span() + lz);
                        else t = col[y];
                        out.set(lx, y, lz, t);
                    }
                    if (!edge && cut.get(lx * size + lz)) {
                        if (!solidFloor(col[0])) out.set(lx, 0, lz, OffPlanLevel.looks(plan.id()).floor());
                        for (int y = 1; y <= 3; y++) out.set(lx, y, lz, Tile.AIR);
                    }
                }
            }
        }

        /** Warped columns (before the ring and passages), {@code [i * d + k][y]}. */
        int[][] warped(int lx0, int lz0, int lx1, int lz1, int ys) {
            int w = lx1 - lx0, d = lz1 - lz0;
            int[][] src = new int[w * d][];
            int ax = Integer.MAX_VALUE, az = Integer.MAX_VALUE, bx = Integer.MIN_VALUE, bz = Integer.MIN_VALUE;
            for (int i = 0; i < w; i++) {
                for (int k = 0; k < d; k++) {
                    int[] m = map(lx0 + i, lz0 + k);
                    src[i * d + k] = m;
                    ax = Math.min(ax, m[0]);
                    az = Math.min(az, m[1]);
                    bx = Math.max(bx, m[0]);
                    bz = Math.max(bz, m[1]);
                }
            }
            // One block of margin: splice edges look at their neighbours.
            Box base = box(plan, rx, rz, ax - 1, az - 1, bx + 2, bz + 2, epoch);
            Box other = null;
            LevelPlan op = null;
            int oDrop = 0;
            if (tile != null && tile.kind() != Kind.MATERIALS) {
                op = plans.apply(tile.other());
                oDrop = OffPlanLevel.drop(tile.other());
                other = box(op, tile.rx(), tile.rz(), ax - 1, az - 1, bx + 2, bz + 2, tile.epoch());
            }
            int[][] out = new int[w * d][ys];
            int floor = OffPlanLevel.looks(plan.id()).floor();
            int span = plan.span();
            for (int i = 0; i < w; i++) {
                for (int k = 0; k < d; k++) {
                    int lx = lx0 + i, lz = lz0 + k;
                    int[] m = src[i * d + k];
                    for (int y = 0; y < ys; y++) {
                        int sy = mapY(y);
                        int t = read(base, other, op, oDrop, span, m[0], sy, m[1]);
                        if (flipped(y)) {
                            t = flip(t);
                            // Its doorways stay at your feet: open here unflipped, open here flipped.
                            if ((y == 1 || y == 2) && Tile.open(read(base, other, op, oDrop, span, m[0], y, m[1]))) {
                                if (!Tile.open(t)) t = Tile.AIR;
                            }
                        } else if (!plain(t) && !shifted(lx, y, lz)) t = Tile.AIR;
                        // The ground storey's floor is the bottom of the world: never a hole in it.
                        if (y == 0 && Tile.open(t)) t = floor;
                        out[i * d + k][y] = t;
                    }
                    if (unfinished != null) unfinish(out[i * d + k], lx, lz);
                    if (odd != null) odd(out[i * d + k], lx, lz);
                }
            }
            return out;
        }

        /** Strips a warped column back to the build (OP1 Unfinished). Only ever opens things up, never walls a doorway. */
        void unfinish(int[] col, int lx, int lz) {
            long seed = unfinished.seed();
            int storey = storey(plan.id());
            double wallNoise = noise(seed, lx, lz, 9), roofNoise = noise(seed ^ 0x2545f4914f6cdd1dL, lx, lz, 7);
            // Some of it got finished: the level's own floor and full walls there.
            boolean screed = noise(seed ^ 0x9e3779b97f4a7c15L, lx, lz, 16) < 0.55;
            // Where a wall stops: a chalk height on the storey, or nowhere (never built).
            int top = wallNoise < 0.3 ? 0 : wallNoise < 0.5 ? 1 + (int) ((wallNoise - 0.3) * 15) : storey;
            for (int y = 0; y < col.length; y++) {
                int t = col[y];
                if (Tile.open(t) || Tile.kind(t) == Tile.FILLER || !plain(t)) continue;
                boolean openAbove = y + 1 < col.length && Tile.open(col[y + 1]);
                boolean openBelow = y > 0 && Tile.open(col[y - 1]);
                if (y == 0 || openAbove && !openBelow) {
                    if (!screed) continue;
                    int mark = Math.floorMod(lz, 8) == 0 ? Tile.MARK_LINE_X : Math.floorMod(lx, 8) == 0 ? Tile.MARK_LINE_Z : Tile.MARK_NONE;
                    col[y] = Tile.of(Tile.PARKADE_FLOOR, mark);
                } else if (openBelow && !openAbove) {
                    col[y] = roofNoise < 0.3 ? Tile.AIR : Tile.CONCRETE;
                } else {
                    int ly = Math.floorMod(y, storey);
                    if (ly >= 1 && ly > top && ly < storey - 1) col[y] = Tile.AIR;
                    else if (screed || top < storey) col[y] = Tile.CONCRETE;
                }
            }
        }

        /** GW9-GW13 over a warped column (after Unfinished). The ground storey's floor is never opened. */
        void odd(int[] col, int lx, int lz) {
            long seed = odd.seed();
            int storey = storey(plan.id()), top = col.length - 1, c = size / 2;
            switch (odd.kind()) {
                case ERODED -> {
                    double e = noise(seed, lx, lz, 7);
                    if (e > SHAFT) {
                        // A shaft through every storey, onto a puddle over the nothing.
                        for (int y = 1; y < top; y++) col[y] = Tile.AIR;
                        col[0] = Tile.REDACTED;
                        col[1] = Tile.of(Tile.WATER, 0);
                    } else if (e > CRUMBLE) {
                        for (int y = 1; y < top; y++)
                            if (!Tile.open(col[y]) && plain(col[y]) && hash(seed, lx, y, lz) < 0.35) col[y] = Tile.AIR;
                    }
                }
                case TIDE -> {
                    int level = 1 + (int) ((seed >>> 7) & 3) % 3;
                    if (hash(seed ^ 0x51L, lx, 0, lz) < 0.12) col[0] = Tile.of(Tile.SILT, 0);
                    for (int y = 1; y <= level && y < top; y++) {
                        int t = col[y];
                        if (Tile.kind(t) == Tile.AIR) col[y] = Tile.of(Tile.WATER, 0);
                        else if (Tile.kind(t) != Tile.WATER && (Tile.open(t) || !plain(t))) col[y] = Tile.sunk(t);
                    }
                    int under = storey - 2;
                    if (under > level && Tile.kind(col[under]) == Tile.AIR && !Tile.open(col[storey - 1]) && hash(seed ^ 0xb1L, lx, 0, lz) < 0.03)
                        col[under] = Tile.of(Tile.AIR_BLADDER, 0);
                }
                case RECURSION -> {
                    int r = MODEL_ROOM / 2, m = MODEL / 2;
                    if (Math.abs(lx - c) > r || Math.abs(lz - c) > r) return;
                    if (Tile.open(col[0])) col[0] = OffPlanLevel.looks(plan.id()).floor();
                    for (int y = 1; y < storey - 1 && y < top; y++) col[y] = Tile.AIR;
                    // The table: knee high; OffPlanLevel lays the floor's model on it.
                    if (Math.abs(lx - c) <= m && Math.abs(lz - c) <= m) col[1] = Tile.CONCRETE;
                }
                case OUTSIDE -> {
                    col[0] = Tile.GRASS;
                    int dx = lx - c, dz = lz - c;
                    double r = Math.sqrt(dx * dx + dz * dz) / Math.max(1, c);
                    // A low dome, pale lights set in it.
                    int sky = Math.min(top, storey + 3 + (int) Math.round(6 * Math.max(0, 1 - r * r)));
                    for (int y = storey - 1; y < top; y++) col[y] = y < sky ? Tile.AIR : Tile.FILLER;
                    col[sky] = Math.floorMod(lx, 4) == 0 && Math.floorMod(lz, 4) == 0 ? Tile.SKY_LIGHT : Tile.SKY;
                    // One oak in a clearing.
                    int ax = Math.abs(dx), az = Math.abs(dz);
                    if (ax <= 3 && az <= 3) for (int y = 1; y < storey - 1; y++) col[y] = Tile.AIR;
                    if (dx == 0 && dz == 0) for (int y = 1; y <= 5 && y < sky; y++) col[y] = Tile.LOG;
                    else if (ax <= 2 && az <= 2)
                        for (int y = 4; y <= 6 && y < sky; y++) if (y < 6 || ax + az <= 2) col[y] = Tile.LEAVES;
                }
                case GRAFT -> {
                    int u = (odd.axis() == 0 ? lz : lx) - c, v = odd.axis() == 0 ? lx : lz;
                    for (int y = storey - 3; y <= storey + 3 && y < top; y++) {
                        if (y < 3) continue; // never down into head height
                        double dist = Math.hypot(u, y - storey);
                        if (dist <= 2.6) col[y] = Math.floorMod(v, 8) == 0 ? Tile.MAIN_BAND : Tile.MAIN;
                    }
                }
                default -> {}
            }
        }

        /** Whether y is in the flipped ground storey. */
        boolean flipped(int y) {
            return space != null && space.kind() == Kind.FLIP && y < storey(plan.id());
        }

        /** What the tile warp makes of local plan column (sx, sz) at y. */
        int read(Box base, Box other, LevelPlan op, int oDrop, int span, int sx, int sy, int sz) {
            int wx = rx * span + sx, wz = rz * span + sz;
            if (tile == null) return base.at(wx, sy + drop, wz);
            int ospan = op == null ? span : op.span();
            int ox = tile.rx() * ospan + sx, oz = tile.rz() * ospan + sz;
            switch (tile.kind()) {
                case SPLICE -> {
                    boolean b = mask(tile.seed(), sx, sz);
                    int t = b ? other.at(ox, sy + oDrop, oz) : base.at(wx, sy + drop, wz);
                    boolean seam = mask(tile.seed(), sx + 1, sz) != b || mask(tile.seed(), sx - 1, sz) != b
                            || mask(tile.seed(), sx, sz + 1) != b || mask(tile.seed(), sx, sz - 1) != b;
                    return seam && !plain(t) ? Tile.AIR : t;
                }
                case INTERLEAVE -> {
                    int split = storey(plan.id());
                    if (sy < split) {
                        int t = base.at(wx, sy + drop, wz);
                        return sy >= split - 1 && !plain(t) ? Tile.AIR : t;
                    }
                    int t = other.at(ox, sy - split + storey(tile.other()) + oDrop, oz);
                    return sy <= split && !plain(t) ? Tile.AIR : t;
                }
                case MATERIALS -> {
                    int t = base.at(wx, sy + drop, wz);
                    if (!structural(plan.id(), t)) return t;
                    OffPlanLevel.Looks to = OffPlanLevel.looks(tile.other());
                    if (Tile.open(base.at(wx, sy + drop + 1, wz))) return to.floor();
                    if (sy > 0 && Tile.open(base.at(wx, sy + drop - 1, wz))) return to.ceiling();
                    return to.wall();
                }
                default -> {
                    return base.at(wx, sy + drop, wz);
                }
            }
        }

        /** A box of local plan columns {@code lx0..lx1-1} read from a plan's region. */
        static Box box(LevelPlan p, int rx, int rz, int lx0, int lz0, int lx1, int lz1, int epoch) {
            int span = p.span();
            return new Box(p, rx * span + lx0, rz * span + lz0, lx1 - lx0, lz1 - lz0, epoch);
        }

        // ---- passages ----

        private BitSet carved;

        /**
         * The columns cut open (local {@code x * size + z}): from each ground-storey doorway in the ring, straight in,
         * until feet and head are clear in the warped piece or {@link #CARVE} blocks are cut.
         */
        public synchronized BitSet carved() {
            if (carved != null) return carved;
            BitSet cut = new BitSet(size * size);
            if (space == null && tile == null && unfinished == null && odd == null) return carved = cut;
            int[][] ground = warped(0, 0, size, size, height); // whole columns: unfinish reads the block above
            Box id = box(plan, rx, rz, 0, 0, size, size, epoch);
            int span = plan.span();
            for (int e = 0; e < size; e++) {
                int[][] starts = {{e, 0, 0, 1}, {e, size - 1, 0, -1}, {0, e, 1, 0}, {size - 1, e, -1, 0}};
                for (int[] s : starts) {
                    int x = s[0], z = s[1];
                    int wx = rx * span + x, wz = rz * span + z;
                    if (!Tile.open(id.at(wx, 1 + drop, wz)) || !Tile.open(id.at(wx, 2 + drop, wz))) continue;
                    for (int n = 1; n <= CARVE; n++) {
                        int cx = x + s[2] * n, cz = z + s[3] * n;
                        if (cx <= 0 || cz <= 0 || cx >= size - 1 || cz >= size - 1) break;
                        int[] col = ground[cx * size + cz];
                        if (Tile.open(col[1]) && Tile.open(col[2]) && solidFloor(col[0])) break;
                        cut.set(cx * size + cz);
                    }
                }
            }
            return carved = cut;
        }
    }

    // ---- rules ---------------------------------------------------------------------------------------------

    /** A tile hung the other way up, or air if it has no way to hang (furniture falls out of a flipped room). */
    public static int flip(int code) {
        int k = Tile.kind(code), v = Tile.variant(code);
        switch (k) {
            case Tile.BASEBOARD: return Tile.of(Tile.CROWN, v);
            case Tile.CROWN: return Tile.of(Tile.BASEBOARD, v);
            case Tile.STAIR: return Tile.of(Tile.STAIR_TOP, v);
            case Tile.STAIR_TOP: return Tile.of(Tile.STAIR, v);
            case Tile.POOL_STAIR: return Tile.of(k, v ^ 4);
            case Tile.DOOR_LOWER, Tile.DOOR_UPPER: return Tile.of(k, v ^ 32);
            case Tile.LIGHT, Tile.LIGHT_FLICKER, Tile.LIGHT_DEAD: {
                int f = v & 7;
                return f == Tile.DOWN ? Tile.of(k, (v & ~7) | Tile.UP) : f == Tile.UP ? Tile.of(k, (v & ~7) | Tile.DOWN) : code;
            }
            default: return plain(code) ? code : Tile.AIR;
        }
    }

    /** Whether a tile reads the same however it is sampled: one block, no facing that matters, nothing it joins. */
    public static boolean plain(int code) {
        int k = Tile.kind(code);
        if (k == Tile.LIGHT || k == Tile.LIGHT_FLICKER || k == Tile.LIGHT_DEAD) return (Tile.variant(code) & 7) == Tile.DOWN;
        return PLAIN.contains(k);
    }

    static final Set<Integer> PLAIN = Set.of(Tile.AIR, Tile.CARPET, Tile.CEILING, Tile.FILLER, Tile.WALL, Tile.BASEBOARD, Tile.CROWN,
            Tile.WATER, Tile.CONCRETE, Tile.PARKADE_FLOOR, Tile.PILLAR, Tile.BRICK, Tile.BOILER_FLOOR, Tile.GRATE, Tile.POOL_TILE,
            Tile.POOL_LIGHT, Tile.SODIUM_LAMP, Tile.MALL_TILE, Tile.MALL_WALL, Tile.MALL_LIGHT, Tile.PLANTER, Tile.DEAD_PLANT,
            Tile.HOTEL_CARPET, Tile.HOTEL_WALL, Tile.HOTEL_CEILING, Tile.CHANDELIER, Tile.LINOLEUM, Tile.SCHOOL_WALL, Tile.GYM_FLOOR,
            Tile.BOOKSHELF, Tile.LIBRARY_FLOOR, Tile.LIBRARY_WALL, Tile.PENDANT, Tile.CHAIN, Tile.STOREFRONT);

    /** Whether you can stand on it. */
    static boolean solidFloor(int code) {
        return !Tile.open(code);
    }

    /** A level's floor, wall and ceiling kinds: what {@link Kind#MATERIALS} redoes. */
    static boolean structural(String level, int code) {
        int k = Tile.kind(code);
        return switch (level) {
            case "parkade" -> k == Tile.PARKADE_FLOOR || k == Tile.CONCRETE;
            case "boiler_rooms" -> k == Tile.BOILER_FLOOR || k == Tile.BRICK || k == Tile.CONCRETE;
            case "pool_rooms" -> k == Tile.POOL_TILE;
            case "mall" -> k == Tile.MALL_TILE || k == Tile.MALL_WALL || k == Tile.CEILING;
            case "hotel" -> k == Tile.HOTEL_CARPET || k == Tile.HOTEL_WALL || k == Tile.HOTEL_CEILING;
            case "school" -> k == Tile.LINOLEUM || k == Tile.SCHOOL_WALL || k == Tile.CEILING;
            case "library" -> k == Tile.LIBRARY_FLOOR || k == Tile.LIBRARY_WALL || k == Tile.CEILING;
            default -> k == Tile.CARPET || k == Tile.WALL || k == Tile.BASEBOARD || k == Tile.CROWN || k == Tile.CEILING;
        };
    }

    /** A level's storey height (floor block to the next floor block). */
    static int storey(String level) {
        return switch (level) {
            case "parkade" -> ParkadeLevel.STOREY;
            case "boiler_rooms" -> BoilerLevel.STOREY;
            case "pool_rooms" -> PoolLevel.STOREY;
            case "mall" -> MallLevel.STOREY;
            case "hotel" -> HotelLevel.STOREY;
            case "school" -> SchoolLevel.STOREY;
            case "library" -> LibraryLevel.STOREY;
            default -> BackroomsLayout.STOREY;
        };
    }

    // ---- noise ---------------------------------------------------------------------------------------------

    /** Smooth value noise, 0 to 1, at wavelength {@code wave}. */
    static double noise(long seed, int x, int z, int wave) {
        int gx = Math.floorDiv(x, wave), gz = Math.floorDiv(z, wave);
        double fx = (x - gx * (double) wave) / wave, fz = (z - gz * (double) wave) / wave;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = corner(seed, gx, gz), b = corner(seed, gx + 1, gz), c = corner(seed, gx, gz + 1), d = corner(seed, gx + 1, gz + 1);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fz;
    }

    static double corner(long seed, int x, int z) {
        return (Seeds.mix(Seeds.combine(seed, Seeds.combine(x, z))) >>> 11) * 0x1.0p-53;
    }

    static int nudge(long seed, int x, int z) {
        return (int) Math.round((noise(seed, x, z, MEANDER_WAVE) * 2 - 1) * MEANDER_REACH);
    }

    /** A per-block hash, 0 to 1. */
    static double hash(long seed, int x, int y, int z) {
        return (Seeds.mix(Seeds.combine(Seeds.combine(seed, y), Seeds.combine(x, z))) >>> 11) * 0x1.0p-53;
    }

    /** The splice mask: true where the other level shows. */
    static boolean mask(long seed, int x, int z) {
        return noise(seed, x, z, SPLICE_WAVE) > 0.55;
    }
}
