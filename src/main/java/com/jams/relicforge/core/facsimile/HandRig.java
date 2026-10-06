package com.jams.relicforge.core.facsimile;

import java.util.List;

/**
 * What a body's free hands (a biped's: the ones it doesn't walk on) are doing with the world.
 * Out in the open they swing as the animation has them. In a tight spot (a tunnel, a low cave, a
 * gap barely wide enough) they reach out and brace on whatever is in reach: flat against a wall,
 * pressed up on a ceiling, gripping the top of a ledge. Braced hands are kept in front of the
 * torso: a hand only grips ahead of its shoulder, stays put while the body moves up to it, and lets
 * go before the body passes it, to grab again further on (lifting off the surface on the way), so
 * it never trails behind where its arm would run back through the body. Busy hands (swinging,
 * winding up a relic, reaching for prey) let go.
 *
 * Climbing a wall it goes hand over hand: one hand grips the wall high above its shoulder and stays
 * put while the body hauls itself up past it, then the other reaches higher still, one at a time. Where
 * the wall ends within reach, the hands go over the top and grip the lip to pull it up and over.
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
        climbing = new boolean[n];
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
        tick(f, lift, vx, vz, busy, frozen, g, null);
    }

    /**
     * As {@link #tick(BodyFrame, double, double, double, boolean, boolean, LimbRig.Ground)}, climbing
     * the wall whose outward face is {@code wall} (null: not climbing).
     */
    public void tick(BodyFrame f, double lift, double vx, double vz, boolean busy, boolean frozen, LimbRig.Ground g, double[] wall) {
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
            shoulder = LimbIK.add(shoulder, LimbIK.scale(f.up(), lift));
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

            if (wall != null) {
                climb(i, arm, shoulder, reach, k, wall, busy, g);
                w[i] = mode[i] == Mode.FREE ? Math.max(0, w[i] - 0.2) : Math.min(1, w[i] + 0.3);
                if (prev[i] == null) prev[i] = pos[i];
                continue;
            }
            if (climbing[i]) {
                // Off the wall (over the top, or let go): a hand on the lip keeps it while the body comes up
                // past it, then finds its own way; one gripping the face lets go.
                climbing[i] = false;
                if (mode[i] != Mode.FREE && (normal[i] == null || normal[i][1] < 0.7)) mode[i] = Mode.FREE;
            }

            boolean lost = false;
            if (mode[i] != Mode.FREE) {
                double d = LimbIK.len(LimbIK.sub(to[i], shoulder));
                double along = LimbIK.dot(LimbIK.sub(to[i], shoulder), ahead);
                lost = busy || d > reach * 0.97 || d < reach * 0.25 || along < (speed > 0.01 ? LET_GO : 0) * reach;
            }
            boolean look = !busy && !frozen && (lost || (mode[i] == Mode.FREE && (ticks + i) % 3 == 0));
            if (look) {
                double[][] found = find(arm, shoulder, reach, f, lift, g, ahead, speed);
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
                        duration[i] = GRAB_TICKS;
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

    /**
     * Braced in a tight spot, a hand never grips behind its shoulder, and on the move at least
     * {@code GRIP_AHEAD} of its reach in front of it; on the move it lets go once the body has come
     * up to within {@code LET_GO} of it (standing still, once it's behind the shoulder at all).
     */
    static final double GRIP_AHEAD = 0.3, LET_GO = 0.05;
    /** How many ticks a braced hand takes to move to a new grip. */
    static final int GRAB_TICKS = 4;
    /**
     * On the move a new grip is further ahead by this share of how far the body goes while the hand
     * gets there, so it isn't passed before it lands.
     */
    static final double LEAD = 0.5;

    /** Hands gripping a wall to climb it (rather than braced in a tight spot). */
    private final boolean[] climbing;

    /** How high above the shoulder a climbing hand reaches for its next grip, of the arm's reach. */
    private static final double CLIMB_HIGH = 0.72;

    /**
     * Hand over hand up a wall. A hand that has been left at or below its shoulder (the body hauled
     * itself up past it), or can no longer reach its grip, reaches up for the next one, high on the wall
     * or over the lip if the wall ends; but only while every other hand holds on.
     */
    private void climb(int i, BodyLimbs.Limb arm, double[] shoulder, double reach, double k, double[] wall, boolean busy,
                       LimbRig.Ground g) {
        if (busy) {
            mode[i] = Mode.FREE;
            climbing[i] = false;
            return;
        }
        boolean othersHold = true;
        for (int j = 0; j < arms.size(); j++) if (j != i && mode[j] == Mode.MOVING) othersHold = false;
        boolean regrip;
        if (mode[i] == Mode.FREE || !climbing[i]) {
            regrip = true;
        } else {
            double d = LimbIK.len(LimbIK.sub(to[i], shoulder));
            boolean below = to[i][1] < shoulder[1] - 0.05 * reach && normal[i] != null && normal[i][1] < 0.7;
            regrip = mode[i] == Mode.HELD && (d > reach * 0.97 || below) && othersHold;
        }
        if (!regrip) return;
        // The first grip of a climb staggers the hands: one high, one lower, so they go up in turn.
        boolean first = !climbing[i];
        double high = CLIMB_HIGH * reach * (first && (i & 1) == 1 ? 0.45 : 1);
        double[][] grip = wallGrip(arm, shoulder, reach, k, wall, high, g);
        if (grip == null) {
            if (mode[i] != Mode.FREE && LimbIK.len(LimbIK.sub(to[i], shoulder)) > reach * 0.97) mode[i] = Mode.FREE;
            return;
        }
        if (mode[i] == Mode.FREE || pos[i] == null || w[i] <= 0) {
            mode[i] = Mode.HELD;
            pos[i] = grip[0];
            prev[i] = grip[0];
        } else {
            mode[i] = Mode.MOVING;
            from[i] = pos[i];
            lastNormal[i] = normal[i] == null ? grip[2] : normal[i];
            t[i] = 0;
            duration[i] = 5;
        }
        normal[i] = grip[2];
        to[i] = grip[0];
        dir[i] = grip[1];
        climbing[i] = true;
    }

    /**
     * Where a climbing hand grips: {wrist, hand direction, surface normal} (world), or null. On the wall's
     * face {@code high} above the shoulder (a little out to its side), fingers up; or, where the wall
     * ends below that, on its top just past the edge, fingers over it.
     */
    private static double[][] wallGrip(BodyLimbs.Limb arm, double[] shoulder, double reach, double k, double[] wall, double high,
                                       LimbRig.Ground g) {
        double[] n = LimbIK.norm(new double[]{wall[0], 0, wall[2]});
        double[] in = LimbIK.scale(n, -1);
        double[] up = {0, 1, 0};
        double handLen = Math.max(1, arm.drop()) * k;
        // Out to its own side a little: across the wall, the side of the body the arm is on.
        double[] across = LimbIK.cross(up, n);   // (the body's right, +X, as it faces the wall)
        double[] spread = LimbIK.scale(across, (arm.side() < 0 ? -1 : 1) * 0.15 * reach);
        double[] start = LimbIK.add(LimbIK.add(shoulder, spread), LimbIK.scale(up, high));
        double[] end = LimbIK.add(start, LimbIK.scale(in, reach * 1.1));
        double[] hit = g.cast(start[0], start[1], start[2], end[0], end[1], end[2]);
        if (hit != null && LimbIK.dot(new double[]{hit[3], hit[4], hit[5]}, n) > 0.7) {
            double[] p = {hit[0], hit[1], hit[2]};
            double[] wrist = LimbIK.add(LimbIK.sub(p, LimbIK.scale(up, handLen * 0.8)), LimbIK.scale(n, k));
            if (LimbIK.len(LimbIK.sub(wrist, shoulder)) > reach * 0.97) return null;
            return new double[][]{wrist, LimbIK.norm(LimbIK.sub(up, LimbIK.scale(n, 0.25))), n.clone()};
        }
        // The wall ends below that: feel down onto its top just past where its face is.
        double[] face = g.cast(shoulder[0], shoulder[1], shoulder[2], shoulder[0] + in[0] * reach * 1.1, shoulder[1], shoulder[2] + in[2] * reach * 1.1);
        double toFace = face == null ? 0.5 * reach : LimbIK.len(new double[]{face[0] - shoulder[0], 0, face[2] - shoulder[2]});
        double[] over = LimbIK.add(LimbIK.add(shoulder, spread), LimbIK.scale(in, toFace + 0.2));
        double[] top = g.cast(over[0], over[1] + high, over[2], over[0], over[1] - reach * 0.6, over[2]);
        if (top == null || top[4] < 0.7) return null;
        double[] p = {top[0], top[1], top[2]};
        double[] wrist = LimbIK.add(LimbIK.sub(p, LimbIK.scale(in, handLen * 0.6)), LimbIK.scale(up, k));
        if (LimbIK.len(LimbIK.sub(wrist, shoulder)) > reach * 0.97) return null;
        return new double[][]{wrist, LimbIK.norm(LimbIK.sub(in, LimbIK.scale(up, 0.2))), new double[]{0, 1, 0}};
    }

    /**
     * Body-space ways to feel for a surface from the shoulder, for the left side (x flips for the right):
     * a fan from out to the side round to well ahead, low to high, and up overhead.
     */
    private static final double[][] FEELERS = feelers();

    private static double[][] feelers() {
        java.util.List<double[]> out = new java.util.ArrayList<>();
        for (double side : new double[]{20, 30, 40, 55, 70, 90}) {
            for (double up : new double[]{-20, 10, 40}) out.add(feeler(side, up));
        }
        out.add(feeler(30, 75));
        out.add(feeler(75, 75));
        return out.toArray(new double[0][]);
    }

    /** {@code side} degrees out from straight ahead toward the left, {@code up} degrees up. */
    private static double[] feeler(double side, double up) {
        double a = Math.toRadians(side), e = Math.toRadians(up);
        return new double[]{-Math.sin(a) * Math.cos(e), Math.sin(e), -Math.cos(a) * Math.cos(e)};
    }

    /**
     * The best thing in reach to put a hand on: {wrist, hand direction, surface normal} (world), or
     * null. The hand goes flat against it, fingers along the surface. Walls and ceilings, and the top of anything raised well above the feet; not the floor
     * it stands on (that's what feet are for). Nearer is better, ceilings a little better still
     * (pressed up overhead is the most wrong-looking), and when moving, further ahead. Only ever in
     * front of the shoulder, along {@code ahead} (the way the body faces): well in front of it on the
     * move ({@link #GRIP_AHEAD}, plus however far the body goes while the hand gets there).
     *
     * @param speed how far the body moves a tick, blocks
     */
    private static double[][] find(BodyLimbs.Limb arm, double[] shoulder, double reach, BodyFrame f, double lift,
                                   LimbRig.Ground g, double[] ahead, double speed) {
        boolean moving = speed > 0.01;
        double k = f.scale() / 16.0;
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
            // wall), pressing in slightly; the heel of the hand where the feeler touched, so the fingers
            // run on ahead of it rather than the wrist trailing back toward the body.
            double[] lean = LimbIK.add(away, new double[]{0, -0.5, 0});
            double[] along = LimbIK.sub(lean, LimbIK.scale(n, LimbIK.dot(lean, n)));
            along = LimbIK.len(along) < 1e-3 ? LimbIK.perpendicular(n) : LimbIK.norm(along);
            double[] hand = LimbIK.norm(LimbIK.sub(LimbIK.scale(along, 0.8), LimbIK.scale(n, 0.3)));
            double[] wrist = LimbIK.add(p, LimbIK.scale(n, k));
            double dist = LimbIK.len(LimbIK.sub(wrist, shoulder));
            if (dist > reach * 0.93 || dist < Math.max(reach * 0.25, (arm.fold() + 0.1 * arm.length()) * k)) continue;
            double front = LimbIK.dot(LimbIK.sub(wrist, shoulder), ahead);
            if (front < (moving ? GRIP_AHEAD * reach + speed * GRAB_TICKS * LEAD : 0)) continue;
            double score = dist - (n[1] < -0.7 ? 0.1 * reach : 0) - (moving ? 2 * front : 0);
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
