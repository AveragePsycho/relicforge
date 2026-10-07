package com.jams.relicforge.core.visual;

/**
 * The numbers behind a bent-air shockwave (client side, rf79): a shell of compressed air that races
 * out from a blast and bends whatever is seen through it, strongest at the start and gone by the
 * time it reaches its radius. The screen shader draws it; this decides where the shell is and how
 * hard it bends at each moment. Ticks throughout; distances in blocks.
 */
public final class AirWave {
    private AirWave() {}

    /** Every wave takes at least this long; bigger ones add {@link #TICKS_PER_BLOCK} per block of radius. */
    public static final float BASE_TICKS = 5f;
    public static final float TICKS_PER_BLOCK = 0.9f;
    /** The shell starts this far out, so it never sits on the camera of whoever cast it. */
    public static final float START_RADIUS = 0.4f;
    /** Ticks to reach full strength: a snap, not a fade in. */
    public static final float ATTACK_TICKS = 1.5f;

    /** How long a wave of {@code radius} lasts, in ticks. */
    public static float life(float radius) {
        return BASE_TICKS + TICKS_PER_BLOCK * Math.max(0, radius);
    }

    /** How far the shell has travelled {@code age} ticks in: fast at first, easing as it spends itself. */
    public static float radius(float age, float radius) {
        float t = progress(age, radius);
        float eased = 1 - (1 - t) * (1 - t);
        return START_RADIUS + (Math.max(radius, START_RADIUS) - START_RADIUS) * eased;
    }

    /** Thickness of the bent band: thin and sharp near the blast, wider and softer as it spreads. */
    public static float thickness(float age, float radius) {
        return 0.25f + 0.07f * radius(age, radius);
    }

    /** How hard the air bends, from 0 to {@code strength}; zero before it starts and once it is spent. */
    public static float strength(float age, float radius, float strength) {
        if (age < 0 || age >= life(radius)) return 0;
        float attack = Math.min(1, age / ATTACK_TICKS);
        float decay = (float) Math.pow(1 - progress(age, radius), 1.4);
        return strength * attack * decay;
    }

    public static boolean done(float age, float radius) {
        return age >= life(radius);
    }

    private static float progress(float age, float radius) {
        return Math.max(0, Math.min(1, age / life(radius)));
    }
}
