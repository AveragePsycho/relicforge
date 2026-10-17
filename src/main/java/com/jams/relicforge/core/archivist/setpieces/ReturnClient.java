package com.jams.relicforge.core.archivist.setpieces;

import java.util.Set;

/**
 * Act 3 as the client last heard it ({@code archivist.setpieces.ReturnPacket}): who is Ascended (by entity id), the set
 * piece on and how far it has come, and where it is happening. The giant figures are drawn from it
 * ({@code client.archivist.setpieces}); the sky's part of the finale can read it too.
 *
 * <p>{@link #points} by set piece: the Reach, the wrist {x, y, z} and the arm it is (0-5, the sky's hub order); the Rim,
 * the two holds {x0, z0, x1, z1}; the Falling Sky, the tear {x, z, 0} then each pinned limb {arm, x, y, z}; the Wheels
 * and the Heart, the tear {x, z} and the ring on's floor y. {@link #freed} is which arms the Return has freed, by bit:
 * they hang gold from their hubs again whatever order they came free in.
 */
public final class ReturnClient {
    private ReturnClient() {}

    private static volatile Set<Integer> ascended = Set.of();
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
