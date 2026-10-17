package com.jams.relicforge.core.archivist.fight;

/**
 * A Backrooms level spilling out into the dish (Act 1, "Bleeds"). Two kinds:
 * <ul>
 *     <li>a <b>tongue</b> from a crack in the wall: it runs inland from the wall's inner face, wandering, widest at the
 *     wall and narrowing to its tip, one Backrooms storey laid across whatever is in the way (Leaks at a hundred times
 *     their size);</li>
 *     <li>a <b>pool</b> in the floor of a crater an arm left: under the Grounds is the building's plumbing, and where a
 *     core was ripped out a ragged patch of a level shows through.</li>
 * </ul>
 * It grows: {@code reached} is how far it has got (along a tongue, out from a pool's middle). Pure.
 */
public record Bleed(int kind, double ox, double oz, double angle, int length, int width, int seed, String level) {
    public static final int TONGUE = 0, POOL = 1;
    /** How far a tongue runs inland, and how wide it is at the wall. */
    public static final int MIN_LENGTH = 360, MAX_LENGTH = 960, MIN_WIDTH = 14, MAX_WIDTH = 30;

    /** The levels a bleed can be from (each tongue its own), the Lobby likeliest, as the wall's leaks are. */
    public static final String[] LEVELS = {"lobby", "lobby", "parkade", "boiler_rooms", "pool_rooms", "mall", "hotel", "school", "library"};

    /** A tongue from the wall's inner face ({@code radius} out from 0,0) at {@code angle} round from +x. */
    public static Bleed tongue(int radius, double angle, long seed) {
        int s = (int) seed;
        int length = MIN_LENGTH + (int) ((MAX_LENGTH - MIN_LENGTH) * Noise.hash(s, 1, 9));
        int width = MIN_WIDTH + (int) ((MAX_WIDTH - MIN_WIDTH) * Noise.hash(s, 2, 9));
        String level = LEVELS[(int) (Noise.hash(s, 3, 9) * LEVELS.length) % LEVELS.length];
        return new Bleed(TONGUE, radius * Math.cos(angle), radius * Math.sin(angle), angle, length, width, s, level);
    }

    /** A pool in a crater's floor round (x, z), as wide as {@code radius}. */
    public static Bleed pool(int x, int z, int radius, long seed) {
        int s = (int) seed;
        String level = LEVELS[(int) (Noise.hash(s, 3, 9) * LEVELS.length) % LEVELS.length];
        return new Bleed(POOL, x + 0.5, z + 0.5, 0, radius, radius, s, level);
    }

    /** Along the tongue from the wall (t) and across it (s), for a column. */
    double[] frame(double x, double z) {
        double dx = x - ox, dz = z - oz, c = Math.cos(angle), sn = Math.sin(angle);
        return new double[]{-(dx * c + dz * sn), -dx * sn + dz * c};
    }

    /** The block on the tongue's wandering middle line at {@code t} along, {x, z} (a pool's middle for a pool). */
    public int[] centre(double t) {
        if (kind == POOL) return new int[]{(int) Math.floor(ox), (int) Math.floor(oz)};
        double u = middle(t), c = Math.cos(angle), sn = Math.sin(angle);
        return new int[]{(int) Math.floor(ox - t * c - u * sn), (int) Math.floor(oz - t * sn + u * c)};
    }

    /** Where the tongue's middle wanders, across it, at {@code t} along. */
    double middle(double t) {
        return width * 2.2 * (Noise.value((int) t, 0, 120, seed + 5) - 0.5) * 2 * Math.min(1, t / 60);
    }

    /** The half-width at {@code t} along: widest at the wall, a third of that at the tip. */
    double half(double t) {
        return width * (1 - 0.66 * Math.min(1, t / length));
    }

    /**
     * How far inside the bleed a column is: below 1 it is in, 0 down its middle, the last stretch to 1 its ragged rim.
     * Over 1 (or {@link Double#MAX_VALUE} past where it has reached) it is out.
     */
    public double inside(int x, int z, double reached) {
        double px = x + 0.5, pz = z + 0.5;
        float rag = 0.8f + 0.4f * Noise.value(x, z, 6, seed + 17);
        if (kind == POOL) {
            double d = Math.hypot(px - ox, pz - oz);
            double r = Math.min(reached, length);
            if (r <= 0) return Double.MAX_VALUE;
            return d / (r * rag);
        }
        double[] f = frame(px, pz);
        double t = f[0];
        if (t < -2 || t > Math.min(reached, length)) return Double.MAX_VALUE;
        return Math.abs(f[1] - middle(t)) / (half(Math.max(0, t)) * rag);
    }

    /** How far along (a tongue) or out from the middle (a pool) a column is: what has to have reached it. */
    public double along(int x, int z) {
        double px = x + 0.5, pz = z + 0.5;
        if (kind == POOL) return Math.hypot(px - ox, pz - oz);
        return frame(px, pz)[0];
    }

    /** The world box a stretch from {@code from} to {@code to} along covers, {x0, z0, x1, z1}. */
    public int[] box(double from, double to) {
        if (kind == POOL) {
            int r = (int) Math.ceil(Math.min(to, length) * 1.25) + 1;
            return new int[]{(int) Math.floor(ox) - r, (int) Math.floor(oz) - r, (int) Math.floor(ox) + r, (int) Math.floor(oz) + r};
        }
        double c = Math.cos(angle), sn = Math.sin(angle);
        double x0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
        double reach = width * 2.2 + width * 1.25 + 2;
        for (double t : new double[]{from, to}) {
            for (double s : new double[]{-reach, reach}) {
                double x = ox - t * c - s * sn, z = oz - t * sn + s * c;
                x0 = Math.min(x0, x);
                z0 = Math.min(z0, z);
                x1 = Math.max(x1, x);
                z1 = Math.max(z1, z);
            }
        }
        return new int[]{(int) Math.floor(x0), (int) Math.floor(z0), (int) Math.ceil(x1), (int) Math.ceil(z1)};
    }

    /** At the rim, walls are broken off short: how many blocks of a level's storey still stand in a column there. */
    public int ruinHeight(int x, int z, double inside) {
        if (inside < 0.72) return Integer.MAX_VALUE;
        return (int) (Noise.hash(x, z, seed + 23) * 4 * (1 - inside) / 0.28);
    }
}
