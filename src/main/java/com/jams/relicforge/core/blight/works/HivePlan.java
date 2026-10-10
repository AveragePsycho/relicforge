package com.jams.relicforge.core.blight.works;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * A Hive's plan (part 4, the Works, step 2; project file blight/blight-works-design.md sections 3, 4 and 7). Pure and
 * seeded: the Hive's symmetry order (3, 5, 6 or 7) and proportion, where its Works stand (the Apex over the Heart, the
 * others on its spokes), each Work's shape in the Hive's symmetry, and the conduits from the Apex out to them.
 * Positions are blocks from the Heart; a Work's shape is relative to its own terrace (y 0 its floor).
 */
public final class HivePlan {
    private HivePlan() {}

    /**
     * The Works, in the order a Hive builds them (each needs the one before, and the food for it): the Apex, the Siphon
     * that feeds it, the Foundry that prints its creatures, then (rf216, step 5) the Refinery that speeds its building,
     * the Index that keeps what it took, and the Mast that reaches out. The Ward is part of the Apex.
     */
    public enum Kind { APEX, SIPHON, FOUNDRY, REFINERY, INDEX, MAST }

    public static final int[] ORDERS = {3, 5, 6, 7};

    /** Where a Work stands: on a spoke, its middle (x, z) from the Heart, its terrace's inradius. */
    public record Site(Kind kind, int x, int z, int spoke, int radius) {}

    public record Plan(long seed, int order, double proportion, double turn, List<Site> sites) {
        public Site site(Kind k) {
            for (Site s : sites) if (s.kind() == k) return s;
            throw new IllegalArgumentException(k.name());
        }

        /** The angle of spoke i (a corner of every polygon the Hive draws). */
        public double spoke(int i) {
            return turn + i * 2 * Math.PI / order;
        }
    }

    /** The open ground between the Apex's apron and another Work's terrace, at the least (times the proportion). */
    public static final int WORK_GAP = 9;

    public static Plan plan(long seed) {
        SeededRandom rng = new SeededRandom(seed ^ 0x5157_3A11_9E37_79B9L);
        int order = ORDERS[rng.nextInt(ORDERS.length)];
        double proportion = rng.nextDouble(0.88, 1.15);
        double turn = rng.nextDouble() * 2 * Math.PI / order;
        List<Site> sites = new ArrayList<>();
        int apron = apexApron(order, proportion), tr = terrace(order, proportion);
        sites.add(new Site(Kind.APEX, 0, 0, -1, apron));
        int d = Shape.reach(order, apron) + Shape.reach(order, tr) + (int) Math.round(WORK_GAP * proportion);
        int[] spokes = {0, order / 2};
        Kind[] kinds = {Kind.SIPHON, Kind.FOUNDRY};
        for (int i = 0; i < kinds.length; i++) {
            double a = turn + spokes[i] * 2 * Math.PI / order;
            sites.add(new Site(kinds[i], (int) Math.round(Math.cos(a) * d), (int) Math.round(Math.sin(a) * d), spokes[i], tr));
        }
        // rf216: the later Works on the spokes left, then between spokes, as far out as they must be to stand clear.
        List<double[]> slots = new ArrayList<>();
        for (int i = 1; i < order; i++) if (i != order / 2) slots.add(new double[]{i, turn + i * 2 * Math.PI / order});
        for (int i = 0; i < order; i++) slots.add(new double[]{-1, turn + (i + 0.5) * 2 * Math.PI / order});
        for (Kind k : new Kind[]{Kind.REFINERY, Kind.INDEX, Kind.MAST}) {
            int r = siteRadius(k, order, proportion);
            Site got = null;
            for (int dist = d; got == null; dist += 2) {
                for (double[] slot : slots) {
                    if (slot[0] == -2) continue;
                    int x = (int) Math.round(Math.cos(slot[1]) * dist), z = (int) Math.round(Math.sin(slot[1]) * dist);
                    boolean clear = true;
                    for (Site o : sites) {
                        int gap = o.kind() == Kind.APEX ? THORN_FIELD + (int) Math.round(WORK_GAP * proportion) : 4;
                        if (Math.hypot(x - o.x(), z - o.z()) < Shape.reach(order, o.radius()) + Shape.reach(order, r) + gap) clear = false;
                    }
                    if (!clear) continue;
                    got = new Site(k, x, z, (int) slot[0], r);
                    slot[0] = -2; // taken
                    break;
                }
            }
            sites.add(got);
        }
        return new Plan(seed, order, proportion, turn, List.copyOf(sites));
    }

    /** A Work's terrace inradius by its kind: the Refinery's a little smaller, the Index's larger, the Mast's a narrow footing. */
    public static int siteRadius(Kind k, int order, double proportion) {
        return switch (k) {
            case APEX -> apexApron(order, proportion);
            case REFINERY -> (int) Math.round(Shape.fit(order, 7 * proportion));
            case MAST -> (int) Math.round(Shape.fit(order, 4.6 * proportion));
            case INDEX -> (int) Math.round(Shape.fit(order, 9.5 * proportion));
            default -> terrace(order, proportion);
        };
    }

    /** A Work's terrace inradius. */
    public static int terrace(int order, double proportion) {
        return (int) Math.round(Shape.fit(order, 8.5 * proportion));
    }

    /** The plinth's inradius (the Heart chamber's walls). */
    public static int plinth(int order, double proportion) {
        return (int) Math.round(Shape.fit(order, 7 * proportion));
    }

    /** The cleared apron round the plinth. */
    public static int apexApron(int order, double proportion) {
        return plinth(order, proportion) + 3;
    }

