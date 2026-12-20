package com.jams.relicforge.core.bake;

/**
 * The clips BodyAnimator has no source for (horde rework W1): standing life, twitches, a climb, a flinch and a fall,
 * written as small tables of turns per part role so they carry over the crowd figure's motion
 * (client.horde.HordeClient.body: sway about 0.06 rad, weight shifts, a slump with hanging arms, a drooped head, a
 * jerk of the head or an arm, arms raised to climb). Degrees, added to the standing pose; X + turns a limb forward and
 * a trunk or head back (nose up), as BodyAnimator's offsets do.
 */
final class ClipAuthoring {
    private ClipAuthoring() {}

    private static final double TAU = Math.PI * 2;

    /** Whether {@code clip} is authored here (else it is sampled from BodyAnimator). */
    static boolean authored(int clip) {
        return switch (clip) {
            case ClipSet.IDLE_STAND, ClipSet.IDLE_SWAY, ClipSet.IDLE_SLUMP, ClipSet.IDLE_LEAN, ClipSet.CLIMB, ClipSet.HIT,
                 ClipSet.FALL, ClipSet.TWITCH_HEAD, ClipSet.TWITCH_ARM -> true;
            default -> HuntClips.authored(clip);
        };
    }

    /**
     * Adds the clip's turns for a part of {@code role} at time {@code t} (0..1 through the clip) to {@code o} (x, y, z).
     */
    static void part(int clip, byte role, double t, double[] o, boolean hasChest, double lean) {
        // The trunk bends at the chest (the hips carry the legs, so bending there would tip them too). A figure with one
        // trunk part bends that.
        if (!hasChest && role == BakedBody.TORSO) {
            double[] extra = new double[3];
            body(clip, BakedBody.CHEST, t, extra, lean);
            for (int a = 0; a < 3; a++) o[a] += extra[a];
        }
        body(clip, role, t, o, lean);
    }

