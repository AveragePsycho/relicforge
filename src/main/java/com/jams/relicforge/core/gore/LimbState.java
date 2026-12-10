package com.jams.relicforge.core.gore;

/**
 * A creature's whole limb state packed in one long, the only thing about its limbs that clients are sent: a byte
 * a limb, up to {@link #MAX} limbs. Bits 0-1 the stage (0 whole, 1 hurt, 2 broken, 3 gone), 2-5 the {@link WoundFamily}
 * of the blow that last raised it, 6-7 the side it was hit from ({@link #FRONT}..{@link #RIGHT}), so every client
 * carves the same wound.
 */
public final class LimbState {
    private LimbState() {}

    public static final int MAX = 8;
    public static final int WHOLE = 0, HURT = 1, BROKEN = 2, GONE = 3;
    public static final int FRONT = 0, BACK = 1, LEFT = 2, RIGHT = 3;

    public static int stage(long state, int limb) {
        return (int) (state >>> (limb * 8)) & 3;
    }

    public static WoundFamily family(long state, int limb) {
        return WoundFamily.of((int) (state >>> (limb * 8 + 2)) & 15);
    }

    public static int side(long state, int limb) {
        return (int) (state >>> (limb * 8 + 6)) & 3;
    }

    public static long with(long state, int limb, int stage, WoundFamily family, int side) {
        long b = (stage & 3) | ((long) (family.ordinal() & 15) << 2) | ((long) (side & 3) << 6);
        long mask = 0xFFL << (limb * 8);
        return (state & ~mask) | (b << (limb * 8));
    }

    /** The worst stage of any limb. */
    public static int worst(long state) {
        int w = 0;
        for (int i = 0; i < MAX; i++) w = Math.max(w, stage(state, i));
        return w;
    }
}