    // --- what the Works do -----------------------------------------------------------------------------------

    /** A Work does its job while it stands at least this whole (share of its blocks right); break it and it stops. */
    public static final double READY_HEALTH = 0.85;
    /** The Siphon feeds its Hive one food this often (ticks). */
    public static final int SIPHON_EVERY = 4800;
    /** The Foundry waits for this much food before it starts building. */
    public static final int FOUNDRY_FOOD = 8;
    /** The Foundry prints a creature this often (ticks), each taking {@link #PRINT_TICKS} to print. */
    public static final int FOUNDRY_EVERY = 2400, PRINT_TICKS = 200;

    /** The most of its creatures a Hive keeps round its Foundry before it stops printing: 6, and one more every 8 strain, up to 20. */
    public static int printCap(int strain) {
        return Math.min(20, 6 + Math.max(0, strain) / 8);
    }

    /** The food a Hive must have for the later Works (rf216): the Refinery, the Index, the Mast. */
    public static final int REFINERY_FOOD = 12, INDEX_FOOD = 16, MAST_FOOD = 20;

    /**
     * Whether a Work may start: the Apex at once; every other once the Work before it has stood ({@code stood}) and the
     * Hive has the food for it.
     */
    public static boolean mayStart(Kind k, java.util.function.Predicate<Kind> stood, int food) {
        return switch (k) {
            case APEX -> true;
            case SIPHON -> stood.test(Kind.APEX);
            case FOUNDRY -> stood.test(Kind.SIPHON) && food >= FOUNDRY_FOOD;
            case REFINERY -> stood.test(Kind.FOUNDRY) && food >= REFINERY_FOOD;
            case INDEX -> stood.test(Kind.REFINERY) && food >= INDEX_FOOD;
            case MAST -> stood.test(Kind.INDEX) && food >= MAST_FOOD;
        };
    }

    /**
     * How fast the Hive builds, by its Refinery (rf216): as it always has before it has one; twice as fast while it
     * stands; to a crawl once it has stood and been broken (or its conduit cut).
     */
    public static double buildPace(boolean refineryStood, boolean refineryReady) {
        return !refineryStood ? 1 : refineryReady ? 2 : 0.25;
    }

    /** How much further the territory reaches while the Mast stands (rf216). */
    public static final int MAST_REACH = 24;

    /** Which way a Work's conduit carries (rf216): toward the Heart from what feeds it, out from the Heart to the rest. */
    public static boolean inward(Kind k) {
        return k == Kind.SIPHON || k == Kind.REFINERY;
    }

    /** A pulse sets off along a Work's conduit this often (ticks), and runs this fast (blocks a tick). */
    public static final int FLOW_EVERY = 36;
    public static final double FLOW_SPEED = 0.4;

    /** What decides the Apex's shape at a strain (its height, galleries and Crown): when this changes it regrows. */
    public static int apexStage(int strain) {
        return apexHeight(strain) * 100 + galleries(strain) * 10 + (crown(strain) ? 1 : 0);
    }

    // --- the Apex ------------------------------------------------------------------------------------------

    /** The plinth's height (walls 0 to 5, its roof at 6); the spine starts on its roof. */
    public static final int PLINTH_TOP = 6;

    /** The top of the spine: 24 for a young Hive, a block a strain (in steps of 4), up to 96. */
    public static int apexHeight(int strain) {
        return Math.min(96, 24 + Math.max(0, strain) / 4 * 4);
    }

    /** Gallery tiers: one every 20 strain, up to four. */
    public static int galleries(int strain) {
        return Math.min(4, Math.max(0, strain) / 20);
    }

    /** The Crown comes at strain 50; a halo of rings over it at the full height. */
    public static boolean crown(int strain) {
        return strain >= 50;
    }

    /** The spine's inradius at height y (narrowing to the top). */
    public static double spineRadius(Plan p, int y, int top) {
        double k = Math.max(0, Math.min(1, (y - PLINTH_TOP - 1) / (double) Math.max(1, top - PLINTH_TOP - 1)));
        return Shape.fit(p.order(), (5 - 2.4 * k) * p.proportion());
    }

    /** How far the spine has turned at height y: a little at every level. */
    public static double spineTurn(Plan p, int y) {
        return p.turn() + Math.max(0, y - PLINTH_TOP) * 0.035;
    }

