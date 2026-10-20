package com.jams.relicforge.core.archivist.inside;

/**
 * The numbers of the fight inside the Archivist (blight/archivist-inside-design.md, Jams I1-I14 all A): what pouring
 * Font into a door, battery, spawner or great eye asks, how fast what's won slips back (I11A), the Font wells, the
 * cells' numbers and how they scale with who's inside, and its adaptive immunity (I5A). Pure, so the numbers are tested.
 * Font is the share players carry from beyond the wall (0..its cap, about 1).
 */
public final class InsideRules {
    private InsideRules() {}

    // ---- pouring (I7A: hold right-click on a socket) --------------------------------------------------------------

    /** Share poured each time the hand's use repeats on a socket (every 4 ticks, so 0.15 a second). */
    public static final double POUR = 0.03;
    /** What it takes to open an iris door, cleanse a spawner, open a district's great eye. */
    public static final double DOOR = 0.15, SPAWNER = 0.45, EYE = 0.6;
    /** What it takes to light one of ring two's index stones (it then shows the way to its district's great eye). */
    public static final double INDEX = 0.1;
    /** A battery's charge per share poured, and when it counts as lit (powers its district, counts toward the spoke). */
    public static final double CHARGE_PER_SHARE = 2.5, LIT = 0.8;
    /** A sneak-splash that washes a Marker's tag off you. */
    public static final double SPLASH = 0.05;

    // ---- slipping back (I11A) ---------------------------------------------------------------------------------------

    /** An open door nobody powers is resealed this long after it opened (Menders do it sooner). */
    public static final int DOOR_HOLD = 20 * 120;
    /** A battery's charge the Blight takes back each tick nobody tops it up: full to empty in eight minutes. */
    public static final double BATTERY_DECAY = 1.0 / (20 * 60 * 8);
    /** A battery a Mender sits on loses this much more a tick. */
    public static final double MENDER_DRAIN = 1.0 / (20 * 30);
    /** Ticks a Mender sits on an open, unpowered door before it reseals it. */
    public static final int MENDER_SEAL = 100;

    /** Whether a district's door stays open on its own: its first battery is lit. */
    public static boolean powered(double doorBattery) {
        return doorBattery >= LIT;
    }

    /** Lit batteries the ring needs at once before its spoke inward opens: more with more people inside. */
    public static int spokeNeeds(int inside, int batteries) {
        return Math.min(batteries, Math.max(6, 3 + 3 * Math.max(1, inside)));
    }

    // ---- ring two: the spoke ride (R2A) and the Page-turn (R4A) -------------------------------------------------------

    /** Once ring one's spoke is open, its lift inward runs this often (the first at once); how long it gathers, and how near its middle counts as on it. */
    public static final int SPOKE_EVERY = 20 * 150, SPOKE_GATHER = 20 * 12;
    public static final double SPOKE_R = 9;

    /** Ticks into a spoke cycle (0 when it opened), and the ticks left before the next lift rises (0 while it rises). */
    public static long spokePhase(long now, long openedAt) {
        return Math.floorMod(now - openedAt, (long) SPOKE_EVERY);
    }

    /** Whether the spoke's lift is gathering riders (its last {@link #SPOKE_GATHER} ticks before it rises). */
    public static boolean spokeGathering(long now, long openedAt) {
        long ph = spokePhase(now, openedAt);
        return ph < SPOKE_GATHER;
    }

    /** Whether the lift rises on this tick (the gathering's end). */
    public static boolean spokeRises(long now, long openedAt) {
        return now > openedAt && spokePhase(now, openedAt) == SPOKE_GATHER;
    }

    /**
     * The Page-turn: every {@link #PAGE_EVERY} ticks of ring two's clock a wall of white sweeps round the whole ring at
     * {@link #PAGE_SPEED} blocks a tick, from district 0's door; you hear it {@link #PAGE_WARN} ticks before it starts.
     * Anyone it passes over takes {@link #PAGE_HIT} and drops {@link #PAGE_DROP} of the Font they carry, unless in a
     * margin or within {@link #FEVER_SHIELD} of a lit battery.
     */
    public static final int PAGE_EVERY = 20 * 60 * 4, PAGE_WARN = 20 * 10, PAGE_OFFSET = 20 * 90;
    public static final double PAGE_SPEED = 3.0, PAGE_HIT = 14, PAGE_DROP = 0.5;

