package com.jams.relicforge.core.bake;

/**
 * The hunting Bloomed's motion (animation thread A2, Jams 2026-12-20: "more desperate zombie movement, scrambling
 * towards the player and generally being more scary"). Written as turns per part role, like {@link ClipAuthoring}, so
 * they bake into a rig's shared clips; public so a live drawer (BodyAnimator for near entities) can play the same moves.
 *
 * <p>Degrees, added to the standing pose. X + turns a limb forward and a trunk or head back (nose up); Z side x + swings
 * a limb out. Root: y shift (pixels), pitch (- tips forward), roll, yaw. A moving clip's t (0..1) is one stride pair;
 * the left leg leads at t = 0.
 *
 * <ul>
 *   <li>HUNT: a lurching walk at the target. Trunk pitched at it, head craned to keep its eyes on you, both arms held
 *   out and clawing in turn; one step quick, the other heavy, the body dropping and rolling onto it.</li>
 *   <li>HUNT_DRAG: the same lurch with one arm reaching and the other hanging dead, a dragged foot, the head cocked.</li>
 *   <li>SCRAMBLE: the desperate run. Pitched hard forward, arms flailing and clawing ahead instead of pumping, big
 *   uneven strides, the head shaking.</li>
 *   <li>SCRAMBLE_LOW: a stooped, ape-like run, hands pawing at the ground ahead.</li>
 *   <li>CLAMBER: up a pile or over a wall on hands and feet.</li>
 *   <li>CLAW_CRAWL: the legless dragging itself at you hand over hand, heaving its trunk with each pull.</li>
 *   <li>STUMBLE (one-shot, additive): a knee gives, it pitches forward, arms thrown out, and is up again in stride.</li>
 *   <li>ALERT_SNAP (one-shot, additive): the head and shoulders jerk up when it notices you.</li>
 *   <li>LUNGE (one-shot, additive): arms flung wide, the whole body launched forward, arms clamping shut.</li>
 * </ul>
 */
public final class HuntClips {
    private HuntClips() {}

    private static final double TAU = Math.PI * 2;

    public static boolean authored(int clip) {
        return switch (clip) {
            case ClipSet.HUNT, ClipSet.HUNT_DRAG, ClipSet.SCRAMBLE, ClipSet.SCRAMBLE_LOW, ClipSet.CLAMBER, ClipSet.CLAW_CRAWL,
                 ClipSet.STUMBLE, ClipSet.ALERT_SNAP, ClipSet.LUNGE -> true;
            default -> false;
        };
    }

    /** One step quick, the next heavy: time through the stride bent so the left leg's swing is rushed. */
    private static double lurch(double t, double k) {
        return t + k * Math.sin(t * TAU) / TAU;
    }

    private static double pos(double v) {
        return v > 0 ? v : 0;
    }

    /** 0..1 in fast, then easing home: the shape of a jolt that peaks at {@code peak}. */
    private static double jolt(double t, double peak) {
        if (t < peak) return Math.sin(Math.PI / 2 * t / peak);
        double u = (t - peak) / (1 - peak);
        return (1 - u) * (1 - u);
    }

    private static double smooth(double e) {
        e = e < 0 ? 0 : e > 1 ? 1 : e;
        return e * e * (3 - 2 * e);
    }