    /**
     * The Apex (section 7), round the Heart at (0, 0, 0): a sealed polygonal plinth of plating over the Heart, a band of
     * glyphs round it and ribbed pillars on its corners, on a cleared plated apron; the spine on its roof, narrowing
     * and turning as it climbs, its shell in bands of plating, open truss and membrane with grilles every 7, pillars on
     * its corners and a conduit up its core; gallery balconies on its flat faces, a tier every 20 strain; the Crown at
     * 50 (a stack of turning rings, leaning prongs with lenses), a halo at full height.
     */
    public static Shape apex(Plan p, int strain) {
        Shape s = new Shape();
        int n = p.order(), r0 = plinth(n, p.proportion()), apron = apexApron(n, p.proportion());
        double t = p.turn(), sector = 2 * Math.PI / n;
        int top = apexHeight(strain);
        // The apron and the plinth.
        int ra = Shape.reach(n, apron);
        for (int x = -ra; x <= ra; x++) {
            for (int z = -ra; z <= ra; z++) {
                double d = Shape.poly(x, z, n, t);
                if (d > apron) continue;
                s.put(x, -1, z, Part.PLATE);
                for (int y = -4; y <= -2; y++) s.put(x, y, z, Part.FILL);
                if (d > r0) {
                    for (int y = 0; y <= 8; y++) s.put(x, y, z, Part.CUT);
                    continue;
                }
                boolean wall = Shape.rim(x, z, n, t, r0);
                for (int y = 0; y < PLINTH_TOP; y++) {
                    if (!wall) {
                        if (y < PLINTH_TOP - 1) {
                            if (x != 0 || y != 0 || z != 0) s.put(x, y, z, Part.AIR);
                        } else s.put(x, y, z, Part.PLATE);
                        continue;
                    }
                    Part w;
                    if (Shape.onSpoke(x, z, n, t, 0.7)) w = Part.PILLAR;
                    else if (y == 2 || y == 3) w = Part.GLYPH;
                    else if (y == 0 && Shape.onSpoke(x, z, n, t + sector / 2, 0.6)) w = Part.GRILLE;
                    else w = Part.PLATE;
                    s.put(x, y, z, w);
                }
                s.put(x, PLINTH_TOP, z, Part.PLATE);
                if (!wall && Math.abs(d - (r0 - 2.5)) < 0.5) s.put(x, -1, z, Part.COMB);
            }
        }
        // The Ward (rf214): its pylons on the apron's corners, a field of thorn cells round them.
        ward(s, p);
        // The spine.
        for (int y = PLINTH_TOP + 1; y <= top; y++) {
            double r = spineRadius(p, y, top), rot = spineTurn(p, y);
            int ri = Shape.reach(n, r + 0.5);
            for (int x = -ri; x <= ri; x++) {
                for (int z = -ri; z <= ri; z++) {
                    double d = Shape.poly(x, z, n, rot);
                    if (d > r + 0.5) continue;
                    if (d > r - 1.2 || Shape.rim(x, z, n, rot, r + 0.5)) {
                        Part w;
                        int band = (y - PLINTH_TOP - 1) % 9;
                        if (Shape.onSpoke(x, z, n, rot, 0.75)) w = Part.PILLAR;
                        else if (y % 7 == 0) w = Part.GRILLE;
                        else if (band == 4) w = Part.MEMBRANE;
                        else if (band == 2 || band == 3 || band == 5 || band == 6) w = Part.TRUSS;
                        else w = Part.PLATE;
                        s.put(x, y, z, w);
                    } else if (x == 0 && z == 0) s.put(x, y, z, Part.PIPE);
                    else s.put(x, y, z, Part.AIR);
                }
            }
        }
        // Galleries: balconies off the spine's flat faces.
        int g = galleries(strain);
        for (int k = 1; k <= g; k++) {
            int gy = PLINTH_TOP + 1 + (top - PLINTH_TOP - 1) * k / (g + 1);
            double r = spineRadius(p, gy, top), rot = spineTurn(p, gy);
            for (int i = 0; i < n; i++) {
                double a = rot + (i + 0.5) * sector;
                double ca = Math.cos(a), sa = Math.sin(a);
                for (double step = r + 0.6; step <= r + 4.01; step += 0.5) {
                    for (int w = -1; w <= 1; w++) {
                        int x = (int) Math.round(ca * step - sa * w), z = (int) Math.round(sa * step + ca * w);
                        if (Shape.poly(x, z, n, rot) <= r - 0.7) continue;
                        if (s.at(x, gy, z) == Part.PILLAR) continue;
                        s.put(x, gy, z, Part.GANTRY);
                    }
                }
                int tx = (int) Math.round(ca * (r + 4)), tz = (int) Math.round(sa * (r + 4));
                // The gallery's tip (rf214): a mortar or a sentry port in turn round the spine, at the walkway's end.
                s.put(tx, gy, tz, i % 2 == 0 ? Part.MORTAR : Part.PORT);
                // Under the tip, a strut down from the gantry to a lens hung on its end (rf212: it hung in the air).
                s.put(tx, gy - 1, tz, Part.STRUT);
                s.put(tx, gy - 2, tz, Part.STRUT);
                s.put(tx, gy - 3, tz, Part.LENS_DOWN);
            }
        }
        // The top: a cap, or the Crown.
        double rTop = spineRadius(p, top, top), rotTop = spineTurn(p, top);
        if (!crown(strain)) {
            int rc = Shape.reach(n, rTop + 0.5);
            for (int x = -rc; x <= rc; x++)
                for (int z = -rc; z <= rc; z++)
                    if (Shape.poly(x, z, n, rotTop) <= rTop + 0.5) s.put(x, top + 1, z, Part.PLATE);
            s.put(0, top + 2, 0, Part.LENS);
        } else {
            for (int y = top + 1; y <= top + 3; y++) s.put(0, y, 0, Part.ROTOR);
            s.put(0, top + 4, 0, Part.LENS);
            int rc = Shape.reach(n, rTop + 0.5);
            for (int x = -rc; x <= rc; x++)
                for (int z = -rc; z <= rc; z++) {
                    double d = Shape.poly(x, z, n, rotTop);
                    if (d <= rTop + 0.5 && d > rTop - 0.7) s.put(x, top + 1, z, Part.TRUSS);
                }
            for (int i = 0; i < n; i++) {
                double a = rotTop + i * sector;
                int px = Integer.MIN_VALUE, pz = 0;
                for (int j = 0; j <= 5; j++) {
                    double rr = rTop + j * 0.6;
                    int x = (int) Math.round(Math.cos(a) * rr), z = (int) Math.round(Math.sin(a) * rr), y = top + 1 + j;
                    if (px != Integer.MIN_VALUE && (x != px || z != pz)) s.put(x, y - 1, z, Part.PILLAR);
                    s.put(x, y, z, Part.PILLAR);
                    px = x;
                    pz = z;
                }
                s.put(px, top + 7, pz, Part.TURRET); // the Crown's turrets (rf214), which lead their shots
            }
            if (top >= 96) {
                int rh = Shape.reach(n, 5.5);
                for (int x = -rh; x <= rh; x++)
                    for (int z = -rh; z <= rh; z++) {
                        double d = Shape.poly(x, z, n, rotTop + sector / 2);
                        if (d <= 5.5 && d > 4.6) s.put(x, top + 9, z, Part.TRUSS);
                    }
            }
        }
        return s;
    }