    /** Ticks a sweep takes round ring two. */
    public static int pageLap() {
        return (int) Math.ceil(Bands.TWO_LEN / PAGE_SPEED);
    }

    /** Ticks into the Page-turn's cycle (staggered off the fever's start). */
    static long pagePhase(long t) {
        return Math.floorMod(t - PAGE_OFFSET, (long) PAGE_EVERY);
    }

    /** How far round the page has come at {@code t} (blocks from where it starts, 0..TWO_LEN), or -1 while none sweeps. */
    public static double pageRun(long t) {
        long ph = pagePhase(t);
        return ph < pageLap() ? Math.min(Bands.TWO_LEN, ph * PAGE_SPEED) : -1;
    }

    /** The page's front at {@code t}, as ring two's x (0..TWO_LEN), or NaN while none sweeps. */
    public static double pageX(long t) {
        double run = pageRun(t);
        return run < 0 ? Double.NaN : Math.floorMod(Bands.TWO_OFFSET + (long) Math.floor(run), Bands.TWO_LEN) + (run - Math.floor(run));
    }

    /** Ticks until the next sweep starts (0 while one sweeps). */
    public static long pageIn(long t) {
        long ph = pagePhase(t);
        return ph < pageLap() ? 0 : PAGE_EVERY - ph;
    }

    /** Whether the page's front passed ring two's x {@code x} between ticks {@code t - 1} and {@code t}. */
    public static boolean pagePassed(long t, double x) {
        double a = pageRun(t - 1), b = pageRun(t);
        if (b < 0) return false;
        if (a < 0) a = 0;
        double at = Math.floorMod((long) Math.floor(x) - Bands.TWO_OFFSET, Bands.TWO_LEN) + (x - Math.floor(x));
        return at >= a && at < b || (b >= Bands.TWO_LEN && at < 1e-9);
    }

    // ---- ring three: the Gaze (T4A) -------------------------------------------------------------------------------------

    /**
     * The Gaze: every {@link #GAZE_EVERY} ticks of the rings' clock the sun-eye over ring three opens ({@link #GAZE_WARN}
     * ticks of its lid lifting first) and its stare sweeps each district for {@link #GAZE_RUN} ticks as a column of white
     * fire {@link #GAZE_R} blocks round. Caught in it in the open, you burn {@link #GAZE_BURN} a second and are Marked;
     * under a canopy, in a doorway, or within {@link #FEVER_SHIELD} of a lit inkwell, you're spared.
     */
    public static final int GAZE_EVERY = 20 * 60 * 3, GAZE_WARN = 20 * 10, GAZE_RUN = 20 * 24, GAZE_OFFSET = 20 * 40;
    public static final double GAZE_R = 9;
    public static final float GAZE_BURN = 4;

    static long gazePhase(long t) {
        return Math.floorMod(t - GAZE_OFFSET, (long) GAZE_EVERY);
    }

    /** How far through its sweep the stare is at {@code t} (0..1), or NaN while the eye is shut. */
    public static double gazeAt(double t) {
        long ph = gazePhase((long) Math.floor(t));
        if (t < GAZE_OFFSET || ph >= GAZE_RUN) return Double.NaN;
        return (ph + (t - Math.floor(t))) / GAZE_RUN;
    }

    /** Ticks until the eye next opens (0 while it stares). */
    public static long gazeIn(long t) {
        if (t < GAZE_OFFSET) return GAZE_OFFSET - t;
        long ph = gazePhase(t);
        return ph < GAZE_RUN ? 0 : GAZE_EVERY - ph;
    }

    // ---- rifts and the fever (I4A, I9A: light bridges over the rifts; a heat surge a charged battery holds off) ----

    /** Whether a rift's light bridge stands: the battery on either side of it is lit. */
    public static boolean bridge(double before, double after) {
        return before >= LIT || after >= LIT;
    }

    /** Falling into a rift: what the dark takes before it spits you back on the lip. */
    public static final float SWALLOWED = 4;
    public static final double SWALLOW_SHARE = 0.1;

    /** A district the Blight holds runs a fever this often (ring clock ticks), warns this long first, burns this long. */
    public static final int FEVER_EVERY = 20 * 150, FEVER_WARN = 20 * 10, FEVER_SURGE = 20 * 8;
    /** How near a lit battery shields you from it (blocks, across the floor), and what it does a second to the unshielded. */
    public static final double FEVER_SHIELD = 14;
    public static final float FEVER_BURN = 3;

