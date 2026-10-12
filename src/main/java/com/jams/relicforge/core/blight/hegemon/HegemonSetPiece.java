package com.jams.relicforge.core.blight.hegemon;

import com.jams.relicforge.core.blight.CruciblePlan;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;
import com.jams.relicforge.core.blight.hegemon.HegemonPart.Kind;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A Hegemon's set pieces (part 3, section 8): named, telegraphed, each with a fixed tell and answer. Which ones it has
 * comes from its parts and class (2 or 3), plus one more in phase 3. The timing and the shapes are here (pure, so they
 * can be tested); the server plays them (blight.HegemonSetPieces).
 */
public enum HegemonSetPiece {
    /** Loom: hex outlines light on the floor in a spiral from the edge, a ring at a time; columns punch up where they glow. */
    ACCRETION,
    /** Filaments (3+): a double helix round the wall tightens inward on the beat; a gap runs one way round. */
    HELIX,
    /** Phase 3 on Drifters and Orreries: the floor lights cell by cell and drops away a beat later, but for a path. */
    TESSELLATE,
    /** Plate and core: plates close round its cores, then part in slits and a beam sweeps through each in turn. */
    LANTERN,
    /** Buds (3+): every bud detaches and fights on its own; those that come back heal it. */
    RECURSION,
    /** Orrery (or 6+ orbiting parts in phase 3): rings at three radii and speeds; their gaps line up every 4 beats. */
    ORRERY,
    /** Crown: its tips flare in the order they'll fire, its symmetry's star, then turned half a spoke. */
    VOLLEY,
    /** Orreries at strain 150+: a wireframe lights round you for 3 s, then fills in with lattice. */
    BLUEPRINT;

    /** Ticks between set pieces (when nothing else is under way). */
    public static final int EVERY = 600;
    /**
     * Accretion: ticks each outline glows before its column punches up; ticks between one cell of a ring and the next
     * (it spirals round), and the most cells a ring has.
     */
    public static final int ACCRETION_TELL = 30, ACCRETION_STEP = 4, ACCRETION_PER_RING = 8;
    /**
     * Helix: beats it tightens over; how far in it ends (share of the hall's radius: right up against its body,
     * rf263); how high it reaches; the gap's width.
     */
    public static final int HELIX_BEATS = 8, HELIX_HEIGHT = 10;
    public static final double HELIX_INNER = 0.08, HELIX_GAP = Math.toRadians(50);
    /** Tessellate: its cells' size; how many waves; a cell drops this long after it lights. */
    public static final int TESSELLATE_CELL = 3, TESSELLATE_WAVES = 3, TESSELLATE_DROP = HegemonMoves.BEAT;
    /** Tessellate: ticks a dropped cell stays open before the floor knits back. */
    public static final int TESSELLATE_OPEN = 120;
    /** Lantern: ticks its plates take to close; the flicker before each sweep; a sweep's length; its width. */
    public static final int LANTERN_CLOSE = 40, LANTERN_FLICKER = 7, LANTERN_SWEEP = 16;
    public static final double LANTERN_WIDTH = Math.toRadians(14);
    /** Recursion: ticks its buds are gone (shorter, rf263: 70B); what each one heals on its return. */
    public static final int RECURSION_AWAY = 240;
    public static final double RECURSION_HEAL = 0.05;
    /** Orrery: beats the rings turn for; the gaps' width; beats between the rings' gaps lining up. */
    public static final int ORRERY_BEATS = 12, ORRERY_CHORD = 4;
    public static final double ORRERY_GAP = Math.toRadians(40);
    /** Blueprint: ticks the wireframe shows before it fills. */
    public static final int BLUEPRINT_TELL = 60;

    static int count(HegemonGenome g, Kind kind) {
        int n = 0;
        for (HegemonPart p : g.parts()) if (p.kind() == kind) n++;
        return n;
    }

    static int orbiting(HegemonGenome g) {
        int n = 0;
        for (HegemonPart p : g.parts()) if (p.has(HegemonPart.ORBIT)) n++;
        return n;
    }

    /** Whether {@code g} has what this set piece is made from. */
    public boolean fits(HegemonGenome g) {
        return switch (this) {
            case ACCRETION -> count(g, Kind.LOOM) > 0;
            case HELIX -> count(g, Kind.FILAMENT) >= 3;
            case TESSELLATE -> false; // phase 3 only
            case LANTERN -> count(g, Kind.PLATE) > 0 && count(g, Kind.CORE) > 0;
            case RECURSION -> count(g, Kind.BUD) >= 3;
            case ORRERY -> g.locomotion() == Locomotion.ORRERY;
            case VOLLEY -> count(g, Kind.CROWN) > 0;
            case BLUEPRINT -> g.locomotion() == Locomotion.ORRERY && g.strain() >= 150;
        };
    }