    /** Adds the clip's turns for a part of {@code role} at {@code t} to {@code o}. */
    public static void part(int clip, byte role, double t, double[] o) {
        int side = BakedBody.side(role);
        boolean upperArm = role == BakedBody.ARM_UPPER_L || role == BakedBody.ARM_UPPER_R;
        boolean lowerArm = role == BakedBody.ARM_LOWER_L || role == BakedBody.ARM_LOWER_R;
        boolean upperLeg = role == BakedBody.LEG_UPPER_L || role == BakedBody.LEG_UPPER_R;
        boolean lowerLeg = role == BakedBody.LEG_LOWER_L || role == BakedBody.LEG_LOWER_R;
        boolean chest = role == BakedBody.CHEST, head = role == BakedBody.HEAD;
        switch (clip) {
            case ClipSet.HUNT, ClipSet.HUNT_DRAG -> {
                boolean drag = clip == ClipSet.HUNT_DRAG;
                double u = lurch(t, drag ? 0.55 : 0.4);
                double phi = u * TAU + (side < 0 ? 0 : Math.PI);
                // The heavy step lands at u = 0.5 (the right foot): the trunk drops onto it harder than onto the left.
                double dipL = Math.pow(pos(Math.sin(u * TAU * 2 + Math.PI / 2)), 3) * (Math.cos(u * TAU) > 0 ? 0.5 : 1);
                if (chest) {
                    o[0] -= 22 + 8 * dipL;
                    o[1] += 6 * Math.sin(u * TAU);
                }
                if (head) {
                    o[0] += 24 + 6 * dipL + 3 * Math.sin(t * TAU * 3);
                    o[1] += 5 * Math.sin(t * TAU * 2 + 1);
                    if (drag) o[2] += 14;
                }
                boolean deadArm = drag && side > 0;
                if (upperArm) {
                    if (deadArm) {
                        // Hanging, swung by the lurch.
                        o[0] += 10 + 10 * Math.sin(u * TAU + 0.8);
                        o[2] += side * 4;
                    } else {
                        // Held out at you, one reaching on as the other claws back.
                        double reach = Math.sin(t * TAU + (side < 0 ? 0 : Math.PI));
                        o[0] += (drag ? 95 : 78) + 18 * reach;
                        o[2] += side * (6 + 6 * pos(-reach));
                        o[1] -= side * 6;
                    }
                }
                if (lowerArm) {
                    if (deadArm) o[0] += 4;
                    else o[0] += 10 + 40 * pos(-Math.sin(t * TAU + (side < 0 ? 0 : Math.PI)));   // curling to claw
                }
                boolean heavyLeg = drag ? side > 0 : side < 0;
                if (upperLeg) o[0] += (heavyLeg ? (drag ? 14 : 22) : 32) * Math.cos(phi);
                if (lowerLeg) o[0] -= (heavyLeg ? (drag ? 10 : 30) : 55) * pos(Math.sin(phi)) + 6;
            }
            case ClipSet.SCRAMBLE, ClipSet.SCRAMBLE_LOW -> {
                boolean low = clip == ClipSet.SCRAMBLE_LOW;
                double u = lurch(t, 0.35);
                double phi = u * TAU + (side < 0 ? 0 : Math.PI);
                double arm = u * TAU + (side < 0 ? Math.PI : 0) + 0.4;
                if (chest) {
                    o[0] -= (low ? 44 : 30) + 6 * Math.abs(Math.sin(u * TAU));
                    o[1] += 8 * Math.sin(u * TAU);
                }
                if (head) {
                    o[0] += (low ? 48 : 34) + 6 * Math.sin(t * TAU * 4 + 0.5);
                    o[1] += 7 * Math.sin(t * TAU * 3);
                    o[2] += 6 * Math.sin(t * TAU * 2 + 2);
                }
                if (upperArm) {
                    // Flailing and clawing ahead, not pumping at its sides.
                    o[0] += (low ? 95 : 72) + (low ? 40 : 52) * Math.cos(arm);
                    o[2] += side * (10 + 14 * pos(Math.sin(arm)));
                }
                if (lowerArm) o[0] += (low ? 10 : 30) + 40 * pos(Math.sin(arm));
                if (upperLeg) o[0] += (low ? 48 : 58) * Math.cos(phi) + (low ? 14 : 4);
                if (lowerLeg) o[0] -= (low ? 35 : 22) + 80 * pos(Math.sin(phi));
            }
            case ClipSet.CLAMBER -> {
                // Diagonal pairs, as an animal climbs: left hand with right foot.
                double phi = t * TAU + (side < 0 ? 0 : Math.PI);
                double arm = t * TAU + (side < 0 ? Math.PI : 0);
                if (chest) o[0] -= 8 + 4 * Math.sin(t * TAU * 2);
                if (head) {
                    o[0] += 58 + 5 * Math.sin(t * TAU * 2 + 1);
                    o[1] += 6 * Math.sin(t * TAU);
                }
                if (upperArm) {
                    o[0] += 118 + 38 * Math.cos(arm);
                    o[2] += side * 12;
                }
                if (lowerArm) o[0] += -15 + 45 * pos(-Math.sin(arm));
                if (upperLeg) o[0] += 50 + 30 * Math.cos(phi);
                if (lowerLeg) o[0] -= 55 + 35 * pos(Math.sin(phi));
            }
            case ClipSet.CLAW_CRAWL -> {
                double arm = t * TAU + (side < 0 ? 0 : Math.PI);
                double pull = Math.sin(arm);
                if (chest) {
                    o[0] += 10 * Math.abs(Math.sin(t * TAU));   // arching up with each haul
                    o[1] += 12 * Math.sin(t * TAU);
                }
                if (head) {
                    o[0] += 62 + 6 * Math.abs(Math.sin(t * TAU));
                    o[1] -= 8 * Math.sin(t * TAU);
                }
                if (upperArm) {
                    o[0] += 160 + 38 * Math.cos(arm);
                    o[2] += side * (8 + 10 * pos(pull));
                }
                if (lowerArm) o[0] += 5 + 40 * pos(-pull);
                if (upperLeg) o[0] -= 8 + 10 * Math.sin(t * TAU + (side < 0 ? 0 : Math.PI));
                if (lowerLeg) o[0] -= 10;
            }
            case ClipSet.STUMBLE -> {
                double e = jolt(t, 0.3);
                if (role == BakedBody.LEG_UPPER_L) o[0] += 25 * e;
                if (role == BakedBody.LEG_LOWER_L) o[0] -= 50 * e;
                if (role == BakedBody.LEG_UPPER_R) o[0] -= 15 * e;
                if (chest) o[0] -= 24 * e;
                if (head) o[0] += 18 * e;
                if (upperArm) {
                    o[0] += 35 * e;
                    o[2] += side * 28 * e;
                }
                if (lowerArm) o[0] -= 10 * e;
            }
            case ClipSet.ALERT_SNAP -> {
                // Rearing up, head thrown back then snapping down onto you, arms jerking up and out.
                double e = jolt(t, 0.12), late = jolt(t, 0.3);
                if (head) {
                    o[0] += 34 * e - 14 * late;
                    o[2] += 12 * e;
                }
                if (chest) o[0] += 16 * e;
                if (upperArm) {
                    o[0] += 45 * late;
                    o[2] += side * 22 * e;
                }
                if (lowerArm) o[0] += 45 * late;
            }
            case ClipSet.LUNGE -> {
                // Flung wide (0..0.3), launched (0.3..0.55), clamped shut and held (0.55..1).
                double wide = smooth(t / 0.3) * (1 - smooth((t - 0.3) / 0.25));
                double launch = smooth((t - 0.25) / 0.3) * (1 - smooth((t - 0.75) / 0.25));
                double clamp = smooth((t - 0.45) / 0.2) * (1 - smooth((t - 0.8) / 0.2));
                if (chest) o[0] += 10 * wide - 34 * launch;
                if (head) o[0] += 10 * wide + 30 * launch;
                if (upperArm) {
                    o[0] += 55 * wide + 105 * launch;
                    o[2] += side * (48 * wide - 18 * clamp);
                    o[1] += side * 14 * clamp;
                }
                if (lowerArm) o[0] += 15 * wide + 55 * clamp;
                if (role == BakedBody.LEG_UPPER_L) o[0] += 40 * launch;
                if (role == BakedBody.LEG_LOWER_L) o[0] -= 30 * launch;
                if (role == BakedBody.LEG_UPPER_R) o[0] -= 35 * launch;
                if (role == BakedBody.LEG_LOWER_R) o[0] -= 20 * launch;
            }
            default -> { }
        }
    }

