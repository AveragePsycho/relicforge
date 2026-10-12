package com.jams.relicforge.core.blight.hegemon;

import com.jams.relicforge.core.blight.CruciblePlan;
import com.jams.relicforge.core.blight.hegemon.HegemonLattice.Kind;
import com.jams.relicforge.core.blight.hegemon.HegemonLattice.Piece;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What a Hegemon builds in its Crucible now (rf263, Jams's answer 66C): every piece has a job, like a Work in
 * miniature, and shows it, and the ones with a job have a lit <b>heart</b> (their {@code top}) that brings them down
 * early when it's broken.
 * <ul>
 *   <li>a way up to a high core first, as before ({@link HegemonLattice#access});</li>
 *   <li><b>cover in answer to you</b>: a wall between it and a player who has kept their distance, a ring of posts
 *       round one who has stayed at its body too long;</li>
 *   <li>a <b>Foundry</b> frame from phase 2 that prints a Lancet over {@link #PRINT} ticks;</li>
 *   <li>a <b>Mast</b> that shields the core nearest it (blows on that core's parts do half);</li>
 *   <li><b>Pylons</b>, if it has a Beam, that bank the Beam round cover.</li>
 * </ul>
 * Every piece comes down on its own timer ({@link #life}), so the hall breathes rather than silting up. Pure:
 * positions are blocks from the Crucible's origin.
 */
public final class CrucibleJobs {
    private CrucibleJobs() {}

    /** Ticks a Foundry takes to print its Lancet. */
    public static final int PRINT = 400;
    /** Ticks a player has to keep their distance (past {@link #FAR}), or stay at its body, before it answers. */
    public static final int ANSWER_AFTER = 100;
    public static final double FAR = 18;
    /** Most pylons standing at once. */
    public static final int PYLONS = 2;

    /** A player as it sees them: where they stand (from the origin) and how long they've kept away or stayed close. */
    public record Player(double x, double z, int farTicks, int closeTicks) {}

    /** How long a piece of this kind stands before it comes down by itself (ticks; -1: until something else takes it). */
    public static int life(Kind k) {
        return switch (k) {
            case PYLON -> 1200;
            case MAST -> 900;
            case FOUNDRY -> PRINT + 40;
            case WALL -> 600;
            case COVER -> 400;
            default -> -1;
        };
    }

    /**
     * What it builds next. {@code cores}: where its standing cores are; {@code body}: the ground under its middle;
     * {@code keepOff}: the room it takes; {@code beam}: whether it has a Beam (pylons serve it); {@code phase}.
     * Empty: nothing this time.
     */
    public static List<Piece> next(CruciblePlan.Plan plan, SeededRandom rng, List<V3> cores, V3 body, double keepOff, List<Piece> standing,
                                   List<Player> players, boolean beam, int phase) {
        // A way up to a high core first.
        for (V3 c : cores) {
            if (c.y() < HegemonLattice.HIGH) continue;
            boolean served = false;
            for (Piece p : standing) {
                if ((p.kind() == Kind.RAMP || p.kind() == Kind.BRIDGE) && Math.hypot(p.top()[0] - c.x(), p.top()[2] - c.z()) < 7
                        && Math.abs(p.top()[1] - (c.y() - 3)) < 4) served = true;
            }
            if (!served) return HegemonLattice.access(plan, rng, c, standing);
        }
        // Cover in answer to you.
        for (Player p : players) {
            if (p.farTicks() >= ANSWER_AFTER && count(standing, Kind.WALL, p.x(), p.z(), 10) == 0) {
                Piece w = answerWall(plan, p.x(), p.z(), body);
                if (!w.blocks().isEmpty()) return List.of(w);
            }
            if (p.closeTicks() >= ANSWER_AFTER && count(standing, Kind.COVER, p.x(), p.z(), 6) == 0) {
                Piece r = cover(plan, rng, p.x(), p.z());
                if (!r.blocks().isEmpty()) return List.of(r);
            }
        }
        List<int[]> grid = new ArrayList<>(plan.grid());
        // A Foundry from phase 2: somewhere nobody stands, away from its body.
        if (phase >= 2 && count(standing, Kind.FOUNDRY) == 0) {
            int[] at = pick(grid, standing, rng, g -> {
                double d = Math.hypot(g[0] - body.x(), g[1] - body.z());
                if (d < keepOff + 6) return false;
                for (Player p : players) if (Math.hypot(g[0] - p.x(), g[1] - p.z()) < 12) return false;
                return true;
            });
            if (at != null) return List.of(foundry(plan, at[0], at[1]));
        }
        // A Mast by its body, shielding its nearest core.
        if (!cores.isEmpty() && count(standing, Kind.MAST) == 0) {
            int[] at = pick(grid, standing, rng, g -> {
                double d = Math.hypot(g[0] - body.x(), g[1] - body.z());
                return d >= keepOff + 3 && d <= keepOff + 14;
            });
            if (at != null) return List.of(mast(plan, at[0], at[1], 7 + rng.nextInt(4)));
        }
        // Pylons for its Beam to bank round cover: out to the side, at middling range.
        if (beam && count(standing, Kind.PYLON) < PYLONS) {
            int[] at = pick(grid, standing, rng, g -> {
                double d = Math.hypot(g[0] - body.x(), g[1] - body.z());
                return d >= keepOff + 6 && d <= plan.radius() * 0.7;
            });
            if (at != null) return List.of(pylon(plan, at[0], at[1], 6 + rng.nextInt(4)));
        }
        return List.of();
    }

    private static long count(List<Piece> standing, Kind k) {
        return standing.stream().filter(p -> p.kind() == k).count();
    }

    private static long count(List<Piece> standing, Kind k, double x, double z, double within) {
        return standing.stream().filter(p -> p.kind() == k && Math.hypot(p.top()[0] - x, p.top()[2] - z) < within).count();
    }

    /** A free cell of the floor grid that {@code ok} accepts, at random; null for none. */
    private static int[] pick(List<int[]> grid, List<Piece> standing, SeededRandom rng, java.util.function.Predicate<int[]> ok) {
        List<int[]> can = new ArrayList<>();
        for (int[] g : grid) if (ok.test(g) && !taken(standing, g[0], g[1], 3)) can.add(g);
        can.sort(Comparator.comparingInt((int[] g) -> g[0]).thenComparingInt(g -> g[1]));
        return can.isEmpty() ? null : can.get(rng.nextInt(can.size()));
    }

    private static boolean taken(List<Piece> standing, int x, int z, int r) {
        for (Piece p : standing) for (int[] b : p.blocks()) if (Math.abs(b[0] - x) <= r && Math.abs(b[2] - z) <= r) return true;
        return false;
    }

    /** Collects blocks keeping the hall's rules (as HegemonLattice's own pieces do). */
    private static Piece piece(CruciblePlan.Plan plan, Kind kind, List<int[]> raw, int[] top) {
        List<int[]> out = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (int[] b : raw) {
            if (plan != null && (!plan.inside(b[0], b[2]) || plan.entry(b[0], b[2]) || plan.conduit(b[0], b[2], 0) || b[1] < 0
                    || b[1] >= plan.ceiling(b[0], b[2]) - 2)) continue;
            if (!seen.add(((long) b[0] << 40) ^ ((long) b[1] << 20) ^ (b[2] & 0xFFFFF))) continue;
            out.add(b);
        }
        out.sort(Comparator.comparingInt((int[] b) -> b[1]));
        return new Piece(kind, out, top);
    }

    /** A pylon: a slim hex column (three across) {@code height} tall, its heart (a lens) on top. */
    public static Piece pylon(CruciblePlan.Plan plan, int x, int z, int height) {
        List<int[]> raw = new ArrayList<>();
        for (int y = 0; y < height; y++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) == 2 && y < height - 2) continue; // round-ish, flaring at the head
                    raw.add(new int[]{x + dx, y, z + dz, 0});
                }
            }
        }
        return piece(plan, Kind.PYLON, raw, new int[]{x, height, z});
    }

    /** A mast: a single post {@code height} tall with a cross-tree near its head, its heart (a grille) on top. */
    public static Piece mast(CruciblePlan.Plan plan, int x, int z, int height) {
        List<int[]> raw = new ArrayList<>();
        for (int y = 0; y < height; y++) raw.add(new int[]{x, y, z, 0});
        for (int k = 1; k <= 2; k++) {
            raw.add(new int[]{x + k, height - 2, z, 0});
            raw.add(new int[]{x - k, height - 2, z, 0});
            raw.add(new int[]{x, height - 2, z + k, 0});
            raw.add(new int[]{x, height - 2, z - k, 0});
        }
        return piece(plan, Kind.MAST, raw, new int[]{x, height, z});
    }

    /**
     * A Foundry: an open frame five across and five tall (four corner posts, a ring at its head with a bar across it),
     * its heart (a rotor) hanging from the bar's middle over the floor it prints on.
     */
    public static Piece foundry(CruciblePlan.Plan plan, int x, int z) {
        List<int[]> raw = new ArrayList<>();
        int h = 5;
        for (int y = 0; y < h; y++) for (int[] c : new int[][]{{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) raw.add(new int[]{x + c[0], y, z + c[1], 0});
        for (int d = -2; d <= 2; d++) {
            raw.add(new int[]{x + d, h, z - 2, 0});
            raw.add(new int[]{x + d, h, z + 2, 0});
            raw.add(new int[]{x - 2, h, z + d, 0});
            raw.add(new int[]{x + 2, h, z + d, 0});
            raw.add(new int[]{x + d, h, z, 0});
        }
        return piece(plan, Kind.FOUNDRY, raw, new int[]{x, h - 1, z});
    }

    /** A wall seven across and four tall, four blocks in front of a player who keeps away, square to its line to them. */
    public static Piece answerWall(CruciblePlan.Plan plan, double px, double pz, V3 body) {
        double ax = body.x() - px, az = body.z() - pz, len = Math.max(1e-3, Math.hypot(ax, az));
        ax /= len;
        az /= len;
        double cx = px + ax * 4, cz = pz + az * 4;
        List<int[]> raw = new ArrayList<>();
        for (double t = -3; t <= 3; t += 0.5) {
            int x = (int) Math.round(cx - az * t), z = (int) Math.round(cz + ax * t);
            for (int y = 0; y < 4; y++) raw.add(new int[]{x, y, z, 0});
        }
        return piece(plan, Kind.WALL, raw, new int[]{(int) Math.round(cx), 4, (int) Math.round(cz)});
    }

    /** A ring of six posts, three tall, five out round a player who stays at its body (gaps to step out between). */
    public static Piece cover(CruciblePlan.Plan plan, SeededRandom rng, double px, double pz) {
        List<int[]> raw = new ArrayList<>();
        double turn = rng.nextDouble() * Math.PI / 3;
        for (int k = 0; k < 6; k++) {
            double a = turn + k * Math.PI / 3;
            int x = (int) Math.round(px + Math.cos(a) * 5), z = (int) Math.round(pz + Math.sin(a) * 5);
            for (int y = 0; y < 3; y++) raw.add(new int[]{x, y, z, 0});
        }
        return piece(plan, Kind.COVER, raw, new int[]{(int) Math.round(px), 3, (int) Math.round(pz)});
    }

    /** The heart's place (blocks from the origin), for pieces that have one; null for those that don't. */
    public static int[] heart(Piece p) {
        return p.kind().hasHeart() ? p.top() : null;
    }

    // --- conduits as supply lines (rf263, Jams's answer 65D) -------------------------------------------------------

    /** Ticks after a cut before a Mender comes out of the wall to re-light it; after one is killed; tries in all. */
    public static final int MEND_AFTER = 400, MEND_AGAIN = 600, MEND_TRIES = 2;
    /** Ticks a Mender works at a valve before the conduit lights again. */
    public static final int MEND_TICKS = 60;
    /** What a lit conduit adds to the moves of the parts hanging from the core it feeds (charged). */
    public static final double CHARGED = 1.25;
    /** What a Mast leaves of a blow on the parts of the core it shields. */
    public static final double SHIELDED = 0.5;
    /** The hall's lenses: share of its full health a shot takes off the core it hits; ticks between shots; charge. */
    public static final double LENS_SHARE = 0.04;
    public static final int LENS_COOLDOWN = 200, LENS_CHARGE = 20;

    /** Which of its {@code cores} (by position in its core list) conduit {@code k} feeds. */
    public static int feeds(int k, int cores) {
        return cores <= 0 ? -1 : k % cores;
    }

    /** Whether core {@code i} (of {@code cores}) is fed by a lit conduit now. */
    public static boolean fed(int i, int cores, boolean[] lit) {
        for (int k = 0; k < lit.length; k++) if (lit[k] && feeds(k, cores) == i) return true;
        return false;
    }

    /** Whether core {@code i} is starved: it has conduits, and every one of them is cut. */
    public static boolean starved(int i, int cores, boolean[] lit) {
        boolean any = false;
        for (int k = 0; k < lit.length; k++) {
            if (feeds(k, cores) != i) continue;
            if (lit[k]) return false;
            any = true;
        }
        return any;
    }
}