    /**
     * Its set pieces before phase 3: 2, or 3 at strain 150 and up, of those its parts allow, picked by its seed. With
     * too few, it makes do with Accretion (its cores extrude lattice when it has no Looms) and Blueprint.
     */
    public static List<HegemonSetPiece> of(HegemonGenome g) {
        int want = Math.min(3, Hegemon.setPieces(g.strain()));
        List<HegemonSetPiece> can = new ArrayList<>();
        for (HegemonSetPiece s : values()) if (s.fits(g)) can.add(s);
        SeededRandom rng = new SeededRandom(Seeds.combine(g.seed(), 0x5E7C0DEL));
        List<HegemonSetPiece> out = new ArrayList<>();
        while (out.size() < want && !can.isEmpty()) out.add(can.remove(rng.nextInt(can.size())));
        for (HegemonSetPiece s : List.of(ACCRETION, BLUEPRINT)) if (out.size() < want && !out.contains(s)) out.add(s);
        return List.copyOf(out);
    }

    /** The one it adds in phase 3: Tessellate on Drifters and Orreries, Orrery with 6+ orbiting parts, else Blueprint. */
    public static HegemonSetPiece finale(HegemonGenome g) {
        if (g.locomotion() == Locomotion.DRIFTER || g.locomotion() == Locomotion.ORRERY) return TESSELLATE;
        if (orbiting(g) >= 6) return ORRERY;
        return BLUEPRINT;
    }

    /** What it has in {@code phase}. */
    public static List<HegemonSetPiece> forPhase(HegemonGenome g, int phase) {
        List<HegemonSetPiece> out = new ArrayList<>(of(g));
        if (phase >= 3 && !out.contains(finale(g))) out.add(finale(g));
        return List.copyOf(out);
    }

    // --- Accretion ----------------------------------------------------------------------------------------------

    /** A floor cell lighting at {@code light} ticks in and punching up as a column at {@code punch}. */
    public record Cell(int x, int z, int light, int punch) {}

    /**
     * Accretion's columns: the floor grid's cells, ring by ring from the edge in, each ring spiralling round from
     * {@code turn} a cell at a time ({@link #ACCRETION_STEP} apart, at most {@link #ACCRETION_PER_RING}, evenly
     * spread), the next ring starting as the last one's final cell lights.
     */
    public static List<Cell> accretion(CruciblePlan.Plan plan, int rings, double turn) {
        List<int[]> grid = new ArrayList<>(plan.grid());
        double outer = 0;
        for (int[] c : grid) outer = Math.max(outer, plan.hexDistance(c[0], c[1]));
        List<List<int[]>> byRing = new ArrayList<>();
        for (int i = 0; i < rings; i++) byRing.add(new ArrayList<>());
        for (int[] c : grid) {
            int ring = (int) Math.round((outer - plan.hexDistance(c[0], c[1])) / CruciblePlan.GRID);
            if (ring < rings) byRing.get(ring).add(c);
        }
        List<Cell> out = new ArrayList<>();
        int light = 0;
        for (List<int[]> ring : byRing) {
            if (ring.isEmpty()) continue;
            ring.sort(Comparator.comparingDouble((int[] c) -> Math.floorMod((long) Math.round((Math.atan2(c[1] - plan.cz(), c[0] - plan.cx()) - turn) * 1e6),
                    (long) Math.round(Math.PI * 2 * 1e6))));
            int n = Math.min(ACCRETION_PER_RING, ring.size());
            for (int k = 0; k < n; k++) {
                int[] c = ring.get(k * ring.size() / n);
                out.add(new Cell(c[0], c[1], light, light + ACCRETION_TELL));
                light += ACCRETION_STEP;
            }
        }
        return out;
    }

    /** As {@link #accretion(CruciblePlan.Plan, int, double)}, starting due east. */
    public static List<Cell> accretion(CruciblePlan.Plan plan, int rings) {
        return accretion(plan, rings, 0);
    }

    // --- Helix ----------------------------------------------------------------------------------------------------

    /** The helix's radius {@code t} ticks in: from {@code outer} in to {@link #HELIX_INNER} of it, a step each beat. */
    public static double helixRadius(double outer, double t) {
        int beat = (int) Math.min(HELIX_BEATS, Math.max(0, t) / HegemonMoves.BEAT);
        return outer * (1 - (1 - HELIX_INNER) * beat / HELIX_BEATS);
    }

    /** Where the gap is (its middle's angle) {@code t} ticks in: it travels {@code sign} round, a turn over the whole helix. */
    public static double helixGap(double start, int sign, double t) {
        return start + sign * Math.PI * 2 * t / (HELIX_BEATS * HegemonMoves.BEAT);
    }

    /** Whether angle {@code a} is in a gap {@code width} wide round {@code gap}. */
    public static boolean inGap(double a, double gap, double width) {
        double d = Math.atan2(Math.sin(a - gap), Math.cos(a - gap));
        return Math.abs(d) <= width / 2;
    }

    // --- Tessellate -------------------------------------------------------------------------------------------------

