package com.jams.relicforge.core.archivist.setpieces;

import java.util.Set;

/**
 * Act 3 as the client last heard it ({@code archivist.setpieces.ReturnPacket}): who is Ascended (by entity id), the set
 * piece on and how far it has come, and where it is happening. The giant figures are drawn from it
 * ({@code client.archivist.setpieces}); the sky's part of the finale can read it too.
 *
 * <p>{@link #points} by set piece: the Fingers, laid out by the {@code F_} indices below; the Rim,
 * the two holds {x0, z0, x1, z1}; the Falling Sky, the tear {x, z, 0} then each pinned limb {arm, x, y, z}; the Wheels
 * and the Heart, the tear {x, z} and the ring on's floor y. {@link #freed} is which arms the Return has freed, by bit:
 * they hang gold from their hubs again whatever order they came free in.
 */
public final class ReturnClient {
    private ReturnClient() {}

    /** The Fingers' points: what the finger is doing and where (fixed point, x {@link #FIX}), the beat, the attacks. */
    public static final int F_STATE = 0, F_ARM = 1, F_KX = 2, F_KY = 3, F_KZ = 4, F_YAW = 5, F_BUCK = 6, F_AGE = 7, F_BEAT = 8, F_FLAGS = 9,
            F_STARE = 10, F_STARE_AGE = 11, F_SX0 = 12, F_SZ0 = 13, F_SX1 = 14, F_SZ1 = 15, F_LOOK_X = 16, F_LOOK_Y = 17, F_LOOK_Z = 18,
            F_LOOK_AGE = 19, F_LEAN_AGE = 20, F_FLINCH_AGE = 21, F_SWAT_ID = 22, F_GRIP_ID = 23, F_GROUND = 24, F_SWAT_AGE = 25, F_LEN = 26;
    /** Flags in {@link #F_FLAGS}. */
    public static final int PINNED = 1, STAGGERED = 2, FLICK_WARN = 4, SWATTING = 8, LEANING = 16;
    /** Fixed point for positions, and for the yaw. */
    public static final int FIX = 8, YAW_FIX = 10000;

    private static volatile Set<Integer> ascended = Set.of();
    /** When the last packet came (wall clock, ms), so ages in it can be run on. */
    private static volatile long receivedAt;
    private static volatile int piece = -1;
    private static volatile float progress;
    private static volatile int[] points = new int[0];
    private static volatile int freed;
    /** Bumped whenever {@link #ascended} changes, so the client can resize whoever changed. */
    private static volatile int version;

    public static void set(int[] ids, int piece, float progress, int[] points, int freed) {
        Set<Integer> s = new java.util.HashSet<>();
        for (int id : ids) s.add(id);
        if (!s.equals(ascended)) version++;
        ascended = Set.copyOf(s);
        ReturnClient.piece = piece;
        ReturnClient.progress = progress;
        ReturnClient.points = points.clone();
        ReturnClient.freed = freed;
        receivedAt = System.currentTimeMillis();
    }

    /** Ticks since the last packet came (so an age it carried can be run on). */
    public static float since() {
        return receivedAt == 0 ? 0 : (System.currentTimeMillis() - receivedAt) / 50f;
    }

    public static boolean ascended(int entityId) {
        return ascended.contains(entityId);
    }

    public static Set<Integer> ascended() {
        return ascended;
    }

    public static int version() {
        return version;
    }

    /** The set piece on, or null when the Return isn't. */
    public static SetPiece piece() {
        int p = piece;
        return p < 0 || p >= SetPiece.values().length ? null : SetPiece.values()[p];
    }

    public static float progress() {
        return progress;
    }

    public static int[] points() {
        return points.clone();
    }

    /** Which arms the Return has freed, by bit (arm 0 is bit 0); 0 when the Return isn't on. */
    public static int freed() {
        return freed;
    }

    /** Whether arm {@code arm} has been freed in the Return. */
    public static boolean freed(int arm) {
        return arm >= 0 && arm < 31 && (freed >> arm & 1) != 0;
    }

    public static void clear() {
        set(new int[0], -1, 0, new int[0], 0);
    }
}
