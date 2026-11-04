package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.rune.works.ManaFlow;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;

import java.util.ArrayList;
import java.util.List;

/**
 * The House's Mana mains (Jams 2026-11-04, "a working lab" step 1; answers M1-M8 all A): one network the whole floor
 * runs on. The plant storey's boiler halls make the Mana, the Core's specimen column keeps it (its water stands as high
 * as the floor's Mana), conduits carved along both walls of every pipe gallery carry it, and a branch rises out of the
 * galleries into each wing past a mains valve set in the wall at its foot. The conduits are real Runeworks conduit
 * grooves cut by the House (rune.Inscription.HOUSE, role {@link HouseArrays.Role#CONDUIT}); they run blue while their
 * part of the network has Mana and go dark when it hasn't. The settling is ManaFlow's, the same as a player's works.
 * Laying it and settling it are pure; secret.FloorMains runs it.
 */
public final class HouseMains {
    private HouseMains() {}

    /** A conduit carving's segment ({@link ResearchPlan.Carving#cell}): 0-7 a socket's branch, this the trunk, then a
     *  boiler's own run out to the trunk ({@link #BOILER} + which boiler). */
    public static final int TRUNK = 8, BOILER = 9, SEGMENTS = BOILER + 4;
    /** How far along a tile's edge (from its low corner) its branch rises: clear of the boiler halls' joins. */
    static final int RISER = 72;
    /** The height above the plant storey's floor the trunk runs at, and the branch riser's lowest and highest face. */
    static final int TRUNK_Y = ResearchPlan.PLANT + 3, RISER_LO = ResearchPlan.PLANT + 2, RISER_HI = ResearchPlan.PLANT + 4;

    /** A branch's mains valve: the block in the wall (floor coordinates), the socket it feeds, the face it looks out of. */
    public record Valve(int x, int y, int z, int socket, int face) {}

    // --- the numbers -----------------------------------------------------------------------------------

    /** Mana a boiler makes a second while it has fuel burning. */
    public static final double BOILER_RATE = 8;
    /** What the column holds, full; what it holds on a fresh floor. */
    public static final double COLUMN_CAP = 40_000, COLUMN_START = 24_000;
    /** A branch's own buffer (a few seconds of its wing's draw): it goes dark soon after its Mana stops. */
    public static final double BRANCH_CAP = 60;
    /** What a wing draws a second: its lights and circuits; more where a production line runs. */
    public static final double BASE_LOAD = 1.5, LINE_LOAD = 4;
    /** Step 4: what a room machine draws a second while its wing is on, a big one (the lens array, the loom press) or small. */
    public static final double BIG_LOAD = 5, SMALL_LOAD = 2;

    /** What room machine {@code kind} draws (core.secret.LabWorks). */
    public static double worksLoad(String kind) {
        return kind.equals("beam") || kind.equals("press") ? BIG_LOAD : SMALL_LOAD;
    }
    /** The mains lose a share of what crosses them, as a long run of conduit does (WorksRules.efficiency's cap). */
    public static final double EFFICIENCY = 0.9;

    // --- laying it --------------------------------------------------------------------------------------

