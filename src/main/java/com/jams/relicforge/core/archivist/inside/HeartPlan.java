package com.jams.relicforge.core.archivist.inside;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Sink;

import static com.jams.relicforge.core.archivist.inside.Bands.HEART_HIGH;
import static com.jams.relicforge.core.archivist.inside.Bands.HEART_R;
import static com.jams.relicforge.core.archivist.inside.Bands.HEART_X;
import static com.jams.relicforge.core.archivist.inside.Bands.HEART_Z;
import static com.jams.relicforge.core.archivist.inside.RingPlan.FLOOR;

/**
 * The Heart's chamber inside the sun-eye (blight/archivist-inside-design.md I12A, H1A): one round hall
 * {@link Bands#HEART_R} round and {@link Bands#HEART_HIGH} high round ({@link Bands#HEART_X}, {@link Bands#HEART_Z}),
 * not a loop. Its floor is the eye's iris seen from behind: rings of gold plate round a dark pupil that looks out.
 * Six ribs climb its wall, one per district, each with a battery ledge a stair climbs to (the ledge's battery charges
 * its Font lance, aimed at the Heart). From the vault's crown the root hangs down, thickening into the cage the Heart
 * hangs in until it's cracked. Pure.
 */
public final class HeartPlan {
    private HeartPlan() {}

    /** The pupil's radius, and how far apart the iris's rings of plate are. */
    public static final int PUPIL = 14, IRIS_RING = 12;
    /** Ribs round the wall (one per district), the first's angle, how wide a rib is along the wall, and its ledge. */
    public static final int RIBS = 6, RIB_W = 2;
    public static final double RIB_FROM = Math.PI / 6;
    /** A ledge: how high its top stands, how deep it reaches in from the wall, how wide along it (half), its stair's run. */
    public static final int LEDGE_H = 14, LEDGE_DEEP = 10, LEDGE_HALF = 6, STAIR = LEDGE_H;
    /** The battery on a ledge: how far in from the wall, its radius. */
    public static final int CELL_IN = 5;
    public static final double CELL_R = 1.6;
    /** The cage: its bars' radius round the root, how many, its bottom and top over the floor; where the Heart hangs. */
    public static final int CAGE_R = 9, BARS = 8, CAGE_LO = 92, CAGE_HI = 114, HANG = 100;

    /** Where the fight stands, as far as the chamber's blocks show it. */
    public interface View {
        /** Rib i's ledge battery charge, 0..3 (3 lit: its lance is ready). */
        default int ledge(int i) { return 0; }
        /** Whether the Heart still hangs in its cage. */
        default boolean caged() { return true; }
    }

    public static final View FRESH = new View() {};

    /** How far (x, z) is from the chamber's middle, across the floor. */
    public static double reach(double x, double z) {
        return Math.hypot(x - HEART_X - 0.5, z - HEART_Z - 0.5);
    }

    /** Rib i's angle round the chamber. */
    public static double ribAngle(int i) {
        return RIB_FROM + i * Math.PI * 2 / RIBS;
    }

    /** Where rib i's ledge battery stands: world {x, z}; its top is at {@link #LEDGE_H} over the floor. */
    public static double[] cell(int i) {
        double a = ribAngle(i), r = HEART_R - CELL_IN;
        return new double[] {HEART_X + 0.5 + Math.cos(a) * r, HEART_Z + 0.5 + Math.sin(a) * r};
    }

    /** The y someone stands at on a ledge. */
    public static final int LEDGE_STAND = FLOOR + LEDGE_H + 1;

    /** The rib (0..5) whose ledge or stair (x, z) is on, and how far along the wall from its middle (blocks, signed); null if none. */
    static double[] rib(double x, double z) {
        double a = Math.atan2(z - HEART_Z - 0.5, x - HEART_X - 0.5);
        double r = reach(x, z);
        double step = Math.PI * 2 / RIBS;
        int i = (int) Math.floorMod(Math.round((a - RIB_FROM) / step), (long) RIBS);
        double off = Math.IEEEremainder(a - ribAngle(i), Math.PI * 2) * r;
        return new double[] {i, off};
    }