    /** A Tessellate cell's middle (axial coordinates q, r of a pointy hex grid {@link #TESSELLATE_CELL} across). */
    public static double[] hexCentre(int q, int r) {
        double s = TESSELLATE_CELL;
        return new double[]{s * Math.sqrt(3) * (q + r / 2.0), s * 1.5 * r};
    }

    /** The cell (q, r) a point lies in. */
    public static int[] hexCell(double x, double z) {
        double s = TESSELLATE_CELL;
        double q = (Math.sqrt(3) / 3 * x - z / 3) / s, r = (2.0 / 3 * z) / s;
        double cx = q, cz = r, cy = -q - r;
        double rx = Math.round(cx), ry = Math.round(cy), rz = Math.round(cz);
        double dx = Math.abs(rx - cx), dy = Math.abs(ry - cy), dz = Math.abs(rz - cz);
        if (dx > dy && dx > dz) rx = -ry - rz;
        else if (dy <= dz) rz = -rx - ry;
        return new int[]{(int) rx, (int) rz};
    }

    private static final int[][] NEIGHBOURS = {{1, 0}, {1, -1}, {0, -1}, {-1, 0}, {-1, 1}, {0, 1}};

    public static boolean adjacent(int[] a, int[] b) {
        for (int[] n : NEIGHBOURS) if (a[0] + n[0] == b[0] && a[1] + n[1] == b[1]) return true;
        return false;
    }

    /**
     * Wave {@code wave}'s safe path: a chain of cells, each next to the last, wandering from {@code from} to
     * {@code to} (cells), different every wave.
     */
    public static List<int[]> path(int[] from, int[] to, long seed, int wave) {
        SeededRandom rng = new SeededRandom(Seeds.combine(seed, 0x7E55L + wave));
        List<int[]> out = new ArrayList<>();
        int[] at = from.clone();
        out.add(at.clone());
        for (int guard = 0; guard < 400 && (at[0] != to[0] || at[1] != to[1]); guard++) {
            // Mostly toward the end, sometimes aside (the path shifts).
            int[] best = null;
            double bd = Double.MAX_VALUE;
            for (int[] n : NEIGHBOURS) {
                int[] c = {at[0] + n[0], at[1] + n[1]};
                double d = hexSteps(c, to) + (rng.chance(0.35) ? rng.nextDouble() * 1.6 : 0);
                if (d < bd) {
                    bd = d;
                    best = c;
                }
            }
            at = best;
            out.add(at.clone());
        }
        return out;
    }

    public static int hexSteps(int[] a, int[] b) {
        int dq = a[0] - b[0], dr = a[1] - b[1];
        return (Math.abs(dq) + Math.abs(dr) + Math.abs(dq + dr)) / 2;
    }

    /** Wave {@code wave}'s safe cells (its path), keyed for a quick look up. */
    public static Set<Long> safe(List<int[]> path) {
        Set<Long> out = new HashSet<>();
        for (int[] c : path) out.add(HegemonLattice.cell(c[0], c[1]));
        return out;
    }

    /** When, in wave {@code wave}, a cell {@code d} blocks along the wave lights: the waves are two beats apart; the front crosses at 1.5 blocks a tick. */
    public static int tessellateLight(int wave, double d) {
        return wave * HegemonMoves.BEAT * 2 + (int) Math.round(Math.max(0, d) / 1.5);
    }

    // --- Lantern --------------------------------------------------------------------------------------------------

    /** Its slits: one per plate, 3 to 6, evenly round from {@code start}. */
    public static List<Double> slits(HegemonGenome g, double start) {
        int n = Math.max(3, Math.min(6, count(g, Kind.PLATE)));
        List<Double> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(start + i * Math.PI * 2 / n);
        return out;
    }

    /** When slit {@code i}'s sweep starts (after the plates close and its flicker). */
    public static int lanternSweep(int i) {
        return LANTERN_CLOSE + LANTERN_FLICKER + i * (LANTERN_FLICKER + LANTERN_SWEEP);
    }

    // --- Orrery ----------------------------------------------------------------------------------------------------

    /** Ring {@code ring}'s (0 inner to 2 outer) gap {@code t} ticks in: they turn 1, 2 and 3 times per chord, alternating ways. */
    public static double orreryGap(int ring, double start, double t) {
        int n = ring + 1;
        int sign = ring % 2 == 0 ? 1 : -1;
        return start + sign * n * Math.PI * 2 * t / (ORRERY_CHORD * HegemonMoves.BEAT);
    }

    /** Ring radii round its middle, by its span. */
    public static double[] orreryRadii(double span) {
        return new double[]{span * 0.3 + 3, span * 0.5 + 5, span * 0.7 + 7};
    }

    // --- Volley -----------------------------------------------------------------------------------------------------

    /** Its crown's spokes: the most copies any crown has (its symmetry), at least 3. */
    public static int spokes(HegemonGenome g) {
        Set<Integer> copies = new HashSet<>();
        for (HegemonPart p : g.parts()) if (p.kind() == Kind.CROWN) copies.add(p.copy());
        return Math.max(3, Math.max(copies.size(), g.symmetry()));
    }
}
