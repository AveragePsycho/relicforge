package com.jams.relicforge.core.facsimile;

import java.util.List;

/**
 * What a body's free hands (a biped's: the ones it doesn't walk on) are doing with the world.
 * Out in the open they swing as the animation has them. In a tight spot (a tunnel, a low cave, a
 * gap barely wide enough) they reach out and brace on whatever is in reach: flat against a wall,
 * pressed up on a ceiling, gripping the top of a ledge. A braced hand stays put while the body
 * moves past it, like a planted foot, and once the body has carried on too far it lets go and
 * grabs again further on, lifting off the surface on the way. Busy hands (swinging, winding up a
 * relic, reaching for prey) let go.
 *
 * It also knows where the ground is under each hand, so a swinging hand can't sink into it
 * ({@link BodyPose}).
 *
 * Client side only, like {@link LimbRig}.
 */
public final class HandRig {
    private enum Mode { FREE, HELD, MOVING }

    private final List<BodyLimbs.Limb> arms;
    private final Mode[] mode;
    private final double[][] pos, prev, from, to, dir, normal, lastNormal;
    private final double[] t, w, prevW, floor;
    private final int[] duration;
    private int ticks;
    /** The world as last felt, and the height to feel for the ground from: so the ground can be checked under a hand where it is this frame. */
    private LimbRig.Ground ground;
    private double groundY;

    public HandRig(List<BodyLimbs.Limb> arms) {
        this.arms = arms;
        int n = arms.size();
        mode = new Mode[n];
        java.util.Arrays.fill(mode, Mode.FREE);
        pos = new double[n][];
        prev = new double[n][];
        from = new double[n][];
        to = new double[n][];
        dir = new double[n][];
        normal = new double[n][];
        lastNormal = new double[n][];
        t = new double[n];
        w = new double[n];
        prevW = new double[n];
        floor = new double[n];
        java.util.Arrays.fill(floor, Double.NaN);
        duration = new int[n];
    }

    public int size() {
        return arms.size();
    }

    public List<BodyLimbs.Limb> arms() {
        return arms;
    }

    /** Whether hand {@code i} is on something (or on its way to something). */
    public boolean braced(int i) {
        return mode[i] != Mode.FREE;
    }

    /**
     * One tick.
     *
     * @param lift   how far the body sits above {@code f}'s feet position this tick, blocks (its fit to its legs)
     * @param busy   the hands are wanted for something else
     * @param frozen held still by a quirk: braced hands stay, free ones don't reach
     */
    public void tick(BodyFrame f, double lift, double vx, double vz, boolean busy, boolean frozen, LimbRig.Ground g) {
        ticks++;
        ground = g;
        groundY = f.y() + lift;
        double k = f.scale() / 16.0;
        double speed = Math.sqrt(vx * vx + vz * vz);
        double[] ahead = LimbIK.sub(f.toWorld(0, 0, -16), f.toWorld(0, 0, 0));
        ahead = LimbIK.norm(new double[]{ahead[0], 0, ahead[2]});
        for (int i = 0; i < arms.size(); i++) {
            BodyLimbs.Limb arm = arms.get(i);
            prev[i] = pos[i];
            prevW[i] = w[i];
            double[] shoulder = f.toWorld(arm.hip()[0], arm.hip()[1], arm.hip()[2]);
            shoulder[1] += lift;
            double reach = arm.length() * k;
            // The ground where the hand hangs, and a little ahead and behind where it swings: the highest.
            floor[i] = Double.NaN;
            for (double s : new double[]{0, -0.4, 0.4}) {
                double[] spot = f.toWorld(arm.home()[0], 0, arm.home()[2] + s * 16 / f.scale());
                double y = g.surface(spot[0], spot[2], f.y() + lift);
                if (!Double.isNaN(y) && (Double.isNaN(floor[i]) || y > floor[i])) floor[i] = y;
            }

            if (mode[i] == Mode.MOVING) {
                t[i] += 1.0 / duration[i];
                if (t[i] >= 1) {
                    mode[i] = Mode.HELD;
                    pos[i] = to[i];
                } else {
                    // Off the surface and across, not through it.
                    double[] both = LimbIK.add(lastNormal[i], normal[i]);
                    double[] away = LimbIK.len(both) < 0.3 ? normal[i] : LimbIK.norm(both);
                    pos[i] = LimbIK.add(LimbIK.lerp(from[i], to[i], t[i]), LimbIK.scale(away, 0.2 * reach * Math.sin(Math.PI * t[i])));
                }
            }

            boolean lost = false;
            if (mode[i] != Mode.FREE) {
                double d = LimbIK.len(LimbIK.sub(to[i], shoulder));
                double along = LimbIK.dot(LimbIK.sub(to[i], shoulder), ahead);
                lost = busy || d > reach * 0.97 || d < reach * 0.25 || (speed > 0.01 && along < -0.25 * reach);
            }
            boolean look = !busy && !frozen && (lost || (mode[i] == Mode.FREE && (ticks + i) % 3 == 0));
            if (look) {
                double[][] found = find(arm, shoulder, reach, f, lift, g, speed > 0.01 ? ahead : null);
                if (found != null && (mode[i] == Mode.FREE || LimbIK.len(LimbIK.sub(found[0], to[i])) > 0.15)) {
                    if (mode[i] == Mode.FREE && (w[i] <= 0 || pos[i] == null)) {
                        // From wherever the animation has the hand: the weight eases it over.
                        mode[i] = Mode.HELD;
                        pos[i] = found[0];
                        prev[i] = found[0];
                        normal[i] = found[2];
                    } else {
                        mode[i] = Mode.MOVING;
                        from[i] = pos[i];
                        lastNormal[i] = normal[i];
                        normal[i] = found[2];
                        t[i] = 0;
                        duration[i] = 4;
                    }
                    to[i] = found[0];
                    dir[i] = found[1];
                    lost = false;
                }
            }
            if (lost && (!frozen || busy)) mode[i] = Mode.FREE;
            w[i] = mode[i] == Mode.FREE ? Math.max(0, w[i] - 0.2) : Math.min(1, w[i] + 0.25);
            if (prev[i] == null) prev[i] = pos[i];
        }
    }

