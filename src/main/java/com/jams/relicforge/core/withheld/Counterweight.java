package com.jams.relicforge.core.withheld;

/**
 * V1's entrance (2026-12-10 rework, replacing the fallen rib): a fly-system counterweight arbor the size of a block of
 * flats, let down out of the sky on its lines and run into the ground at a lean. Its frame is Mainsteel, its weights
 * the dome's own poured concrete, its yoke brass; two lines go up from the shackle out of sight, a third has snapped
 * and lies out across the land. The ground round its foot heaved up in a rim, churned and cracked; the service hatch in
 * the pit on its high side is the Vault's door.
 *
 * <p>All in the arbor's own frame: {@code u} across (x), {@code v} front to back (z), {@code h} up from its foot. Its top
 * leans toward +z by {@link #LEAN} degrees. Pure, shared by the builder and its tests.
 */
public final class Counterweight {
    private Counterweight() {}

    /** The frame's half-width (x), half-depth (z) and height, and the yoke and eye over it. */
    public static final int U = 11, V = 6, TALL = 50, YOKE = 9;
    /** How far its foot is run into the ground, and its lean (degrees, top toward +z). */
    public static final int SUNK = 13;
    public static final double LEAN = 13;
    /** The heaved rim: its radius, height and spread; how far the churned ground reaches. */
    public static final double RIM = 17, RIM_HIGH = 7, RIM_SPREAD = 6, REACH = 34, CHURN = 24;
    /** The service hatch: blocks in front of the arbor's -z face (its door's z is the centre's minus this). */
    public static final int HATCH = V + 3;
    /** The snapped line: how far out across the land it lies (x, then -z), and the share of it still falling. */
    public static final int SNAP_X = 60, SNAP_Z = 65;
    public static final double SNAP_FALL = 0.3;

    /** What a block of it is. */
    public enum Part {
        /** The frame's uprights. */
        STILE,
        /** Brass: the stiles' bands, the top and bottom plates, the yoke. */
        BAND,
        /** A poured weight, and the lip between two. */
        WEIGHT, LIP,
        /** The Mainsteel spreader plate between two weights. */
        SPREADER,
        /** The shackle's eye. */
        EYE
    }

    /** The part at (u, v, h) in the arbor's frame (block centres), or null for none. */
    public static Part part(double u, double v, double h) {
        double au = Math.abs(u), av = Math.abs(v);
        if (h < 0 || h > TALL + YOKE + 1) return null;
        if (h <= TALL) {
            if (au > U || av > V) return null;
            if (au >= U - 2) {
                if (av >= V - 1 && au < U - 1) return null;               // the stile's channel
                return (int) h % 10 <= 1 ? Part.BAND : Part.STILE;
            }
            if (h < 3 || h > TALL - 3) return Part.BAND;                 // the bottom and top plates
            if (av > V - 1) return null;                                  // the weights set in, the frame proud
            int k = (int) (h - 3) % 7;
            if (k == 6) return Part.SPREADER;
            if ((int) h > TALL - 13 && u > 1 && ((int) (h - 3) / 7) % 2 == 1) return null;   // fallen out of the top
            return k < 5 ? Part.WEIGHT : Part.LIP;
        }
        double hh = h - TALL;
        if (hh < 5) return au <= U - hh * 1.6 && av <= 3 ? Part.BAND : null;
        double ring = Math.hypot(u, hh - 6.5);
        return av <= 1 && ring >= 1.6 && ring <= 3.4 ? Part.EYE : null;
    }

    /** The arbor's frame point for a world offset (dx, dy, dz) from its foot's centre: {u, v, h}. */
    public static double[] local(double dx, double dy, double dz) {
        double t = Math.toRadians(LEAN), c = Math.cos(t), s = Math.sin(t);
        // the inverse of tipping the top toward +z (a turn about x)
        return new double[] {dx, -s * dy + c * dz, c * dy + s * dz};
    }

    /** The world offset (from the foot's centre) of a point in the arbor's frame: {dx, dy, dz}. */
    public static double[] world(double u, double v, double h) {
        double t = Math.toRadians(LEAN), c = Math.cos(t), s = Math.sin(t);
        return new double[] {u, c * h - s * v, s * h + c * v};
    }

    /** The box round the arbor from its foot's centre: {minX, minY, minZ, maxX, maxY, maxZ}. */
    public static int[] bounds() {
        double[] top = world(0, 0, TALL + YOKE + 1);
        return new int[] {-U - 1, -1, -V - 2, U + 1, (int) Math.ceil(top[1]) + 1, (int) Math.ceil(top[2]) + V + 2};
    }

    /** Where the line's shackle is, from the foot's centre: {dx, dy, dz}. */
    public static double[] eye() {
        return world(0, 0, TALL + 10);
    }

    /** How far the ground at (dx, dz) from the foot's centre moves (blocks, up), or NaN past the rim's reach. */
    public static double heave(double dx, double dz) {
        double r = Math.hypot(dx, (dz - 3) / 1.25);
        if (r > REACH) return Double.NaN;
        double bell = Math.exp(-Math.pow((r - RIM) / RIM_SPREAD, 2));
        double h = RIM_HIGH * bell + 0.8 * Math.sin(Math.atan2(dz, dx) * 7) * bell;
        if (r < 14) h -= 2.5 * (1 - r / 14);
        return h;
    }

    /** What the top of the ground at (dx, dz) turned to: 0 left as it was, 1 coarse dirt, 2 gravel, 3 rooted dirt, 4 cracked to stone. */
    public static int churn(int dx, int dz) {
        double r = Math.hypot(dx, (dz - 3) / 1.25);
        if (r > CHURN + 2) return 0;
        double a = Math.atan2(dz, dx);
        if (r < CHURN && Math.abs(((a * 6 / Math.PI) % 2 + 2) % 2 - 1) < 0.07 + 0.6 / Math.max(r, 1)) return 4;
        int k = Math.floorMod(dx * 31 + dz * 17, 7);
        if (r < 13) return k < 3 ? 1 : k < 5 ? 2 : 3;
        if (r < 22) return k == 0 ? 1 : k == 1 ? 3 : 0;
        return 0;
    }

    /** The snapped line's lie, from the shackle, at {@code t} (0..1): {dx, dz} across the land. */
    public static int[] snap(double t) {
        return new int[] {(int) Math.round(SNAP_X * t + 6 * Math.sin(t * 7)), -(int) Math.round(10 + (SNAP_Z - 10) * t)};
    }
}