    /** Lays the mains on an unstable floor's plan (frame at 0): carvings, valves, boiler halls. */
    static void lay(ResearchPlan p) {
        int t = FloorLayout.TILE, w = FloorLayout.STREET, n = FloorLayout.SIZE;
        // The galleries' walls: low side at a - 1, high side at b + 1, for a..b = t..t+w-1 and 2t+w..2t+2w-1.
        int[][] gal = {{t, t + w - 1}, {2 * t + w, 2 * t + 2 * w - 1}};
        java.util.Set<Long> cut = new java.util.HashSet<>();
        List<int[]> risers = new ArrayList<>();   // {x, z, face, segment}
        for (FloorLayout.Socket s : p.layout.sockets) {
            int[] r = riser(p, s);
            if (r == null) continue;
            risers.add(new int[] {r[0], r[2], r[3], s.index()});
            p.mainValves.add(new Valve(r[0], r[1], r[2], s.index(), r[3]));
            p.set(r[0], r[1], r[2], Kind.MAIN_VALVE);
        }
        // The Core's risers: the trunk climbing into it at the middle of each of its sides.
        int core = FloorLayout.core(), mid = core + t / 2;
        int[][] coreSides = {{core, mid, 4}, {core + t - 1, mid, 5}, {mid, core, 2}, {mid, core + t - 1, 3}};
        for (int[] c : coreSides) {
            int[] r = slide(p, c[0], c[1], c[2], false);
            if (r != null) risers.add(new int[] {r[0], r[2], r[3], TRUNK});
        }
        for (int[] r : risers) for (int y = RISER_LO; y <= RISER_HI; y++) cut(p, cut, r[0], y, r[1], r[2], r[3]);
        // Step 2, the boilers: each one's Kiln keystone, a groove in the floor from it to its hall's edge, and on along
        // both walls of the hall out to the gallery.
        for (int b = 0; b < p.boilers.size(); b++) {
            int[] o = p.boilers.get(b);
            int cx = o[0], cz = o[2], s = o[3], face = s > 0 ? 5 : 4;
            p.carvings.add(new ResearchPlan.Carving(cx + s, ResearchPlan.PLANT + 1, cz, face, HouseArrays.Role.KILN, b));
            int x = cx + 2 * s;
            while (ResearchPlan.clear(p.at(x, ResearchPlan.PLANT + 1, cz)) && Math.abs(x - cx) < 40) {
                cut(p, cut, x, ResearchPlan.PLANT, cz, 1, BOILER + b);
                x += s;
            }
            for (int xx = cx + 2 * s, k = 0; k < 80; xx += s, k++) {
                cut(p, cut, xx, TRUNK_Y, cz - 2, 3, BOILER + b);
                cut(p, cut, xx, TRUNK_Y, cz + 2, 2, BOILER + b);
                // (out at the gallery: open on both sides, not just a doorway in one wall, such as a Penrose stair's foot)
                if (p.at(xx, ResearchPlan.PLANT, cz) == Kind.GRATE && p.at(xx + s, ResearchPlan.PLANT + 1, cz - 2) == Kind.AIR
                        && p.at(xx + s, ResearchPlan.PLANT + 1, cz + 2) == Kind.AIR) break;
            }
        }
        // The trunk along both walls of every gallery, the length of it.
        for (int[] g : gal) for (int along = 0; along < n; along++) {
            cut(p, cut, g[0] - 1, TRUNK_Y, along, 5, TRUNK);
            cut(p, cut, g[1] + 1, TRUNK_Y, along, 4, TRUNK);
            cut(p, cut, along, TRUNK_Y, g[0] - 1, 3, TRUNK);
            cut(p, cut, along, TRUNK_Y, g[1] + 1, 2, TRUNK);
        }
    }

    /**
     * Where socket {@code s}'s branch rises: {x, valve y, z, face} on the wall of the gallery beside its tile (a tile in
     * the west or east column on the gallery along z, a middle one on the gallery along x), or null.
     */
    private static int[] riser(ResearchPlan p, FloorLayout.Socket s) {
        int t = FloorLayout.TILE, w = FloorLayout.STREET;
        return switch (s.col()) {
            case 0 -> slide(p, t - 1, s.z0() + RISER, 5, true);
            case 2 -> slide(p, 2 * t + 2 * w, s.z0() + RISER, 4, true);
            default -> s.row() == 0 ? slide(p, s.x0() + RISER, t - 1, 3, true) : slide(p, s.x0() + RISER, 2 * t + 2 * w, 2, true);
        };
    }

    /**
     * The nearest good spot along the wall from ({@code x}, {@code z}): solid wall from the valve up the riser, the
     * gallery clear in front. {x, valve y, z, face}, or null.
     */
    private static int[] slide(ResearchPlan p, int x, int z, int face, boolean valve) {
        int[] d = step(face);
        for (int k = 0; k <= 12; k++) for (int sign : new int[] {1, -1}) {
            int ax = x + (d[0] == 0 ? sign * k : 0), az = z + (d[2] == 0 ? sign * k : 0);
            boolean ok = true;
            for (int y = valve ? ResearchPlan.PLANT + 1 : RISER_LO; y <= RISER_HI && ok; y++) {
                ok = solid(p.at(ax, y, az)) && ResearchPlan.clear(p.at(ax + d[0], y, az + d[2]));
                // (and the wall beside the valve stays wall, so it sits in a niche, not on a corner)
                if (valve && y == ResearchPlan.PLANT + 1) for (int side : new int[] {-1, 1})
                    ok &= solid(p.at(ax + (d[0] == 0 ? side : 0), y, az + (d[2] == 0 ? side : 0)));
            }
            if (ok) return new int[] {ax, ResearchPlan.PLANT + 1, az, face};
            if (k == 0) break;
        }
        return null;
    }

    /** One face's way out (face: 2 north, 3 south, 4 west, 5 east). */
    static int[] step(int face) {
        return switch (face) {
            case 0 -> new int[] {0, -1, 0};
            case 1 -> new int[] {0, 1, 0};
            case 2 -> new int[] {0, 0, -1};
            case 3 -> new int[] {0, 0, 1};
            case 4 -> new int[] {-1, 0, 0};
            default -> new int[] {1, 0, 0};
        };
    }

