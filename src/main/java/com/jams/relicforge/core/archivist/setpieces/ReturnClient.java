package com.jams.relicforge.core.archivist.setpieces;

import java.util.Set;

/**
 * Act 3 as the client last heard it ({@code archivist.setpieces.ReturnPacket}): who is Ascended (by entity id), the set
 * piece on and how far it has come, and where it is happening. The giant figures are drawn from it
 * ({@code client.archivist.setpieces}); the sky's part of the finale can read it too.
 *
 * <p>{@link #points} by set piece: the Reach, the wrist {x, y, z}; the Rim, the two holds {x0, z0, x1, z1}; the Falling
 * Sky and the Wheels and the Heart, the tear {x, z} and the ring on's floor y.
 */
public final class ReturnClient {
    private ReturnClient() {}

    private static volatile Set<Integer> ascended = Set.of();
    private static volatile int piece = -1;
    private static volatile float progress;
    private static volatile int[] points = new int[0];
    /** Bumped whenever {@link #ascended} changes, so the client can resize whoever changed. */
    private static volatile int version;

    public static void set(int[] ids, int piece, float progress, int[] points) {
        Set<Integer> s = new java.util.HashSet<>();
        for (int id : ids) s.add(id);
        if (!s.equals(ascended)) version++;
        ascended = Set.copyOf(s);
        ReturnClient.piece = piece;
        ReturnClient.progress = progress;
        ReturnClient.points = points.clone();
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

    public static void clear() {
        set(new int[0], -1, 0, new int[0]);
    }
}