    /** The Crown's lens (what sees for the Static, and makes the defences sharper), its height from the Heart. */
    public static int crownLens(int strain) {
        return apexHeight(strain) + 4;
    }

    // --- the Ward (rf214) ----------------------------------------------------------------------------------

    /** A Ward pylon: pillars, its lit core at {@link #WARD_CORE}, a pillar, its turret on top at {@link #WARD_TURRET}. */
    public static final int WARD_CORE = 3, WARD_TURRET = 5;
    /** The shield membrane between two pylons stands from the apron up to this. */
    public static final int SHIELD_TOP = 4;

    /** The thorn field's width beyond the apron (it is levelled with it; the Works stand well clear). */
    public static final int THORN_FIELD = 3;

    /** How far out the Ward stands (its line's inradius): a block and a half off the plinth's walls. */
    public static double wardRadius(int order, double proportion) {
        return plinth(order, proportion) + 1.5;
    }

    /** The Ward's pylons, (x, z) from the Heart: one on each corner of the Hive's polygon, round the plinth. */
    public static List<int[]> wardPylons(Plan p) {
        List<int[]> out = new ArrayList<>();
        double rc = wardRadius(p.order(), p.proportion()) / Math.cos(Math.PI / p.order());
        for (int i = 0; i < p.order(); i++) {
            double a = p.spoke(i);
            out.add(new int[]{(int) Math.round(Math.cos(a) * rc), (int) Math.round(Math.sin(a) * rc)});
        }
        return out;
    }

