package com.jams.relicforge.core.barrier;

/**
 * The geometry of a cube of force (cornerstone 40): fitting one round a creature, how snug it is, closing it, and
 * keeping what's inside in and what's outside out. Pure, in plain doubles, so it can be tested.
 */
public final class BoxMath {
    private BoxMath() {}

    /** An axis-aligned box. */
    public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        public Box {
            if (minX > maxX) { double t = minX; minX = maxX; maxX = t; }
            if (minY > maxY) { double t = minY; minY = maxY; maxY = t; }
            if (minZ > maxZ) { double t = minZ; minZ = maxZ; maxZ = t; }
        }

        public double volume() {
            return (maxX - minX) * (maxY - minY) * (maxZ - minZ);
        }

        public double cx() {
            return (minX + maxX) / 2;
        }

        public double cy() {
            return (minY + maxY) / 2;
        }

        public double cz() {
            return (minZ + maxZ) / 2;
        }

        public Box inflate(double by) {
            return new Box(minX - by, minY - by, minZ - by, maxX + by, maxY + by, maxZ + by);
        }

        public boolean intersects(Box o) {
            return minX < o.maxX && maxX > o.minX && minY < o.maxY && maxY > o.minY && minZ < o.maxZ && maxZ > o.minZ;
        }

        public boolean contains(double x, double y, double z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }

        /** Whether {@code o} lies wholly inside. */
        public boolean holds(Box o) {
            return o.minX >= minX && o.maxX <= maxX && o.minY >= minY && o.maxY <= maxY && o.minZ >= minZ && o.maxZ <= maxZ;
        }
    }

    /** The least margin a box can leave round what it closes, and the most an aim far off leaves. */
    public static final double MIN_MARGIN = 0.05, MAX_MARGIN = 1.5;
    /** Margin per degree the aim was off the creature's middle. */
    public static final double MARGIN_PER_DEGREE = 0.06;
    /** A crushed box closes to this share of what it holds (it can't close past a body), unless it erases. */
    public static final double CRUSHED_SHARE = 0.7;

    /** How much room a box leaves round what it closes, for an aim {@code degreesOff} its middle (true_edge: none). */
    public static double margin(double degreesOff, boolean trueEdge) {
        if (trueEdge) return MIN_MARGIN;
        return Math.max(MIN_MARGIN, Math.min(MAX_MARGIN, MIN_MARGIN + Math.max(0, degreesOff) * MARGIN_PER_DEGREE));
    }

    /** How snug {@code box} is round {@code body}: their volumes' ratio, 0 to 1. */
    public static double fit(Box body, Box box) {
        double v = box.volume();
        return v <= 0 ? 0 : Math.max(0, Math.min(1, body.volume() / v));
    }

    /** The share of its full hold a box keeps for its fit (a loose box holds 40%, a perfect one all of it). */
    public static double holdShare(double fit) {
        return 0.4 + 0.6 * Math.max(0, Math.min(1, fit));
    }

    /** Where a crush closes {@code box} to round {@code body}: inside the body (it squeezes), or to a point if it erases. */
    public static Box crushed(Box body, boolean erase) {
        double k = erase ? 0.02 : CRUSHED_SHARE;
        double hx = (body.maxX - body.minX) / 2 * k, hy = (body.maxY - body.minY) / 2 * k, hz = (body.maxZ - body.minZ) / 2 * k;
        return new Box(body.cx() - hx, body.cy() - hy, body.cz() - hz, body.cx() + hx, body.cy() + hy, body.cz() + hz);
    }

    /** {@code from} closed toward {@code to} by {@code t} (0 to 1). */
    public static Box lerp(Box from, Box to, double t) {
        double k = Math.max(0, Math.min(1, t));
        return new Box(from.minX + (to.minX - from.minX) * k, from.minY + (to.minY - from.minY) * k, from.minZ + (to.minZ - from.minZ) * k,
                from.maxX + (to.maxX - from.maxX) * k, from.maxY + (to.maxY - from.maxY) * k, from.maxZ + (to.maxZ - from.maxZ) * k);
    }

    /**
     * How far {@code body} must move to sit inside {@code box} again (zero if it does). A body bigger than the box on an
     * axis is centred on it there: a crushed box squeezes, it doesn't spit out.
     */
    public static double[] keepIn(Box body, Box box) {
        return new double[] {axisIn(body.minX, body.maxX, box.minX, box.maxX), axisIn(body.minY, body.maxY, box.minY, box.maxY),
                axisIn(body.minZ, body.maxZ, box.minZ, box.maxZ)};
    }

    private static double axisIn(double lo, double hi, double bLo, double bHi) {
        if (hi - lo >= bHi - bLo) return (bLo + bHi) / 2 - (lo + hi) / 2;
        if (lo < bLo) return bLo - lo;
        if (hi > bHi) return bHi - hi;
        return 0;
    }

    /** The shortest move that takes {@code body} out of {@code box} (zero if they don't touch). */
    public static double[] keepOut(Box body, Box box) {
        if (!body.intersects(box)) return new double[] {0, 0, 0};
        double[] best = null;
        double bestLen = Double.MAX_VALUE;
        double[][] moves = {{box.maxX - body.minX, 0, 0}, {box.minX - body.maxX, 0, 0}, {0, box.maxY - body.minY, 0},
                {0, 0, box.maxZ - body.minZ}, {0, 0, box.minZ - body.maxZ}};
        for (double[] m : moves) {
            double len = Math.abs(m[0]) + Math.abs(m[1]) + Math.abs(m[2]);
            if (len < bestLen) {
                bestLen = len;
                best = m;
            }
        }
        // Down is left out on purpose: a body is lifted out, never pushed into the ground.
        return best;
    }
}
