package com.jams.relicforge.core.crowd.hero;

/**
 * Keeps a hero's arms and head out of walls and ceilings (horde rework W6), without a collision solve: a few probe
 * points are tested against solid blocks for each of a handful of fixed steps, and the smallest step that clears them
 * is eased in. An arm's step is the share of the way its upper arm turns from the clip's pose toward hanging down
 * against the body; the head's is that share of {@link #HEAD_MAX} degrees of pitching down.
 */
public final class ArmClear {
    private ArmClear() {}

    /** Step 0 is the clip's own pose; the 5 after it fold the limb in further. */
    public static final float[] STEPS = {0, 0.2f, 0.4f, 0.6f, 0.8f, 1f};
    /** How far the head pitches down at the last step, degrees. */
    public static final float HEAD_MAX = 50;
    /** A step's whole range is eased over this many ticks. */
    public static final float EASE_TICKS = 4;

    /** Probes a step: true when every probe of the limb, folded in by that step, is clear. */
    public interface Probe {
        boolean clear(int limb, int step);
    }

    /** The smallest step that clears limb's probes (the last if none does). */
    public static int pick(Probe probe, int limb) {
        for (int k = 0; k < STEPS.length - 1; k++) if (probe.clear(limb, k)) return k;
        return STEPS.length - 1;
    }

    /** Moves cur toward target at a whole step range per {@link #EASE_TICKS}; dt in ticks. */
    public static float ease(float cur, float target, float dt) {
        float max = Math.max(0, dt) / EASE_TICKS;
        float d = target - cur;
        if (d > max) return cur + max;
        if (d < -max) return cur - max;
        return target;
    }
}
