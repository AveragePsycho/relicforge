package com.jams.relicforge.core.bake;

/**
 * Pile-ups (round 7 B1, Jams 2026-12-20: "animations for them piling up to get over walls"): a heap made of bodies.
 * PREVIEW: authored and shown to Jams; not yet picked in game. Roles (the sim thread would send them):
 * <ul>
 *   <li>PILE_BRACE: at the base, hunched into the wall or the body ahead, arms up on it, head down, jolting each time it
 *   is stepped on (a loop by time).</li>
 *   <li>PILE_CLIMB: on top of others, hauling itself up the heap: the clamber with the hands reaching higher and a leg
 *   kicking for a foothold (by distance, like the clamber).</li>
 *   <li>PILE_CREST: belly over the wall top, arms clawing down the far side, legs kicking behind (a loop by time).</li>
 *   <li>PILE_DROP: over and down head first, hands catching the ground, then up (a one-shot).</li>
 * </ul>
 * Angles as HuntClips: X+ swings a limb forward (tips the trunk or head back), lower arm X >= 0, lower leg X <= 0.
 */
public final class PileClips {
    private PileClips() {}

    private static final double TAU = Math.PI * 2;

    public static boolean authored(int clip) {
        return clip == ClipSet.PILE_BRACE || clip == ClipSet.PILE_CLIMB || clip == ClipSet.PILE_CREST || clip == ClipSet.PILE_DROP;
    }

    private static double smooth(double e) {
        e = e < 0 ? 0 : e > 1 ? 1 : e;
        return e * e * (3 - 2 * e);
    }

    /** A soft bump 0..1..0 over [a, b] of the loop. */
    private static double bump(double t, double a, double b) {
        if (t < a || t > b) return 0;
        return Math.sin(Math.PI * (t - a) / (b - a));
    }

    /** The brace's give as it is stepped on: twice a loop, at uneven times. */
    private static double load(double t) {
        double k = bump(t, 0.02, 0.2) + 0.7 * bump(t, 0.48, 0.62);
        return k * k;
    }

    /** Keyframes through a one-shot, eased between them: times {@code ts}, values {@code vs}. */
    private static double keys(double t, double[] ts, double[] vs) {
        if (t <= ts[0]) return vs[0];
        for (int i = 1; i < ts.length; i++) {
            if (t <= ts[i]) return vs[i - 1] + (vs[i] - vs[i - 1]) * smooth((t - ts[i - 1]) / (ts[i] - ts[i - 1]));
        }
        return vs[vs.length - 1];
    }

    private static final double[] DROP_T = {0, 0.35, 0.55, 0.8, 1};

    public static void part(int clip, byte role, double t, double[] o, double lean) {
        int side = BakedBody.side(role);
        boolean upperArm = role == BakedBody.ARM_UPPER_L || role == BakedBody.ARM_UPPER_R;
        boolean lowerArm = role == BakedBody.ARM_LOWER_L || role == BakedBody.ARM_LOWER_R;
        boolean upperLeg = role == BakedBody.LEG_UPPER_L || role == BakedBody.LEG_UPPER_R;
        boolean lowerLeg = role == BakedBody.LEG_LOWER_L || role == BakedBody.LEG_LOWER_R;
        boolean chest = role == BakedBody.CHEST, head = role == BakedBody.HEAD;
        double sp = side < 0 ? 0 : Math.PI;
        switch (clip) {
            case ClipSet.PILE_BRACE -> {
                double k = load(t);
                if (chest) o[0] -= 14 + 6 * k;
                if (head) {
                    o[0] -= 20 + 10 * k;
                    o[1] += 6 * Math.sin(t * TAU + 1);
                }
                if (upperArm) {
                    // Up on the wall (or the back ahead), shoving: each arm its own way.
                    o[0] += 145 + 8 * Math.sin(t * TAU + sp) - 10 * k;
                    o[2] += side * 12;
                }
                if (lowerArm) o[0] += 35 + 15 * k;
                if (upperLeg) o[0] += 0.4 * lean + 28 + 10 * k;
                if (lowerLeg) o[0] -= 55 + 20 * k;
            }
            case ClipSet.PILE_CLIMB -> {
                // The clamber, hands reaching further up, and a foot kicking for purchase each step.
                HuntClips.part(ClipSet.CLAMBER, role, t, o, lean);
                if (upperArm) o[0] += 22;
                if (lowerArm) o[0] += 0;
                double kick = Math.max(0, Math.sin((t + (side < 0 ? 0 : 0.5)) * TAU));
                if (lowerLeg) o[0] -= 25 * kick;
                if (head) o[0] += 10;
            }
            case ClipSet.PILE_CREST -> {
                if (chest) o[0] -= 40 + 5 * Math.sin(t * TAU * 2);
                if (head) {
                    o[0] += 35;
                    o[1] += 10 * Math.sin(t * TAU);
                }
                if (upperArm) {
                    // Clawing down the far side, hand over hand.
                    o[0] += 122 + 26 * Math.sin(t * TAU + sp);
                    o[2] += side * 14;
                }
                if (lowerArm) o[0] += 15 + 40 * Math.max(0, Math.sin(t * TAU + sp + 1.2));
                // Legs kicking behind, scissoring.
                double kick = Math.sin(t * TAU * 2 + sp);
                if (upperLeg) o[0] += -8 + 30 * kick;
                if (lowerLeg) o[0] -= 30 + 45 * Math.max(0, -kick);
            }
            case ClipSet.PILE_DROP -> {
                if (chest) o[0] -= keys(t, DROP_T, new double[]{25, 15, 20, 12, 0});
                if (head) o[0] += keys(t, DROP_T, new double[]{35, 30, 10, 5, 0});
                if (upperArm) o[0] += keys(t, DROP_T, new double[]{135, 120, 70, 30, 0}) + 6 * side * Math.sin(t * 9);
                if (lowerArm) o[0] += keys(t, DROP_T, new double[]{10, 5, 55, 20, 0});
                if (upperLeg) o[0] += keys(t, DROP_T, new double[]{-15, 10, 70, 45, 0}) + (side < 0 ? 0 : 10 * Math.sin(t * Math.PI));
                if (lowerLeg) o[0] -= keys(t, DROP_T, new double[]{20, 40, 95, 60, 0});
            }
            default -> { }
        }
    }

    public static void root(int clip, double t, double[] r, double lean) {
        switch (clip) {
            case ClipSet.PILE_BRACE -> {
                double k = load(t);
                r[0] -= 2.5 + 1.5 * k;
                r[1] -= 32 - 0.4 * lean + 6 * k;
                r[2] += 3 * Math.sin(t * TAU);
            }
            case ClipSet.PILE_CLIMB -> {
                HuntClips.root(ClipSet.CLAMBER, t, r, lean);
                // Up a slope: tipped back a little from the flat clamber.
                r[1] += 12;
            }
            case ClipSet.PILE_CREST -> {
                r[1] -= 96 - 0.3 * lean;
                r[2] += 7 * Math.sin(t * TAU);
                r[3] += 5 * Math.sin(t * TAU * 2);
            }
            case ClipSet.PILE_DROP -> {
                r[0] -= keys(t, DROP_T, new double[]{0, 0, 4, 2.5, 0});
                r[1] -= keys(t, DROP_T, new double[]{100, 75, 40, 12, 0}) - 0.3 * lean;
                r[2] += 8 * Math.sin(t * Math.PI);
            }
            default -> { }
        }
    }
}