    /** The cells (x, z) of the shield between pylon {@code i} and the next: the line between them, every cell touching the last. */
    public static List<int[]> wardWall(Plan p, int i) {
        List<int[]> pylons = wardPylons(p);
        int[] a = pylons.get(i), b = pylons.get((i + 1) % pylons.size());
        List<int[]> out = new ArrayList<>();
        int len = Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1]));
        int px = a[0], pz = a[1];
        for (int k = 1; k < len; k++) {
            int x = (int) Math.round(a[0] + (b[0] - a[0]) * k / (double) len), z = (int) Math.round(a[1] + (b[1] - a[1]) * k / (double) len);
            if (x != px && z != pz) out.add(new int[]{x, pz}); // a diagonal step: fill the corner, so nothing slips through
            out.add(new int[]{x, z});
            px = x;
            pz = z;
        }
        if (b[0] != px && b[1] != pz) out.add(new int[]{b[0], pz});
        return out;
    }

    /** Whether a cell of a thorn field is a thorn (lit) or left dark: every other cell, a checker you can walk. */
    public static boolean thornCell(int x, int z) {
        return Math.floorMod(x + z, 2) == 0;
    }

    /** The pylons, and outside them on the apron a ring of thorn cells (in the apron's plating, a block down). */
    static void ward(Shape s, Plan p) {
        int n = p.order(), apron = apexApron(n, p.proportion());
        double t = p.turn(), rw = wardRadius(n, p.proportion());
        java.util.Set<Long> wall = new java.util.HashSet<>();
        for (int i = 0; i < n; i++) for (int[] c : wardWall(p, i)) wall.add(Shape.key(c[0], 0, c[1]));
        int ra = Shape.reach(n, apron + THORN_FIELD);
        for (int x = -ra; x <= ra; x++)
            for (int z = -ra; z <= ra; z++) {
                double d = Shape.poly(x, z, n, t);
                if (d > apron + THORN_FIELD || d <= rw + 1.1 || wall.contains(Shape.key(x, 0, z))) continue;
                if (d > apron) {
                    // The field beyond the apron: levelled like it, a little less cut above.
                    s.put(x, -1, z, Part.PLATE);
                    for (int y = -4; y <= -2; y++) s.put(x, y, z, Part.FILL);
                    for (int y = 0; y <= 5; y++) s.put(x, y, z, Part.CUT);
                }
                if (thornCell(x, z)) s.put(x, -1, z, Part.THORN);
            }
        for (int[] c : wardPylons(p)) {
            for (int y = -1; y <= WARD_TURRET; y++) {
                Part w = y == -1 ? Part.PLATE : y == WARD_CORE ? Part.WARD : y == WARD_TURRET ? Part.TURRET : Part.PILLAR;
                s.put(c[0], y, c[1], w);
            }
        }
    }

    /** Which cells of a conduit carry a tether post (on top): every ninth, on a level run (not where it climbs). */
    public static boolean tether(List<int[]> pipe, int i) {
        if (Math.floorMod(i, 9) != 4) return false;
        int y = pipe.get(i)[1];
        return (i == 0 || pipe.get(i - 1)[1] == y) && (i + 1 >= pipe.size() || pipe.get(i + 1)[1] == y);
    }

    // --- a Work's terrace ----------------------------------------------------------------------------------

    /**
     * A terrace cut level into the land like a quarry: plated, filled out underneath, cleared above, a band of glyphs
     * round its rim and lit comb at its corners.
     */
    static void terraceOf(Shape s, Plan p, int r) {
        int n = p.order();
        double t = p.turn();
        int rr = Shape.reach(n, r);
        for (int x = -rr; x <= rr; x++) {
            for (int z = -rr; z <= rr; z++) {
                double d = Shape.poly(x, z, n, t);
                if (d > r) continue;
                boolean rim = d > r - 1;
                Part top = rim ? (Shape.onSpoke(x, z, n, t, 0.7) ? Part.COMB : Part.GLYPH) : Part.PLATE;
                // A band of thorn cells inside the rim (rf214), every other cell, so there is a dark way across.
                if (!rim && d > r - 3.2 && thornCell(x, z)) top = Part.THORN;
                s.put(x, 0, z, top);
                for (int y = -5; y <= -1; y++) s.put(x, y, z, Part.FILL);
                for (int y = 1; y <= 8; y++) s.ground(x, y, z, Part.CUT);
            }
        }
    }

    // --- the Siphon -------------------------------------------------------------------------------------------

    /** How deep the Siphon's bore goes under its terrace. */
    public static final int BORE_DEPTH = 10;

    /**
     * The Siphon (section 3): feeds the Hive from the ground. A terrace with a bore in its middle lined with plating and
     * grilles down to a lit pool; pylons from the terrace's corners leaning in to a collar over the bore; a stack of
     * turning rings on the collar with a lens on top.
     */
    public static Shape siphon(Plan p) {
        Shape s = new Shape();
        int n = p.order(), r = terrace(n, p.proportion());
        double t = p.turn();
        terraceOf(s, p, r);
        double rb = Math.max(1.7, Shape.fit(n, 2.4));
        int reachB = Shape.reach(n, rb + 1.1);
        for (int x = -reachB; x <= reachB; x++) {
            for (int z = -reachB; z <= reachB; z++) {
                double d = Shape.poly(x, z, n, t);
                if (d <= rb) {
                    for (int y = -BORE_DEPTH; y <= 0; y++) s.put(x, y, z, Part.AIR);
                    s.put(x, -BORE_DEPTH - 1, z, Part.COMB);
                } else if (d <= rb + 1.1) {
                    for (int y = -BORE_DEPTH; y <= 0; y++) s.put(x, y, z, Math.floorMod(y, 3) == 0 ? Part.GRILLE : Part.PLATE);
                    // Bodies of what it ate lining the bore, every other block, two rows (rf219).
                    if (Math.floorMod(x + z, 2) == 0) {
                        s.put(x, -2, z, Part.BODY);
                        s.put(x, -7, z, Part.BODY);
                    }
                    s.put(x, -BORE_DEPTH - 1, z, Part.CHITIN);
                    s.put(x, 1, z, Part.PILLAR);
                }
            }
        }
        // The pylons, leaning in.
        int crest = 11;
        for (int i = 0; i < n; i++) {
            double a = p.spoke(i);
            int px = Integer.MIN_VALUE, pz = 0;
            for (int j = 0; j < crest; j++) {
                double k = j / (double) (crest - 1);
                double rr = (r - 2) + (1.8 - (r - 2)) * k;
                int x = (int) Math.round(Math.cos(a) * rr), z = (int) Math.round(Math.sin(a) * rr), y = 1 + j;
                if (px != Integer.MIN_VALUE && (x != px || z != pz)) s.put(x, y - 1, z, Part.PILLAR);
                s.put(x, y, z, Part.PILLAR);
                px = x;
                pz = z;
            }
        }
        double rc = Math.max(1.9, Shape.fit(n, 2.6));
        int reachC = Shape.reach(n, rc);
        for (int x = -reachC; x <= reachC; x++)
            for (int z = -reachC; z <= reachC; z++)
                if (Shape.poly(x, z, n, t) <= rc) s.put(x, crest, z, x == 0 && z == 0 ? Part.GRILLE : Part.PLATE);
        for (int y = crest + 1; y <= crest + 3; y++) s.put(0, y, 0, Part.ROTOR);
        s.put(0, crest + 4, 0, Part.LENS);
        return s;
    }

    // --- the Foundry ------------------------------------------------------------------------------------------

    /**
     * The Foundry (section 3): prints the Hive's creatures. A terrace with a ring frame of ribbed pillars capped by a
     * plated ring with lenses on its corners; walls of plating, grilles and membrane windows on the far sides, open
     * toward the Apex ({@code facing}, the angle to it); a print bed of glyph plates; a gantry ring for the printer
     * and its head (a turning ring) over the bed on truss spokes.
     */
    public static Shape foundry(Plan p, double facing) {
        Shape s = new Shape();
        int n = p.order(), r = terrace(n, p.proportion());
        double t = p.turn(), sector = 2 * Math.PI / n;
        terraceOf(s, p, r);
        double rf = Shape.fit(n, 4.6 * p.proportion());
        int ri = Shape.reach(n, rf + 0.3);
        for (int x = -ri; x <= ri; x++) {
            for (int z = -ri; z <= ri; z++) {
                double d = Shape.poly(x, z, n, t);
                if (d <= 2) s.put(x, 0, z, x == 0 && z == 0 ? Part.COMB : Part.GLYPH);
                if (d > rf + 0.3) continue;
                boolean ring = d > rf - 1 || Shape.rim(x, z, n, t, rf + 0.3);
                if (ring) {
                    s.put(x, 10, z, Part.PLATE);
                    double a = Math.atan2(z, x);
                    double off = Math.abs(Math.IEEEremainder(a - facing, 2 * Math.PI));
                    if (off > sector * 0.75) {
                        for (int y = 1; y <= 6; y++) s.put(x, y, z, y == 1 ? Part.GRILLE : y == 4 || y == 5 ? Part.MEMBRANE : Part.PLATE);
                        // Bodies fused into the frame's wall, every third block (rf219).
                        if (Math.floorMod(x + 2 * z, 3) == 0) s.put(x, 2, z, Part.BODY);
                    }
                } else if (d > rf - 2.2) s.put(x, 7, z, Part.GANTRY);
            }
        }
        for (int i = 0; i < n; i++) {
            double a = p.spoke(i);
            double rc = rf / Math.cos(Math.PI / n) - 0.4;
            int x = (int) Math.round(Math.cos(a) * rc), z = (int) Math.round(Math.sin(a) * rc);
            for (int y = 1; y <= 10; y++) s.put(x, y, z, Part.PILLAR);
            s.put(x, 11, z, Part.LENS);
            for (double k = 1; k < rc - 0.5; k += 0.5) {
                int sx = (int) Math.round(Math.cos(a) * k), sz = (int) Math.round(Math.sin(a) * k);
                if (sx != 0 || sz != 0) s.put(sx, 10, sz, Part.TRUSS);
            }
        }
        s.put(0, 10, 0, Part.ROTOR);
        s.put(0, 9, 0, Part.LENS_DOWN); // the print head's lens, hung under its rotor
        return s;
    }

    /** The bed's middle, where printed creatures stand (relative to the Foundry's terrace). */
    public static int[] printBed() {
        return new int[]{0, 1, 0};
    }

    // --- the Refinery (rf216) ---------------------------------------------------------------------------------

    /** The Refinery's tank: its walls from y 1 to this, its cap a block over. */
    public static final int TANK_TOP = 9;

    /**
     * The Refinery (section 3): turns matter into lattice and ichor. A tank of membrane on a plated plinth, ribbed with
     * pillars on its corners and banded with plating, an agitator of turning rings up its middle; a cap of plating
     * with vents (grilles) and a lens; round it on the terrace a ring of vent stacks between the spokes, breathing on
     * the beat, each tied to the tank by a truss arm.
     */
    public static Shape refinery(Plan p) {
        Shape s = new Shape();
        int n = p.order(), r = siteRadius(Kind.REFINERY, n, p.proportion());
        double t = p.turn(), sector = 2 * Math.PI / n;
        terraceOf(s, p, r);
        double rt = Shape.fit(n, 3.3 * p.proportion());
        int ri = Shape.reach(n, rt + 1.3);
        for (int x = -ri; x <= ri; x++) {
            for (int z = -ri; z <= ri; z++) {
                double d = Shape.poly(x, z, n, t);
                if (d > rt + 1.3) continue;
                if (d > rt + 0.3) {
                    // The plinth's step round the tank.
                    s.put(x, 1, z, Shape.onSpoke(x, z, n, t, 0.7) ? Part.COMB : Part.PLATE);
                    continue;
                }
                boolean wall = d > rt - 1 || Shape.rim(x, z, n, t, rt + 0.3);
                for (int y = 1; y <= TANK_TOP + 1; y++) {
                    Part w;
                    if (y == 1) w = wall ? Part.PLATE : Part.GLYPH;
                    else if (y == TANK_TOP + 1) w = x == 0 && z == 0 ? Part.LENS : (wall ? Part.PLATE : Part.GRILLE);
                    else if (!wall) w = x == 0 && z == 0 && y >= 3 && y <= TANK_TOP - 1 ? Part.ROTOR : Part.AIR;
                    else if (Shape.onSpoke(x, z, n, t, 0.7)) w = Part.PILLAR;
                    else if (y == 2 || y == TANK_TOP || y == (TANK_TOP + 2) / 2 + 1) w = Part.PLATE;
                    else w = Part.MEMBRANE;
                    if (y == TANK_TOP + 1 && x == 0 && z == 0) {
                        s.put(x, y, z, Part.PLATE);
                        s.put(x, y + 1, z, Part.LENS);
                        continue;
                    }
                    s.put(x, y, z, w);
                }
            }
        }
        // The vent stacks, between the spokes, and their arms to the tank.
        double rv = rt + 3.4;
        for (int i = 0; i < n; i++) {
            double a = t + (i + 0.5) * sector;
            int x = (int) Math.round(Math.cos(a) * rv), z = (int) Math.round(Math.sin(a) * rv);
            for (int y = 1; y <= 5; y++) s.put(x, y, z, y == 5 ? Part.GRILLE : y == 1 ? Part.PLATE : Part.PILLAR);
            s.put(x, 6, z, Part.GRILLE);
            for (double k = rt + 0.8; k < rv - 0.4; k += 0.5) {
                int ax = (int) Math.round(Math.cos(a) * k), az = (int) Math.round(Math.sin(a) * k);
                if (s.at(ax, 5, az) == null) s.put(ax, 5, az, Part.TRUSS);
            }
        }
        return s;
    }

    // --- the Index (rf216) ------------------------------------------------------------------------------------

    /** The Index's cloister: its walls' height (the roof a block over). */
    public static final int CLOISTER_TOP = 5;

    /**
     * The Index (section 3): keeps what it has taken. A cloister in the Hive's polygon: an outer wall of glyph plating
     * lined inside with sealed comb shelves (what it took is shelved there: break a shelf and some spills), a plated
     * roof on ribbed pillars, an arcade open onto a court; in the court a ring of membrane cases on plinths (its
     * specimens, later) round a lens on a pillar. One gate in the outer wall, on the face beside the one toward the Apex ({@code facing}).
     */
    public static Shape index(Plan p, double facing) {
        Shape s = new Shape();
        int n = p.order(), r = siteRadius(Kind.INDEX, n, p.proportion());
        double t = p.turn(), sector = 2 * Math.PI / n;
        terraceOf(s, p, r);
        double ro = Shape.fit(n, 7.4 * p.proportion()), rc = Shape.fit(n, 3.9 * p.proportion());
        int ri = Shape.reach(n, ro + 0.3);
        for (int x = -ri; x <= ri; x++) {
            for (int z = -ri; z <= ri; z++) {
                double d = Shape.poly(x, z, n, t);
                if (d > ro + 0.3) continue;
                double a = Math.atan2(z, x);
                // The gate: on the face beside the one the conduit comes in on, so the pipe doesn't run through it.
                boolean gate = Math.abs(Math.IEEEremainder(a - facing - sector / 2, 2 * Math.PI)) * Math.max(1, d) < 1.6;
                boolean outer = d > ro - 1 || Shape.rim(x, z, n, t, ro + 0.3);
                boolean shelf = !outer && d > ro - 2;
                boolean arcade = !outer && !shelf && (d > rc - 0.5 && d <= rc + 0.5);
                boolean walk = !outer && d > rc + 0.5;
                if (d > rc - 0.5) s.put(x, CLOISTER_TOP + 1, z, Part.PLATE);
                if (outer) {
                    for (int y = 1; y <= CLOISTER_TOP; y++) {
                        if (gate && y <= 3) {
                            s.put(x, y, z, Part.AIR);
                            continue;
                        }
                        s.put(x, y, z, Shape.onSpoke(x, z, n, t, 0.7) ? Part.PILLAR : y == CLOISTER_TOP ? Part.PLATE : Part.GLYPH);
                    }
                } else if (shelf) {
                    for (int y = 1; y <= CLOISTER_TOP; y++) {
                        if (gate && y <= 3) {
                            s.put(x, y, z, Part.AIR);
                            continue;
                        }
                        // Shelves of sealed comb between plated ledges, a pillar on each corner.
                        s.put(x, y, z, Shape.onSpoke(x, z, n, t, 0.7) ? Part.PILLAR : y == 1 || y == CLOISTER_TOP ? Part.PLATE : Part.COMB);
                    }
                } else if (arcade) {
                    // Pillars on the corners; open between, under a gantry lintel.
                    boolean post = Shape.onSpoke(x, z, n, t, 0.6);
                    for (int y = 1; y <= CLOISTER_TOP; y++) s.put(x, y, z, post ? Part.PILLAR : y == CLOISTER_TOP ? Part.GANTRY_TOP : Part.AIR);
                } else if (walk) {
                    for (int y = 1; y <= CLOISTER_TOP; y++) s.put(x, y, z, Part.AIR);
                }
            }
        }
        // A pillar and a lens over each outer corner.
        for (int i = 0; i < n; i++) {
            double a = p.spoke(i), rcn = ro / Math.cos(Math.PI / n) - 0.6;
            int x = (int) Math.round(Math.cos(a) * rcn), z = (int) Math.round(Math.sin(a) * rcn);
            s.put(x, CLOISTER_TOP + 1, z, Part.PILLAR);
            s.put(x, CLOISTER_TOP + 2, z, Part.PILLAR);
            s.put(x, CLOISTER_TOP + 3, z, Part.LENS);
        }
        // The court: a lens on a pillar in its middle, membrane cases round it on the spokes.
        s.put(0, 0, 0, Part.COMB);
        for (int y = 1; y <= 3; y++) s.put(0, y, 0, Part.PILLAR);
        s.put(0, 4, 0, Part.LENS);
        double rcase = Math.max(1.6, rc - 1.6);
        for (int i = 0; i < n; i++) {
            double a = p.spoke(i);
            int x = (int) Math.round(Math.cos(a) * rcase), z = (int) Math.round(Math.sin(a) * rcase);
            if (x == 0 && z == 0) continue;
            s.put(x, 1, z, Part.GLYPH); // its label
            s.put(x, 2, z, Part.SPECIMEN); // rf217: one of what it has eaten, turning inside
            s.put(x, 3, z, Part.MEMBRANE);
            s.put(x, 4, z, Part.PLATE);
        }
        return s;
    }

    /** Whether a cell of the Index's shape is a shelf (where what it took is kept). */
    public static boolean shelf(Shape index, int x, int y, int z) {
        return index.at(x, y, z) == Part.COMB && y >= 1;
    }

    // --- the Mast (rf216) -------------------------------------------------------------------------------------

    /** The Mast's height over its footing, at the proportion 1. */
    public static final int MAST_HEIGHT = 34;

    public static int mastHeight(Plan p) {
        return (int) Math.round(MAST_HEIGHT * p.proportion());
    }

    /**
     * The Mast (section 3): reaches out. On a narrow footing, legs from its corners lean in to an open truss column with
     * pillars on its corners and a conduit up its core, lenses on its faces every few blocks (the light climbs it);
     * at the top a ring of truss, a stack of turning rings and a lens, and its lens turrets on prongs (on every other
     * corner) that fire at those it has noticed.
     */
    public static Shape mast(Plan p) {
        Shape s = new Shape();
        int n = p.order(), r = siteRadius(Kind.MAST, n, p.proportion());
        double t = p.turn(), sector = 2 * Math.PI / n;
        terraceOf(s, p, r);
        int top = mastHeight(p);
        double rc = 1.6;
        // The column, from the footing up, turning a little as it climbs.
        for (int y = 1; y <= top; y++) {
            double rot = t + y * 0.02;
            java.util.Set<Long> corners = new java.util.HashSet<>();
            for (int i = 0; i < n; i++) {
                double a = rot + i * sector;
                corners.add(Shape.key((int) Math.round(Math.cos(a) * 2), 0, (int) Math.round(Math.sin(a) * 2)));
            }
            for (int x = -2; x <= 2; x++)
                for (int z = -2; z <= 2; z++) {
                    double d = Shape.poly(x, z, n, rot);
                    if (d > rc + 0.5) continue;
                    // Open between its corner pillars but for a band of truss every fifth block and a lens on each
                    // face between bands; the conduit up its core.
                    Part w;
                    if (x == 0 && z == 0) w = y == 1 ? Part.PLATE : Part.PIPE;
                    else if (y == 1) w = Part.PLATE;
                    else if (corners.contains(Shape.key(x, 0, z))) w = Part.PILLAR;
                    else if (y % 5 == 0) w = Part.TRUSS;
                    else if (y % 10 == 7 && Math.abs(x) + Math.abs(z) == 2 && (x == 0 || z == 0)) w = Part.LENS;
                    else w = Part.AIR;
                    s.put(x, y, z, w);
                }
        }
        // The legs, leaning in from the footing's corners to the column a third of the way up.
        int knee = Math.max(6, top / 3);
        for (int i = 0; i < n; i++) {
            double a = p.spoke(i);
            int px = Integer.MIN_VALUE, pz = 0;
            for (int j = 0; j <= knee; j++) {
                double k = j / (double) knee;
                double rr = (r - 1.2) + (rc + 0.8 - (r - 1.2)) * k;
                int x = (int) Math.round(Math.cos(a) * rr), z = (int) Math.round(Math.sin(a) * rr), y = 1 + j;
                if (px != Integer.MIN_VALUE && (x != px || z != pz) && s.at(x, y - 1, z) == null) s.put(x, y - 1, z, Part.PILLAR);
                if (s.at(x, y, z) == null || s.at(x, y, z) == Part.TRUSS) s.put(x, y, z, Part.PILLAR);
                px = x;
                pz = z;
            }
        }
        // The top: a truss ring, the rings and lens, the prongs with their turrets.
        int rr = 3;
        for (int x = -rr - 1; x <= rr + 1; x++)
            for (int z = -rr - 1; z <= rr + 1; z++) {
                double d = Shape.poly(x, z, n, t);
                if (d <= rr + 0.5 && d > rr - 0.6) s.put(x, top + 1, z, Part.TRUSS);
                else if (d <= rc + 0.5) s.put(x, top + 1, z, x == 0 && z == 0 ? Part.GRILLE : Part.PLATE);
            }
        for (int y = top + 2; y <= top + 4; y++) s.put(0, y, 0, Part.ROTOR);
        s.put(0, top + 5, 0, Part.LENS);
        for (int i = 0; i < n; i += 2) {
            if (i == n - 1 && n % 2 == 1 && n > 3) continue; // odd orders: not two side by side
            double a = p.spoke(i);
            int x = (int) Math.round(Math.cos(a) * (rr + 0.4)), z = (int) Math.round(Math.sin(a) * (rr + 0.4));
            s.put(x, top + 1, z, Part.PILLAR);
            s.put(x, top + 2, z, Part.PILLAR);
            s.put(x, top + 3, z, Part.TURRET);
        }
        return s;
    }

    // --- conduits ------------------------------------------------------------------------------------------

    /**
     * A conduit from the Apex out to a Work, as pipe cells from the Heart: a straight run from the apron's edge to the
     * Work's terrace edge along the line between them, stepping one axis at a time so every cell touches the last, at
     * a height going evenly from {@code fromY} to {@code toY} (it climbs in vertical steps).
     */
    public static List<int[]> conduit(Plan p, Site to, int fromY, int toY) {
        double dist = Math.hypot(to.x(), to.z());
        double ux = to.x() / dist, uz = to.z() / dist;
        int n = p.order(), apron = apexApron(n, p.proportion());
        // Where the line leaves the apron and meets the Work's terrace.
        double s0 = -1, s1 = -1;
        for (double s = 0; s <= dist; s += 0.25) {
            double x = ux * s, z = uz * s;
            boolean out = Shape.poly(x, z, n, p.turn()) > apron + 0.5;
            boolean before = Shape.poly(x - to.x(), z - to.z(), n, p.turn()) > to.radius() + 0.5;
            if (out && before) {
                if (s0 < 0) s0 = s;
                s1 = s;
            }
        }
        List<int[]> out = new ArrayList<>();
        if (s0 < 0) return out;
        int px = Integer.MIN_VALUE, py = 0, pz = 0;
        for (double s = s0; s <= s1 + 1e-9; s += 0.25) {
            int x = (int) Math.round(ux * s), z = (int) Math.round(uz * s);
            int y = (int) Math.round(fromY + (toY - fromY) * (s - s0) / Math.max(1e-9, s1 - s0));
            if (px == Integer.MIN_VALUE) {
                out.add(new int[]{x, y, z});
                px = x;
                py = y;
                pz = z;
                continue;
            }
            if (x == px && z == pz && y == py) continue;
            if (x != px && z != pz) out.add(new int[]{x, py, pz});
            if (x != px || z != pz) out.add(new int[]{x, py, z});
            int step = Integer.signum(y - py);
            for (int yy = py + step; step != 0 && yy != y + step; yy += step) out.add(new int[]{x, yy, z});
            px = x;
            py = y;
            pz = z;
        }
        return out;
    }
}
