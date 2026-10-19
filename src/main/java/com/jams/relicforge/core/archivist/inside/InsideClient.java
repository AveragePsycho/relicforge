package com.jams.relicforge.core.archivist.inside;

/**
 * What the client knows of the fight inside the Archivist (synced by {@code archivist.inside.InsidePacket}): which of
 * ring one's districts are won back and which great eyes are open, for the sky outside and in; batteries lit and how
 * many the spoke needs, for the HUD; whether the spoke is open; and when this player was Marked. Pure holder.
 */
public final class InsideClient {
    private InsideClient() {}

    private static int clean, eyes, lit, needs;
    private static boolean spoke;
    private static long markedUntil, whiteFrom, whiteUntil;
    private static float[] batteries = new float[0];

    public static void set(int cleanMask, int eyeMask, int litNow, int spokeNeeds, boolean spokeOpen, float[] charge) {
        clean = cleanMask;
        eyes = eyeMask;
        lit = litNow;
        needs = spokeNeeds;
        spoke = spokeOpen;
        batteries = charge == null ? new float[0] : charge.clone();
    }

    /** Marked for {@code ticks} more (0: not). */
    public static void marked(int ticks) {
        markedUntil = ticks <= 0 ? 0 : System.currentTimeMillis() + ticks * 50L;
    }

    /** A white fade over the view for {@code ticks} (boarding, the way home). */
    public static void white(int ticks) {
        if (ticks <= 0) return;
        whiteFrom = System.currentTimeMillis();
        whiteUntil = whiteFrom + ticks * 50L;
    }

    /** How white the view is now, 0..1: up quickly, held, then away. */
    public static float white() {
        long now = System.currentTimeMillis();
        if (now >= whiteUntil || whiteUntil <= whiteFrom) return 0;
        float t = (now - whiteFrom) / (float) (whiteUntil - whiteFrom);
        return t < 0.3f ? t / 0.3f : t > 0.75f ? (1 - t) / 0.25f : 1;
    }

    public static int cleanMask() {
        return clean;
    }

    public static int eyeMask() {
        return eyes;
    }

    public static int lit() {
        return lit;
    }

    public static int needs() {
        return needs;
    }

    public static boolean spokeOpen() {
        return spoke;
    }

    /** Battery charges round the ring, district by district (three each). */
    public static float[] batteries() {
        return batteries;
    }

    public static boolean marked() {
        return System.currentTimeMillis() < markedUntil;
    }

    public static void clear() {
        set(0, 0, 0, 0, false, null);
        markedUntil = 0;
        whiteUntil = 0;
    }
}