    /** A conduit groove on ({@code x}, {@code y}, {@code z})'s {@code face}, if the block's wall and the face looks into the open. */
    private static void cut(ResearchPlan p, java.util.Set<Long> done, int x, int y, int z, int face, int segment) {
        int[] d = step(face);
        if (!solid(p.at(x, y, z)) || !ResearchPlan.clear(p.at(x + d[0], y + d[1], z + d[2]))) return;
        if (!done.add((((long) x * 4096 + (y + 64)) * 4096 + z) * 8 + face)) return;
        p.carvings.add(new ResearchPlan.Carving(x, y, z, face, HouseArrays.Role.CONDUIT, segment));
    }

    private static boolean solid(Kind k) {
        return k == Kind.WALL || k == Kind.FRAME || k == Kind.VAULT || k == Kind.ROCK || k == Kind.SEC_FLOOR || k == Kind.HAZARD;
    }

    // --- settling it ------------------------------------------------------------------------------------

    /** The network's state between seconds: the column's Mana, each branch's buffer, which valves are shut. */
    public static final class Grid {
        public double column;
        public final double[] branch = new double[8];
        public final boolean[] shut = new boolean[8];

        public Grid(double column) {
            this.column = column;
        }

        /** Whether socket {@code s}'s wing has Mana. */
        public boolean powered(int s) {
            return !shut[s] && branch[s] > 1e-6;
        }

        /** Whether the trunk carries anything (the column isn't dry, or something's making). */
        public boolean live(double making) {
            return column > 1e-6 || making > 0;
        }
    }

    /**
     * One second of the mains: the boilers make {@code making} between them, the column and they fill the branches
     * whose valves are open, then the column takes what's left; each branch spends its wing's {@code load}.
     * Returns the Mana that arrived anywhere.
     */
    public static double second(Grid g, double making, double[] load) {
        List<ManaFlow.Member> members = new ArrayList<>();
        ManaFlow.Member maker = new ManaFlow.Member(ManaFlow.Kind.MAKER, making, making);
        ManaFlow.Member store = new ManaFlow.Member(ManaFlow.Kind.STORE, g.column, COLUMN_CAP);
        members.add(maker);
        members.add(store);
        ManaFlow.Member[] b = new ManaFlow.Member[8];
        for (int s = 0; s < 8; s++) {
            if (g.shut[s]) continue;
            b[s] = new ManaFlow.Member(ManaFlow.Kind.SPENDER, g.branch[s], BRANCH_CAP);
            members.add(b[s]);
        }
        double moved = ManaFlow.balance(members, EFFICIENCY);
        g.column = store.charge;
        for (int s = 0; s < 8; s++) {
            if (b[s] != null) g.branch[s] = b[s].charge;
            g.branch[s] = Math.max(0, g.branch[s] - (s < load.length ? load[s] : 0));
        }
        return moved;
    }

    // --- the boilers (step 2) -----------------------------------------------------------------------------

    /** Mana in one ichor cake (the House's fuel; data burn/ichor_cake gives a player's Kiln the same). */
    public static final double CAKE_MANA = 1200;
    /** Cakes the House leaves in each fuel hopper every shift. */
    public static final int STOCK = 3;
    /** Fuel in a boiler's hoppers past which it runs hot; how hot it gets before it runs at double, and before it cracks. */
    public static final int OVERFEED = 8;
    public static final double HOT_HEAT = 30, CRACK_HEAT = 60;

    /** A boiler between seconds: the Mana it has banked from what it's burnt, its heat, whether it's cracked this shift. */
    public static final class Boiler {
        public double charge, heat;
        public boolean cracked;

        public boolean hot() {
            return !cracked && heat >= HOT_HEAT;
        }
    }

    /**
     * One second of a boiler: it takes the next fuel ({@code nextFuel}, the Mana in it, 0 if there's none) when it's
     * nearly burnt through what it had, heats while its hoppers hold more than {@link #OVERFEED} burnable things
     * ({@code stocked}) and cools otherwise, makes {@link #BOILER_RATE} a second (twice that running hot) out of what it
     * has banked, and cracks at {@link #CRACK_HEAT}. Returns {Mana made, 1 if it took the fuel}.
     */
    public static double[] burn(Boiler b, double nextFuel, int stocked) {
        if (b.cracked) return new double[] {0, 0};
        double took = 0;
        if (b.charge < BOILER_RATE * 2 && nextFuel > 0) {
            b.charge += nextFuel;
            took = 1;
        }
        b.heat = stocked > OVERFEED ? b.heat + 1 : Math.max(0, b.heat - 0.5);
        double made = Math.min(b.hot() ? BOILER_RATE * 2 : BOILER_RATE, b.charge);
        b.charge -= made;
        if (b.heat >= CRACK_HEAT) {
            b.cracked = true;
            b.charge = 0;
        }
        return new double[] {made, took};
    }

    /** How high the column's water stands (0 empty .. 1 full). */
    public static double fill(Grid g) {
        return Math.max(0, Math.min(1, g.column / COLUMN_CAP));
    }
}