    private static void body(int clip, byte role, double t, double[] o, double lean) {
        if (HuntClips.authored(clip)) {
            HuntClips.part(clip, role, t, o, lean);
            return;
        }
        double s = Math.sin(t * TAU), c = Math.cos(t * TAU);
        int side = BakedBody.side(role);
        boolean upperArm = role == BakedBody.ARM_UPPER_L || role == BakedBody.ARM_UPPER_R;
        boolean lowerArm = role == BakedBody.ARM_LOWER_L || role == BakedBody.ARM_LOWER_R;
        boolean upperLeg = role == BakedBody.LEG_UPPER_L || role == BakedBody.LEG_UPPER_R;
        boolean lowerLeg = role == BakedBody.LEG_LOWER_L || role == BakedBody.LEG_LOWER_R;
        switch (clip) {
            case ClipSet.IDLE_STAND -> {
                // Breathing and a slow loll of the head.
                if (role == BakedBody.TORSO) o[0] += s * 1.2;
                if (role == BakedBody.CHEST) o[0] += Math.sin(t * TAU + 0.6) * 0.8;
                if (role == BakedBody.HEAD) o[2] += s * 2.5;
                if (upperArm) o[0] += Math.sin(t * TAU + 0.4) * 1.5;
            }
            case ClipSet.IDLE_SWAY -> {
                // Swaying on its feet (HordeClient: sway +-0.06 rad on the trunk, twice that on the head, half on the arms).
                if (role == BakedBody.CHEST) o[0] += s * 3.4;
                if (role == BakedBody.HEAD) o[2] += s * 6.9;
                if (upperArm) {
                    o[0] += s * 1.7;
                    o[2] += side * c * 2;
                }
            }
            case ClipSet.IDLE_SLUMP -> {
                // A sag on top of the body's own posture (R3 round 2: the posture carries the hunch and the arm carriage, so
                // this stays small: a 30 degree slump and arms dropped 55 put every resting body in one bent-over pose,
                // arms swung behind it), head drooped a little more, still swaying a little.
                if (role == BakedBody.CHEST) o[0] -= 6 + s * 1.5;
                if (upperArm) o[0] -= 4 - s * 1.5;
                if (lowerArm) o[0] -= 3;
                if (role == BakedBody.HEAD) {
                    o[0] -= 6;
                    o[2] += s * 4;
                }
            }
            case ClipSet.IDLE_LEAN -> {
                // Weight on one hip, the trunk counter-leaning, the head lolled over, one arm hanging lower.
                if (role == BakedBody.CHEST) o[2] -= 7 + s;
                if (role == BakedBody.HEAD) o[2] += 10 + s * 2;
                // (Arms only a little lower: the posture's carriage already says how they hang.)
                if (role == BakedBody.ARM_UPPER_L) o[0] -= 5;
                if (role == BakedBody.ARM_UPPER_R) o[0] -= 2 - s;
            }
            case ClipSet.CLIMB -> {
                // Clawing up a pile: arms reaching high in turn, legs stepping, trunk bent in, head up.
                if (upperArm) o[0] += 75 + side * 25 * s;
                if (lowerArm) o[0] -= 20 + 15 * Math.max(0, side * s);
                if (upperLeg) o[0] -= side * 25 * s;
                if (lowerLeg) o[0] -= 30 * Math.max(0, -side * s);
                if (role == BakedBody.CHEST) o[0] -= 12;
                if (role == BakedBody.HEAD) o[0] += 15;
            }
            case ClipSet.HIT -> {
                // A flinch: snapped back and out, then easing home.
                double e = t < 0.15 ? t / 0.15 : Math.pow(1 - (t - 0.15) / 0.85, 2);
                if (role == BakedBody.CHEST) o[0] += 18 * e;
                if (role == BakedBody.HEAD) {
                    o[0] += 18 * e;
                    o[1] += 10 * e;
                }
                if (upperArm) {
                    o[0] -= 12 * e;
                    o[2] += side * 24 * e;
                }
            }
            case ClipSet.FALL -> {
                // Going down on its face: arms thrown out ahead, head craning up.
                double e = t * t * (3 - 2 * t);
                if (upperArm) o[0] += 60 * e;
                if (role == BakedBody.HEAD) o[0] += 25 * e;
                if (upperLeg) o[0] -= 8 * e;
            }
            case ClipSet.TWITCH_HEAD -> {
                // A jerk of the head aside and back, then still until the loop comes round (HordeClient: 0.5 rad).
                double e = t < 0.3 ? Math.sin(Math.PI * t / 0.3) : 0;
                if (role == BakedBody.HEAD) {
                    o[1] += 28.6 * e;
                    o[2] += 14 * e;
                }
            }
            case ClipSet.TWITCH_ARM -> {
                // A flick of the left arm back (HordeClient: 0.9 rad), then still.
                double e = t < 0.3 ? Math.sin(Math.PI * t / 0.3) : 0;
                // (Out more than back, so an arm already hanging doesn't swing behind the body.)
                if (role == BakedBody.ARM_UPPER_L) {
                    o[0] -= 6 * e;
                    o[2] -= 32 * e;
                }
                if (role == BakedBody.ARM_LOWER_L) o[0] += 20 * e;
            }
            default -> { }
        }
    }

    /** The clip's root channel at {@code t}: y shift (pixels), pitch, roll, yaw (degrees), into {@code r}. */
    static void root(int clip, double t, double[] r, double lean) {
        if (HuntClips.authored(clip)) {
            HuntClips.root(clip, t, r, lean);
            return;
        }
        double s = Math.sin(t * TAU);
        switch (clip) {
            case ClipSet.IDLE_STAND -> r[2] += Math.sin(t * TAU + 1.1) * 1.5;
            // Weight shifting side to side (HordeClient: 0.07 rad).
            case ClipSet.IDLE_SWAY -> r[2] += Math.cos(t * TAU) * 4;
            case ClipSet.IDLE_SLUMP -> r[0] -= 0.5;
            case ClipSet.IDLE_LEAN -> r[2] += 4 + s;
            case ClipSet.CLIMB -> {
                r[1] -= 10;
                r[0] += Math.abs(s) * 1.5;
            }
            case ClipSet.FALL -> {
                double e = t * t * (3 - 2 * t);
                r[1] -= 84 * e;
                r[0] -= 1.5 * e;
            }
            case ClipSet.HIT -> {
                double e = t < 0.15 ? t / 0.15 : Math.pow(1 - (t - 0.15) / 0.85, 2);
                r[1] += 5 * e;
            }
            default -> { }
        }
    }
}