    static void column(int x, int z, int minY, int maxY, View v, Sink s) {
        double xc = x + 0.5, zc = z + 0.5, r = reach(xc, zc);
        int lo = Math.max(minY, InsidePlan.BASE), hi = maxY - 1, top = FLOOR + HEART_HIGH;
        if (r > HEART_R + 3) return;
        if (r > HEART_R + 2) {
            for (int y = lo; y <= hi; y++) s.put(x, y, z, Fill.BARRIER, 0);
            return;
        }
        double[] rb = rib(xc, zc);
        int ri = (int) rb[0];
        double off = rb[1];
        if (r > HEART_R) {
            // the wall, its six ribs climbing it, lamps up each rib
            boolean onRib = Math.abs(off) <= RIB_W;
            for (int y = Math.max(lo, FLOOR - 6); y <= Math.min(hi, top); y++) {
                boolean lamp = onRib && Math.abs(off) < 1 && Math.floorMod(y - FLOOR, 12) == 6;
                s.put(x, y, z, lamp ? Fill.LAMP : onRib ? Fill.PLATE_RIB : Fill.TISSUE_DEEP, 0);
            }
            return;
        }
        // the floor: the iris from behind, rings of plate round the pupil
        if (FLOOR >= lo && FLOOR <= hi) {
            Fill f = r < PUPIL - 1 ? Fill.LENS : r < PUPIL ? Fill.LENS_RIM : Math.floorMod((int) r, IRIS_RING) == 0 ? Fill.PLATE_RIB : Fill.PLATE;
            s.put(x, FLOOR, z, f, 0);
        }
        for (int y = Math.max(lo, FLOOR - 6); y <= Math.min(hi, FLOOR - 1); y++) s.put(x, y, z, r < PUPIL ? Fill.PUPIL : Fill.PLATE_DARK, 0);
        // the vault, a dome down from the crown
        double dome = top - (HEART_HIGH * 0.35) * (r / HEART_R) * (r / HEART_R);
        int vault = (int) Math.floor(dome);
        for (int y = Math.max(lo, vault); y <= Math.min(hi, top); y++) s.put(x, y, z, y == vault ? Fill.PLATE_DARK : Fill.TISSUE_DEEP, 0);
        for (int y = Math.max(lo, top + 1); y <= hi; y++) s.put(x, y, z, Fill.BARRIER, 0);
        root(x, z, r, v.caged(), lo, Math.min(hi, vault - 1), s);
        ledge(x, z, r, ri, off, v.ledge(ri), lo, hi, s);
    }

    /** A rib's ledge, the stair up to it (running along the wall from the ledge's one side), and its battery and lance. */
    static void ledge(int x, int z, double r, int i, double off, int charge, int lo, int hi, Sink s) {
        double in = HEART_R - r;
        if (in >= LEDGE_DEEP) return;
        int h = -1;
        if (Math.abs(off) <= LEDGE_HALF) {
            h = LEDGE_H;
        } else if (off > LEDGE_HALF && off <= LEDGE_HALF + STAIR && in < 4) {
            // the stair climbs along the wall up to the ledge's side
            h = LEDGE_H - (int) Math.ceil(off - LEDGE_HALF);
        }
        if (h < 1) return;
        for (int y = Math.max(lo, FLOOR + 1); y <= Math.min(hi, FLOOR + h); y++) {
            boolean edge = y == FLOOR + h;
            s.put(x, y, z, edge ? (h == LEDGE_H && in >= LEDGE_DEEP - 1 ? Fill.PLATE_RIB : Fill.PLATE) : Fill.PLATE_DARK, 0);
        }
        if (h != LEDGE_H) return;
        // the battery, standing on the ledge
        double[] c = cell(i);
        double q = Math.hypot(x + 0.5 - c[0], z + 0.5 - c[1]);
        if (q < CELL_R + 0.6) {
            int y0 = FLOOR + LEDGE_H + 1;
            for (int y = Math.max(lo, y0); y <= Math.min(hi, y0 + 3); y++) s.put(x, y, z, q < 0.8 ? Fill.BATTERY_CORE : Fill.BATTERY_SHELL, charge);
            return;
        }
        // its Font lance at the ledge's lip, aimed in at the Heart: lit once the battery is
        if (in >= LEDGE_DEEP - 1 && Math.abs(off) < 1.5) {
            int y = FLOOR + LEDGE_H + 1;
            if (y >= lo && y <= hi) s.put(x, y, z, charge >= 3 ? Fill.LENS : Fill.LENS_RIM, 0);
        }
    }

    /** The root down from the crown, thickening into the cage the Heart hangs in (its bars gone once it's cracked). */
    static void root(int x, int z, double r, boolean caged, int lo, int hi, Sink s) {
        if (r > CAGE_R + 1) return;
        int crown = FLOOR + HEART_HIGH;
        // the trunk: thick at the crown, thinning to the cage's top
        for (int y = Math.max(lo, FLOOR + CAGE_HI); y <= hi; y++) {
            double t = (y - (FLOOR + CAGE_HI)) / (double) (crown - FLOOR - CAGE_HI);
            double w = 3 + 5 * t;
            if (r < w) s.put(x, y, z, r > w - 1 ? Fill.CRUST : Math.floorMod(y, 7) == 0 ? Fill.VEIN : Fill.TISSUE_DEEP, 0);
        }
        // the cage's crown, a ring of plate, and its bars down to its foot
        if (r > CAGE_R - 1 && r <= CAGE_R + 1) {
            if (in(FLOOR + CAGE_HI, lo, hi)) s.put(x, FLOOR + CAGE_HI, z, Fill.PLATE_DARK, 0);
            if (!caged) return;
            double a = Math.atan2(z + 0.5 - HEART_Z - 0.5, x + 0.5 - HEART_X - 0.5);
            double k = (a / (Math.PI * 2) + 1) * BARS;
            if (Math.abs(k - Math.round(k)) * (Math.PI * 2 * CAGE_R / BARS) > 0.9) return;
            for (int y = Math.max(lo, FLOOR + CAGE_LO); y < Math.min(hi + 1, FLOOR + CAGE_HI); y++) s.put(x, y, z, Fill.CRUST, 1);
            if (in(FLOOR + CAGE_LO - 1, lo, hi)) s.put(x, FLOOR + CAGE_LO - 1, z, Fill.VEIN, 0);
        }
    }

    private static boolean in(int y, int lo, int hi) {
        return y >= lo && y <= hi;
    }
}