    /** Body-space ways to feel for a surface from the shoulder, for the left side (x flips for the right). */
    private static final double[][] FEELERS = {
            {-1, 0, 0}, {-1, 0.5, -0.4}, {-0.8, 1, 0}, {-0.3, 1, -0.25}, {-1, -0.4, -0.3}, {-0.6, 0.3, -0.8}, {-0.2, 0.2, -1}};

    /**
     * The best thing in reach to put a hand on: {wrist, hand direction, surface normal} (world), or
     * null. The hand goes flat against it, fingers along the surface. Walls and ceilings, and the top of anything raised well above the feet; not the floor
     * it stands on (that's what feet are for). Nearer is better, ceilings a little better still
     * (pressed up overhead is the most wrong-looking), and when moving, further ahead.
     */
    private static double[][] find(BodyLimbs.Limb arm, double[] shoulder, double reach, BodyFrame f, double lift,
                                   LimbRig.Ground g, double[] ahead) {
        double k = f.scale() / 16.0;
        double handLen = Math.max(1, arm.drop()) * k;
        int side = arm.side() > 0 ? 1 : -1;
        double[] origin = f.toWorld(0, 0, 0);
        double[][] best = null;
        double bestScore = Double.MAX_VALUE;
        for (double[] feel : FEELERS) {
            double[] d = LimbIK.norm(new double[]{-side * feel[0], feel[1], feel[2]});
            double[] w = LimbIK.norm(LimbIK.sub(f.toWorld(d[0] * 16, d[1] * 16, d[2] * 16), origin));
            double[] end = LimbIK.add(shoulder, LimbIK.scale(w, reach * 0.95));
            double[] hit = g.cast(shoulder[0], shoulder[1], shoulder[2], end[0], end[1], end[2]);
            if (hit == null) continue;
            double[] p = {hit[0], hit[1], hit[2]}, n = LimbIK.norm(new double[]{hit[3], hit[4], hit[5]});
            if (LimbIK.dot(n, w) > -0.2) continue;                               // grazing
            if (n[1] > 0.7 && p[1] < f.y() + lift + 0.45) continue;              // just the floor
            double[] away = LimbIK.norm(LimbIK.sub(p, shoulder));
            // Flat against it: fingers along the surface (on from the shoulder, and a little down a
            // wall), pressing in slightly; the fingertips where the feeler touched.
            double[] lean = LimbIK.add(away, new double[]{0, -0.5, 0});
            double[] along = LimbIK.sub(lean, LimbIK.scale(n, LimbIK.dot(lean, n)));
            along = LimbIK.len(along) < 1e-3 ? LimbIK.perpendicular(n) : LimbIK.norm(along);
            double[] hand = LimbIK.norm(LimbIK.sub(LimbIK.scale(along, 0.8), LimbIK.scale(n, 0.3)));
            double[] wrist = LimbIK.add(LimbIK.sub(p, LimbIK.scale(hand, handLen)), LimbIK.scale(n, k));
            double dist = LimbIK.len(LimbIK.sub(wrist, shoulder));
            if (dist > reach * 0.93 || dist < Math.max(reach * 0.25, (arm.fold() + 0.1 * arm.length()) * k)) continue;
            double score = dist - (n[1] < -0.7 ? 0.1 * reach : 0) - (ahead == null ? 0 : 0.5 * reach * LimbIK.dot(away, ahead));
            if (score < bestScore) {
                bestScore = score;
                best = new double[][]{wrist, hand, n};
            }
        }
        return best;
    }

    /** How much say the brace has over the hand this frame, 0 to 1. */
    public double weight(int i, float partial) {
        return prevW[i] + (w[i] - prevW[i]) * partial;
    }

    /** Where the wrist is braced this frame (world), or null. */
    public double[] hand(int i, float partial) {
        if (pos[i] == null) return null;
        return prev[i] == null ? pos[i] : LimbIK.lerp(prev[i], pos[i], partial);
    }

    /** Which way the braced hand points, from wrist to fingertips (world, unit), or null. */
    public double[] pointing(int i) {
        return dir[i];
    }

    /** The top of the ground under the hand's resting spot (or a little ahead or behind), world y, or NaN. */
    public double floor(int i) {
        return floor[i];
    }

    /** The top of the ground under a spot (world), as the world was last felt; NaN if none or not felt yet. */
    public double floorAt(double x, double z) {
        return ground == null ? Double.NaN : ground.surface(x, z, groundY);
    }
}
