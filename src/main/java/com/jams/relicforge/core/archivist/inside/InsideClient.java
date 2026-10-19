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
    /** Taken ground grafted onto ring one, as the sky's mesh wants it ({@code WitnessMesh.Look.grafts}: ring, f, across, radius). */
    private static float[][] grafts = new float[0][];

    /** Grafts as {r, z, radius} triples in blocks. */
    public static void grafts(int[] rzr) {
        int n = rzr == null ? 0 : rzr.length / 3;
        float[][] out = new float[n][];
        for (int i = 0; i < n; i++) {
            out[i] = new float[] {2, RingPlan.meshF(rzr[i * 3] + 0.5), (rzr[i * 3 + 1] + 0.5f) / RingPlan.HALF, rzr[i * 3 + 2]};
        }
        grafts = out;
    }

    public static float[][] grafts() {
        return grafts;
    }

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
        long now = System.currentTimeMillis();
        if (white() >= 1) {
            // already white (a boarder's ground left the dome first): stay white, and clear when this one would
            long from = now - (long) (ticks * 50L * 0.3f);
            whiteUntil = Math.max(whiteUntil, from + ticks * 50L);
            whiteFrom = Math.min(whiteFrom, from);
            return;
        }
        whiteFrom = now;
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

    private static int ring = 1, liftIn = -1, eyesOpen;
    private static long time, timeAt;

    /** The ring the player stands on, ticks to ring one's next spoke lift (-1 none), the rings' clock, and great eyes open on this ring. */
    public static void ring(int on, int lift, long clock, int eyes) {
        ring = on;
        liftIn = lift;
        time = clock;
        timeAt = System.currentTimeMillis();
        eyesOpen = eyes;
    }

    public static int ring() {
        return ring;
    }

    /** Seconds to ring one's next spoke lift (-1 while the spoke is shut). */
    public static int liftSeconds() {
        if (liftIn < 0) return -1;
        long left = liftIn * 50L - (System.currentTimeMillis() - timeAt);
        return (int) Math.max(0, Math.ceil(left / 1000.0));
    }

    /** The rings' clock now, in (fractional) ticks, run on from the last sync (it runs while anyone is inside, as you are). */
    public static double time() {
        return time + Math.max(0, (System.currentTimeMillis() - timeAt) / 50.0);
    }

    public static int eyesOpen() {
        return eyesOpen;
    }

    private static int fever;
    private static long feverUntil;
    private static boolean shielded;

    /** The fever where you stand: 0 none, 1 rising, 2 burning; ticks left of that; whether a lit battery shields you. */
    public static void fever(int phase, int left, boolean shield) {
        fever = phase;
        feverUntil = System.currentTimeMillis() + left * 50L;
        shielded = shield;
    }

    /** The fever's phase now (a rising one that has run out is burning until the server says otherwise). */
    public static int fever() {
        long now = System.currentTimeMillis();
        if (fever == 1 && now >= feverUntil) {
            fever = 2;
            feverUntil += InsideRules.FEVER_SURGE * 50L;
        }
        if (fever == 2 && now >= feverUntil) fever = 0;
        return fever;
    }

    /** Seconds left of the fever's present phase. */
    public static int feverSeconds() {
        return (int) Math.max(0, Math.ceil((feverUntil - System.currentTimeMillis()) / 1000.0));
    }

    public static boolean shielded() {
        return shielded;
    }

    public static boolean marked() {
        return System.currentTimeMillis() < markedUntil;
    }

    public static void clear() {
        set(0, 0, 0, 0, false, null);
        markedUntil = 0;
        whiteUntil = 0;
        grafts = new float[0][];
        fever = 0;
        ring = 1;
        liftIn = -1;
    }
}