    public enum Fever { NONE, RISING, SURGE }

    /** Where district d's fever stands at ring time {@code t}: never in a district won back. Staggered round the ring. */
    public static Fever fever(long t, int d, boolean clean) {
        if (clean || t < FEVER_EVERY / 2) return Fever.NONE;
        long k = Math.floorMod(t + d * 433L, FEVER_EVERY);
        long start = FEVER_EVERY - FEVER_WARN - FEVER_SURGE;
        if (k < start) return Fever.NONE;
        return k < start + FEVER_WARN ? Fever.RISING : Fever.SURGE;
    }

    /** Ticks left in the fever's present phase (0 when there's none). */
    public static int feverLeft(long t, int d, boolean clean) {
        Fever f = fever(t, d, clean);
        if (f == Fever.NONE) return 0;
        long k = Math.floorMod(t + d * 433L, FEVER_EVERY);
        return (int) (f == Fever.RISING ? FEVER_EVERY - FEVER_SURGE - k : FEVER_EVERY - k);
    }

    // ---- Font wells (Jams: pools of Font well up inside, so players backtrack less) --------------------------------

    /** Share a well holds, what you drink from it each half second standing in it (a full share in 20 s), how fast it refills. */
    public static final double WELL = 1.0, DRINK = 0.025, REFILL = 1.0 / (20 * 120);
    /** A well in a district the Blight still holds refills slower: its cells drink from it too. */
    public static final double CONTESTED = 0.4;

    public static double refill(boolean contested) {
        return REFILL * (contested ? CONTESTED : 1);
    }

    // ---- the cells (I4A) ------------------------------------------------------------------------------------------

    /** Cells a blighted spawner keeps about it, more with more people inside; a cleansed one's gold cells. */
    public static int spawnerCap(int inside) {
        return Math.min(10, 4 + 2 * Math.max(1, inside));
    }

    public static final int GOLD_CAP = 4;
    /** Ticks between a spawner putting out cells while it's short. */
    public static final int SPAWN_EVERY = 100;
    /** How near someone must be for a spawner to wake. */
    public static final double WAKE = 64;
    /** A Marker's tag lasts this long. */
    public static final int MARK = 20 * 20;
    /** An Engulfer frees whoever it holds after this much damage from outside, or this much from inside. */
    public static final float FREED_BY = 20, CUT_OUT_BY = 30;
    /** A swallowed player's damage a second inside an Engulfer. */
    public static final float DIGEST = 2;

    // ---- adaptive immunity (I5A: per server) ------------------------------------------------------------------------

    /** The most a learned resistance takes off, and how fast what it has learned fades (a share a tick). */
    public static final double RESIST_MAX = 0.5, FORGET = 1.0 / (20 * 60 * 3);
    /** Damage it takes to learn a type fully. */
    public static final double LEARN_BY = 400;

    /** The share of damage of a type its cells shrug off, from how much of it they've taken (decayed). */
    public static double resist(double learned) {
        return RESIST_MAX * Math.min(1, Math.max(0, learned) / LEARN_BY);
    }

    // ---- dying inside (I10A) ----------------------------------------------------------------------------------------

    /** Share dropped where you fall, out of what you carried. */
    public static final double DEATH_DROP = 0.75;
    /** A dropped share is split into motes of about this much. */
    public static final double MOTE = 0.1;

    // ---- boarding (I1A) ---------------------------------------------------------------------------------------------

    /** Share it takes to call a taking under yourself at a crater's edge, and the least someone must carry to be reached for. */
    public static final double CALL = 0.1, SMELLS = 0.05;
    /** Ticks between it reaching for whoever carries the most Font, while anyone carries any. */
    public static final int BOARD_EVERY = 20 * 75;
    /** How near the carrier a boarding core is taken, so they can walk onto it while the arm lowers. */
    public static final int BOARD_NEAR = 14, BOARD_FAR = 36;
    /** Ticks a boarder rides the ground up before the white takes them in. */
    public static final int RIDE = 280;
    /** Ticks between put-back pads lighting up in a district, and how long one stays lit. */
    public static final int PAD_EVERY = 20 * 40, PAD_LIT = 20 * 30;
}
