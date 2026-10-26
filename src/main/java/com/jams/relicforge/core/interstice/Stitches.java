package com.jams.relicforge.core.interstice;

/**
 * The rules of a Stitch (Nether/End expansion 4.2), pure: how long it takes to unpick, what it costs, how often you
 * may, how long the tear stays open, and where in the overworld a Seam's place along its Strand lands you.
 */
public final class Stitches {
    private Stitches() {}

    /** Stitches across a tear; one comes out every {@link #PICK_TICKS} of holding use on it. */
    public static final int STITCHES = 6, PICK_TICKS = 10;
    /** Let go for this long and the stitches you've pulled draw back in, one by one. */
    public static final int LET_GO = 8;
    /** How long the tear stays open once the last stitch is out: you, and anyone right behind you. */
    public static final int OPEN_TICKS = 80;
    /** The toll: strand fibre, or one Rare shard instead. */
    public static final int FIBRE_TOLL = 4;
    /** The overworld point a Seam lands you on: its place times this, then pulled inside the dome's wall. */
    public static final double OVERWORLD_SCALE = 2.0;
    /** How far inside the dome's wall an arrival is pulled, at least. */
    public static final int WALL_MARGIN = 64;

    /** Whether someone who last crossed this Seam on {@code lastDay} (0: never) may unpick it on {@code today}. */
    public static boolean mayCross(long lastDay, long today) {
        return lastDay <= 0 || today > lastDay;
    }

    /** Stitches out after {@code held} ticks of holding use. */
    public static int picked(int held) {
        return Math.min(STITCHES, Math.max(0, held / PICK_TICKS));
    }

    /**
     * The overworld column a Seam at (x, z) lands you near: scaled out from the middle, then pulled in to
     * {@code radius - WALL_MARGIN} from it if that's past the dome's wall ({@code radius} 0: no wall).
     */
    public static int[] overworld(int x, int z, int radius) {
        double ox = x * OVERWORLD_SCALE, oz = z * OVERWORLD_SCALE;
        if (radius > 0) {
            double d = Math.sqrt(ox * ox + oz * oz), max = Math.max(16, radius - WALL_MARGIN);
            if (d > max) {
                ox *= max / d;
                oz *= max / d;
            }
        }
        return new int[] {(int) Math.round(ox), (int) Math.round(oz)};
    }

    /** The {@code n}th place tried round {@code (x, z)} when the first won't do (a claim, water): a widening square spiral. */
    public static int[] spiral(int x, int z, int n, int step) {
        if (n == 0) return new int[] {x, z};
        int ring = 1, left = n - 1;
        while (left >= ring * 8) {
            left -= ring * 8;
            ring++;
        }
        int side = left / (ring * 2), along = left % (ring * 2) - ring;
        int dx, dz;
        switch (side) {
            case 0 -> { dx = along; dz = -ring; }
            case 1 -> { dx = ring; dz = along; }
            case 2 -> { dx = -along; dz = ring; }
            default -> { dx = -ring; dz = -along; }
        }
        return new int[] {x + dx * step, z + dz * step};
    }
}
