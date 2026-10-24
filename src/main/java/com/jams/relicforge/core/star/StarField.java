package com.jams.relicforge.core.star;

/**
 * Starchart's stars (cornerstone 37, core.rite.StarchartRite): a fixed field of {@link #COUNT} chartable stars on the
 * sky's sphere, the same in every world for everyone, turning with the vanilla sky. A star's place is given in the
 * sky's own frame; {@link #world} turns it as the vanilla sky renderer does (a quarter turn about Y, then the day's
 * angle about X), so the client draws it where the server checks it. Pure.
 */
public final class StarField {
    private StarField() {}

    public static final int COUNT = 96;
    private static final double[][] STARS = new double[COUNT][];
    private static final float[] BRIGHT = new float[COUNT];

    static {
        long h = 0x5EEDC0FFEEL;
        for (int i = 0; i < COUNT; i++) {
            // Spread over the sphere evenly (a Fibonacci lattice), jittered so it doesn't read as a grid.
            h = mix(h + i);
            double jitterA = ((h & 0xFFFF) / 65535.0 - 0.5) * 0.25;
            double jitterB = (((h >>> 16) & 0xFFFF) / 65535.0 - 0.5) * 0.04;
            double y = 1 - 2 * (i + 0.5) / COUNT + jitterB;
            y = Math.max(-1, Math.min(1, y));
            double r = Math.sqrt(1 - y * y);
            double a = i * 2.399963229728653 + jitterA;
            STARS[i] = new double[] {Math.cos(a) * r, y, Math.sin(a) * r};
            BRIGHT[i] = 0.55f + 0.45f * ((h >>> 40) & 0xFF) / 255f;
        }
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Star {@code i} in the sky's own frame (a unit vector). */
    public static double[] local(int i) {
        return STARS[i].clone();
    }

    /** How bright star {@code i} is, 0.55 to 1. */
    public static float brightness(int i) {
        return BRIGHT[i];
    }

    /**
     * Star {@code i}'s direction from the viewer in the world at sky angle {@code timeOfDay} (Level.getTimeOfDay, 0-1):
     * Ry(-90) Rx(timeOfDay * 360) applied to its place.
     */
    public static double[] world(int i, float timeOfDay) {
        double[] v = STARS[i];
        double ax = Math.toRadians(timeOfDay * 360.0);
        double y1 = v[1] * Math.cos(ax) - v[2] * Math.sin(ax);
        double z1 = v[1] * Math.sin(ax) + v[2] * Math.cos(ax);
        double x1 = v[0];
        double ay = Math.toRadians(-90);
        double x2 = x1 * Math.cos(ay) + z1 * Math.sin(ay);
        double z2 = -x1 * Math.sin(ay) + z1 * Math.cos(ay);
        return new double[] {x2, y1, z2};
    }

    /** Whether star {@code i} is above the horizon at {@code timeOfDay}. */
    public static boolean up(int i, float timeOfDay) {
        return world(i, timeOfDay)[1] > HORIZON;
    }

    /** A star this little above the horizon is lost in the haze. */
    public static final double HORIZON = 0.08;

    /**
     * The star nearest the look direction {@code (lx, ly, lz)} (a unit vector), within {@code degrees} of it and above
     * the horizon, or -1.
     */
    public static int aimed(double lx, double ly, double lz, float timeOfDay, double degrees) {
        double best = Math.cos(Math.toRadians(degrees));
        int found = -1;
        for (int i = 0; i < COUNT; i++) {
            double[] w = world(i, timeOfDay);
            if (w[1] <= HORIZON) continue;
            double dot = w[0] * lx + w[1] * ly + w[2] * lz;
            if (dot > best) {
                best = dot;
                found = i;
            }
        }
        return found;
    }
}