    /** The clip's root channel at {@code t} into {@code r}: y (pixels), pitch, roll, yaw. */
    public static void root(int clip, double t, double[] r) {
        switch (clip) {
            case ClipSet.HUNT, ClipSet.HUNT_DRAG -> {
                boolean drag = clip == ClipSet.HUNT_DRAG;
                double u = lurch(t, drag ? 0.55 : 0.4);
                double dip = Math.pow(pos(Math.sin(u * TAU * 2 + Math.PI / 2)), 3) * (Math.cos(u * TAU) > 0 ? 0.5 : 1);
                r[0] -= 1.2 * dip;
                r[1] -= 5;
                r[2] += (drag ? 9 : 6) * Math.sin(u * TAU);
                r[3] += 5 * Math.sin(u * TAU);
            }
            case ClipSet.SCRAMBLE, ClipSet.SCRAMBLE_LOW -> {
                double u = lurch(t, 0.35);
                r[0] += 1.6 * Math.abs(Math.cos(u * TAU)) - (clip == ClipSet.SCRAMBLE_LOW ? 0.6 : 1.2);
                r[1] -= clip == ClipSet.SCRAMBLE_LOW ? 12 : 8;
                r[2] += 5 * Math.sin(u * TAU);
                r[3] += 7 * Math.sin(u * TAU);
            }
            case ClipSet.CLAMBER -> {
                r[0] += 5 + Math.abs(Math.sin(t * TAU)) * 1.5;
                r[1] -= 55;
                r[2] += 6 * Math.sin(t * TAU);
            }
            case ClipSet.CLAW_CRAWL -> {
                r[0] += 0.8 * Math.abs(Math.sin(t * TAU));
                r[1] -= 72 - 5 * Math.abs(Math.sin(t * TAU));
                r[2] += 6 * Math.sin(t * TAU);
                r[3] += 8 * Math.sin(t * TAU);
            }
            case ClipSet.STUMBLE -> {
                double e = jolt(t, 0.3);
                r[0] -= 2.5 * e;
                r[1] -= 12 * e;
                r[2] -= 8 * e;
            }
            case ClipSet.ALERT_SNAP -> {
                r[0] += 0.8 * jolt(t, 0.12);
                r[2] += 5 * jolt(t, 0.12);
            }
            case ClipSet.LUNGE -> {
                double wide = smooth(t / 0.3) * (1 - smooth((t - 0.3) / 0.25));
                double launch = smooth((t - 0.25) / 0.3) * (1 - smooth((t - 0.75) / 0.25));
                r[0] += 1.5 * launch - 1 * wide;
                r[1] += 4 * wide - 22 * launch;
            }
            default -> { }
        }
    }
}
