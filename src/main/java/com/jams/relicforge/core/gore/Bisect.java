package com.jams.relicforge.core.gore;

import java.util.ArrayList;
import java.util.List;

/**
 * Cut in two (Jams 2026-12-11): a killing blade blow through the trunk cleaves the whole body along one plane, and
 * the half farther from the head comes away. Swung level, it's cut across the waist (a beast across its middle, its
 * hind half lost); swung overhead, it's split down the middle, head and all, "from the nave to the chops", and one
 * side falls away. Pure, so it can be tested; the server decides it, the clients draw it.
 */
public final class Bisect {
    private Bisect() {}

    /**
     * Where the body was cut: across plan axis {@code axis} (0 side to side, 1 up, 2 front to back) at {@code at} body
     * pixels, the half on the {@code keepPositive} side staying.
     */
    public record Cut(int axis, double at, boolean keepPositive) {}

    /** How much more than the trunk has left a single blow must be to cleave it whole (as a limb's 250%, Jams Q4). */
    public static final double CLEAVE = 2.5;

    /** A swing this near straight down (of a half turn's 0..255) splits instead of cutting across. */
    public static final int VERTICAL_WITHIN = 40;

    /** Whether this blow cuts the body in two. */
    public static boolean cleaves(BodyPlan plan, int struck, WoundFamily family, WoundStyle style, boolean killed, boolean boss,
                                  int trunkStageBefore, double amount, double trunkLeft, int angle) {
        return cleaves(plan, struck, family, style, killed, boss, trunkStageBefore, amount, trunkLeft, angle, 0, 0);
    }

    /**
     * As above, and only a blow of at least {@code minShare} of the creature's {@code max} health (Jams 2026-12-11:
     * it happened too often, every finishing slash on a worn-down trunk).
     */
    public static boolean cleaves(BodyPlan plan, int struck, WoundFamily family, WoundStyle style, boolean killed, boolean boss,
                                  int trunkStageBefore, double amount, double trunkLeft, int angle, double minShare, double max) {
        if (max > 0 && amount < minShare * max) return false;
        if (!killed || boss || plan == null || family != WoundFamily.CUT || struck < 0 || struck >= plan.size()) return false;
        if (style != WoundStyle.SLASH && style != WoundStyle.CLEAVE && style != WoundStyle.CHOP && style != WoundStyle.SLICE) return false;
        if (plan.of(BodyPlan.Role.TRUNK).length == 0 || plan.of(BodyPlan.Role.HEAD).length == 0) return false;
        BodyPlan.Role r = plan.limb(struck).role();
        if (r != BodyPlan.Role.TRUNK && !(r == BodyPlan.Role.HEAD && vertical(angle))) return false;
        return trunkStageBefore >= LimbState.BROKEN || amount >= CLEAVE * trunkLeft;
    }

    public static boolean vertical(int angle) {
        return Math.abs((angle & 255) - 128) <= VERTICAL_WITHIN;
    }

    /**
     * The cut for a blow landing at {@code hit} (body pixels): across the trunk's length (up a biped or a creeper,
     * along a beast) near where it landed, keeping the head's half; or, {@code vertical}, down the middle, keeping
     * the side {@code seed} picks.
     */
    public static Cut of(BodyPlan plan, boolean vertical, double[] hit, long seed) {
        BodyPlan.Limb t = plan.limb(plan.of(BodyPlan.Role.TRUNK)[0]);
        if (vertical) {
            double mid = (t.min()[0] + t.max()[0]) / 2;
            return new Cut(0, mid, (seed & 1) == 0);
        }
        int axis = t.max()[1] - t.min()[1] >= t.max()[2] - t.min()[2] ? 1 : 2;
        double lo = t.min()[axis], len = t.max()[axis] - lo;
        double at = hit == null ? lo + len * 0.45 : Math.max(lo + len * 0.3, Math.min(lo + len * 0.7, hit[axis]));
        double head = plan.limb(plan.of(BodyPlan.Role.HEAD)[0]).centre()[axis];
        return new Cut(axis, at, head >= at);
    }

    /** Whether a limb lies wholly in the half that comes away. */
    public static boolean away(BodyPlan.Limb l, Cut c) {
        return c.keepPositive ? l.max()[c.axis] <= c.at + 1e-6 : l.min()[c.axis] >= c.at - 1e-6;
    }

    /** Whether the cut passes through a limb (it's carved in two: one part stays, one goes). */
    public static boolean straddles(BodyPlan.Limb l, Cut c) {
        return l.min()[c.axis] < c.at - 1e-6 && l.max()[c.axis] > c.at + 1e-6;
    }

    /** Bit {@code i} set for each limb that comes away. */
    public static int awayMask(BodyPlan plan, Cut c) {
        int m = 0;
        for (int i = 0; i < plan.size(); i++) if (away(plan.limb(i), c)) m |= 1 << i;
        return m;
    }

    /** Where along a limb (0..1 of its box on the cut's axis) the cut passes. */
    public static double fraction(BodyPlan.Limb l, Cut c) {
        double lo = l.min()[c.axis], span = Math.max(1e-6, l.max()[c.axis] - lo);
        return Math.max(0, Math.min(1, (c.at - lo) / span));
    }

    /**
     * The carving that takes one half of a cube away: a cube {@code n} voxels across, cut across its own axis
     * {@code la} at {@code f} (0..1), keeping the high side if {@code keepHigh}. The edge is ragged, a voxel either
     * way by column, the same for both halves so they'd fit back together.
     */
    public static List<Carve.Op> ops(int[] n, int la, double f, boolean keepHigh, long seed) {
        List<Carve.Op> out = new ArrayList<>();
        int ua = la == 0 ? 1 : 0, va = la == 2 ? 1 : 2;
        java.util.Random r = new java.util.Random(seed * 0x9E3779B97F4A7C15L + la);
        int base = (int) Math.round(f * n[la]);
        for (int u = 0; u < n[ua]; u++) {
            int at = Math.max(0, Math.min(n[la], base + (n[la] > 3 ? r.nextInt(3) - 1 : 0)));
            int[] min = new int[3], max = new int[3];
            min[ua] = u;
            max[ua] = u + 1;
            min[va] = 0;
            max[va] = n[va];
            if (keepHigh) {
                min[la] = 0;
                max[la] = at;
            } else {
                min[la] = at;
                max[la] = n[la];
            }
            if (max[la] > min[la]) out.add(new Carve.Op(min, max, true, null));
        }
        return out;
    }
}
