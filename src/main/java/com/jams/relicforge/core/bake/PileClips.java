package com.jams.relicforge.core.bake;

/**
 * Pile-ups (round 7 B1, Jams 2026-12-20: "animations for them piling up to get over walls"): a heap made of bodies.
 * Jams OK'd the look 2026-12-20 (after v2 kept bodies out of the wall, {@link PileRoom}). Roles, from the sim:
 * <ul>
 *   <li>PILE_BRACE: at the base, pressed to the wall or the body ahead, arms straight up it, looking up, knees giving
 *   each time it is stepped on (a loop by time).</li>
 *   <li>PILE_CLIMB: on top of others, hauling itself up a steep heap: the clamber far more upright, hands reaching up
 *   hand over hand, a leg kicking for a foothold (by distance, like the clamber).</li>
 *   <li>PILE_CREST: hauls up the face by the top edge, swings belly-down onto the top, drapes over the far side clawing
 *   down it, legs kicking up behind (a one-shot; {@link PileRoom} says where the sim holds the body meanwhile).</li>
 *   <li>PILE_DROP: slides off the far edge still prone, then over and down, hands catching the ground, then up (a
 *   one-shot).</li>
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

    private static final double[] DROP_T = {0, PileRoom.DROP_SLIDE, 0.55, 0.8, 1};
    private static final double[] CREST_T = {0, 0.2, PileRoom.HAUL_END, PileRoom.SWING_END, 0.8, 1};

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
                // Pressed close to the wall (or the back ahead), arms straight up it, head tucked, knees bent under the load.
                double k = load(t);
                if (chest) o[0] += 6 - 4 * k;
                if (head) {
                    o[0] += 22 - 10 * k;
                    o[1] += 6 * Math.sin(t * TAU + 1);
                }
                if (upperArm) {
                    o[0] += 168 + 5 * Math.sin(t * TAU + sp) - 6 * k;
                    o[2] += side * 14;
                }
                if (lowerArm) o[0] += 8 + 10 * k;
                if (upperLeg) o[0] += 10 + 8 * k;
                if (lowerLeg) o[0] -= 18 + 14 * k;
            }
            case ClipSet.PILE_CLIMB -> {
                // Up a steep heap: leaning in, hands reaching up hand over hand, a foot kicking for purchase each step.
                HuntClips.part(ClipSet.CLAMBER, role, t, o, lean);
                if (upperArm) o[0] += 75 + 14 * Math.sin(t * TAU + sp);
                if (lowerArm) o[0] += 0;
                double kick = Math.max(0, Math.sin((t + (side < 0 ? 0 : 0.5)) * TAU));
                if (upperLeg) o[0] += 22;
                if (lowerLeg) o[0] -= 20 + 25 * kick;
                if (head) o[0] += 35;
                if (chest) o[0] += 15;
            }
            case ClipSet.PILE_CREST -> {
                // One-shot: hauls up the face by the top edge (to HAUL_END), swings belly-down onto the top (to SWING_END),
                // then drapes over the far side clawing down it, legs kicking up behind.
                double claw = smooth((t - 0.72) / 0.12);
                if (chest) o[0] -= keys(t, CREST_T, new double[]{-6, -6, -2, -10, 30, 34}) + 5 * claw * Math.sin(t * TAU * 4);
                if (head) {
                    o[0] += keys(t, CREST_T, new double[]{38, 40, 25, 35, 30, 32});
                    o[1] += 10 * claw * Math.sin(t * TAU * 2);
                }
                if (upperArm) {
                    o[0] += keys(t, CREST_T, new double[]{174, 170, 160, 165, 128, 125}) + 24 * claw * Math.sin(t * TAU * 3 + sp);
                    o[2] += side * 12;
                }
                if (lowerArm) o[0] += keys(t, CREST_T, new double[]{4, 12, 25, 10, 15, 15}) + 35 * claw * Math.max(0, Math.sin(t * TAU * 3 + sp + 1.2));
                double kick = Math.sin(t * TAU * 4 + sp);
                double haul = 1 - smooth((t - PileRoom.HAUL_END) / 0.1);
                // Scrabbling at the face on the haul; prone, thighs only ever lift (X <= 0 lifts a prone leg).
                if (upperLeg) o[0] += haul * (25 + 22 * kick) + (1 - haul) * (-10 - 22 * Math.max(0, kick));
                if (lowerLeg) o[0] -= haul * (35 + 25 * Math.max(0, kick)) + (1 - haul) * (35 + 40 * Math.max(0, -kick));
            }
            case ClipSet.PILE_DROP -> {
                // Slides off the far edge still prone (to DROP_SLIDE), then over and down, hands catching, then up.
                if (chest) o[0] -= keys(t, DROP_T, new double[]{34, 26, 20, 12, 0});
                if (head) o[0] += keys(t, DROP_T, new double[]{32, 30, 10, 5, 0});
                if (upperArm) o[0] += keys(t, DROP_T, new double[]{125, 130, 70, 30, 0}) + 6 * side * Math.sin(t * 9);
                if (lowerArm) o[0] += keys(t, DROP_T, new double[]{15, 5, 55, 20, 0});
                if (upperLeg) o[0] += keys(t, DROP_T, new double[]{-10, -12, 70, 45, 0}) + (side < 0 ? 0 : 10 * Math.sin(t * Math.PI));
                if (lowerLeg) o[0] -= keys(t, DROP_T, new double[]{40, 30, 95, 60, 0});
            }
            default -> { }
        }
    }

    public static void root(int clip, double t, double[] r, double lean) {
        switch (clip) {
            case ClipSet.PILE_BRACE -> {
                double k = load(t);
                r[0] -= 1.5 + 1.5 * k;
                r[1] -= 2 + 3 * k - 0.3 * lean;
                r[2] += 3 * Math.sin(t * TAU);
            }
            case ClipSet.PILE_CLIMB -> {
                HuntClips.root(ClipSet.CLAMBER, t, r, lean);
                // A steep heap: far more upright than the flat clamber.
                r[1] += 50;
            }
            case ClipSet.PILE_CREST -> {
                r[1] -= keys(t, CREST_T, new double[]{-4, -6, -2, 88, 93, 94}) - 0.4 * lean;
                r[2] += 6 * Math.sin(t * TAU * 2);
                r[3] += 4 * Math.sin(t * TAU * 3);
            }
            case ClipSet.PILE_DROP -> {
                r[0] -= keys(t, DROP_T, new double[]{0, 0, 4, 2.5, 0});
                r[1] -= keys(t, DROP_T, new double[]{94, 98, 40, 12, 0}) - 0.4 * lean * (1 - keys(t, DROP_T, new double[]{0, 0, 1, 1, 1}));
                r[2] += 8 * Math.sin(t * Math.PI);
            }
            default -> { }
        }
    }
}
