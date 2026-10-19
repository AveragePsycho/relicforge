package com.jams.relicforge.core.archivist.setpieces;

/**
 * The numbers of Act 3, the Return (blight/archivist-finale-design.md Act 3 and section 5: W1 + W3, finished with W6):
 * Ascension's size and how fast it spends the Font's share, what each set piece asks of the server and how that
 * scales with who's online, and the Recall's strength from the server's Research. Pure, so the numbers are tested.
 */
public final class ReturnRules {
    private ReturnRules() {}

    /** The Blight's beat (core.blight.Rot.BEAT): blighted parts move on it. */
    public static final int BEAT = 40;

    // ---- Ascension (W3) -------------------------------------------------------------------------------------------

    /** How tall an Ascended figure stands, in blocks (one model pixel to a block), and where its eyes are. */
    public static final double FIGURE = 32, EYE = 29;
    /** A whole share lasts this long Ascended (design: 60 to 90 seconds). */
    public static final double SECONDS_PER_SHARE = 75;
    /** The least share that lets you Ascend. */
    public static final double MIN_TO_ASCEND = 0.1;
    /** Flying speed while Ascended (vanilla's is 0.05). */
    public static final float FLY_SPEED = 0.14f;
    /** Damage an Ascended body takes, as a share of what lands. */
    public static final float TAKES = 0.25f;
    /** How far a giant's blow reaches along the look, how wide it is, its damage and how often it can land (ticks). */
    public static final double BLOW_REACH = 56, BLOW_WIDTH = 3;
    public static final float BLOW_DAMAGE = 20;
    public static final int BLOW_EVERY = 15;
    /** How close an Ascended body must be to hold a wrist, a Pillar, or catch falling ground. */
    public static final double HOLD_RANGE = 36, PILLAR_RANGE = 72, CATCH_RANGE = 18;

    /** Share spent in one tick Ascended. */
    public static double drainPerTick() {
        return 1.0 / (SECONDS_PER_SHARE * 20);
    }

    /** Ticks a share of {@code share} keeps you Ascended. */
    public static int ticksFor(double share) {
        return (int) Math.floor(Math.max(0, share) / drainPerTick());
    }

    /** Share given to everyone who took part when a set piece is won ("a charge that fills from ... winning set pieces"). */
    public static final double SHARE_PER_PIECE = 0.35;

    // ---- the Fingers (rework R3A) -----------------------------------------------------------------------------------

    /** Fingers to sever before the Fingers are won: three and one per player online, at most eight. */
    public static int fingers(int online) {
        return Math.min(8, 3 + Math.max(1, online));
    }

    /** How deep its claw sinks into the ground, and how many blocks of it are built (or taken down) a tick. */
    public static final int SINK = 3, BUILD_PER_TICK = 2500, LAND_PER_TICK = 900;
    /** Beats between bucks (the back tilts), its sway at the tip in blocks; beats between lurches and how far one goes. */
    public static final int BUCK_EVERY = 2, BUCK = 3, LURCH_EVERY = 4, LURCH = 3;
    /** Beats between flicks (the beat before, its knuckles light), and how hard it throws whoever's on the claw. */
    public static final int FLICK_EVERY = 4;
    public static final double FLICK_UP = 1.5, FLICK_OUT = 1.3;
    /** The tip stops this far short of anyone's home and pounds the ground there; how far from the tear it lands, and its longest drag. */
    public static final int HOME_CLEAR = 40, LAND_NEAR = 90, LAND_FAR = 220, DRAG_MAX = 220;
    /** Ticks the severed finger takes to come down and the stump to go back up. */
    public static final int YANK = 60;

    /** A seam's health, by players online: more hands, tougher seams. */
    public static float seamHealth(int online) {
        return 120 + 60 * Math.max(0, online - 1);
    }

    // ---- the giant's moves (R5A) ----------------------------------------------------------------------------------

    /** How near (across the ground) an Ascended player must be to a finger's tip to grab it, or a giant to carry riders. */
    public static final double GRIP_RANGE = 44;
    /** A press within this many ticks of the beat counts; this many missed beats and the finger tears free. */
    public static final int ON_BEAT = 6, MISSES = 3;
    /** Riders a giant carries, and how hard a giant throws one (blocks a tick along the look, and up). */
    public static final int RIDERS = 2;
    public static final double THROW = 3.2, THROW_UP = 0.8;

    /** How far tick {@code t} is from the nearest beat, signed (negative before it). */
    public static int offBeat(long t) {
        int m = (int) Math.floorMod(t, (long) BEAT);
        return m <= BEAT / 2 ? m : m - BEAT;
    }

    /** The beat a press at tick {@code t} counts for. */
    public static long beatOf(long t) {
        return Math.floorDiv(t + BEAT / 2, BEAT);
    }

    /** Whether a press at tick {@code t} lands on the beat. */
    public static boolean onBeat(long t) {
        return Math.abs(offBeat(t)) <= ON_BEAT;
    }

    // ---- the Archivist's attacks (R4A) ----------------------------------------------------------------------------

    /** The stare: ticks of warning (a lit line on the ground), ticks it sweeps (a block a tick), every so many ticks. */
    public static final int STARE_WARN = 80, STARE_SWEEP = 70, STARE_EVERY = 520;
    /** The stare's width (blocks across), damage a second, and an Ascended body's shadow (blocks across). */
    public static final double STARE_WIDTH = 6, SHADOW_WIDTH = 12;
    public static final float STARE_DAMAGE = 6;
    /** Share spent while Ascended in the stare, times the usual. */
    public static final double STARE_DRAIN = 1.4;
    /** The swat: one beat of warning, then it strikes; a parry within {@link #PARRY_WINDOW} ticks before the strike holds it. */
    public static final int SWAT_WARN = 40, PARRY_WINDOW = 8, SWAT_EVERY = 360;
    /** A parried finger hangs still this long, its seams taking this many times the damage. */
    public static final int STAGGER = 120;
    public static final float STAGGER_TAKES = 2;
    /** Damage a missed swat does to the giant (before Ascension's quarter), and its knock. */
    public static final float SWAT_DAMAGE = 24;
    /** The lean-in after each severed finger: how long, how many of its eyes come into reach, their health. */
    public static final int LEAN = 6 * BEAT, LEAN_EYES = 3;
    public static final float LEAN_EYE_HEALTH = 30;
    /** Where the sun-eye's core comes down to while it leans (dome units over the floor), and its radius. */
    public static final float LEAN_CORE = 6300, CORE = 1250;
    /** The column of light under the hole that carries giants up while it leans: its radius. */
    public static final double COLUMN = 48;

    // ---- the Font's motes (R6A) -----------------------------------------------------------------------------------

    /** What one mote gives a giant, and how many a broken seam, a severed finger and a struck eye drop. */
    public static final double MOTE = 0.05;
    public static final int MOTES_SEAM = 1, MOTES_SEVER = 3, MOTES_EYE = 3;

    // ---- the Archivist's Blight (R1A) -----------------------------------------------------------------------------

    /**
     * The boss bar, the Archivist's Blight left (1 to 0), from the piece on and how far it has come: the Fingers burn off
     * the first 45%, the Wheels the next 25%, the Heart the rest.
     */
    public static float blight(SetPiece piece, float progress) {
        float p = Math.max(0, Math.min(1, progress));
        return switch (piece) {
            case INSIDE -> 1 - 0.7f * p;
            case FINGERS -> 1 - 0.45f * p;
            case RIM, FALLING_SKY -> 0.55f;
            case WHEELS -> 0.55f - 0.25f * p;
            case HEART -> 0.3f * (1 - p);
        };
    }

    // ---- the Rim --------------------------------------------------------------------------------------------------

    /** The hold meter, 0 to 1: per second for each Pillar held, and for each freed arm helping (only while someone holds). */
    public static final double RIM_PER_PILLAR = 1.0 / 150, RIM_PER_FREED_ARM = 1.0 / 600;
    /** What each climber standing on the wall takes off the meter per second, and what a climber at the top costs at once. */
    public static final double RIM_CLIMBER_DRAG = 1.0 / 900, RIM_CLIMBER_TOP = 0.06;
    /** The meter falls this fast with nobody holding. */
    public static final double RIM_SLIP = 1.0 / 400;
    /** Climbers: one every so often per Pillar, at most so many standing; how fast they climb (ticks per block). */
    public static final int CLIMBER_EVERY = 400, CLIMB_EVERY = 16;

    public static int climberCap(int online) {
        return 4 + 2 * Math.max(0, online - 1);
    }

    public static float climberHealth(int online) {
        return 60 + 20 * Math.max(0, online - 1);
    }

    /** The meter after one second: {@code held} Pillars held, {@code freed} arms helping, {@code climbers} on the wall. */
    public static double rimStep(double meter, int held, int freed, int climbers) {
        double d = held > 0 ? held * RIM_PER_PILLAR + freed * RIM_PER_FREED_ARM : -RIM_SLIP;
        d -= climbers * RIM_CLIMBER_DRAG;
        return Math.max(0, Math.min(1, meter + d));
    }

    // ---- the Falling Sky ------------------------------------------------------------------------------------------

    /** Throws that must land on a pinned limb before it can be freed. */
    public static int limbHits(int online) {
        return 3 + Math.max(0, online - 1);
    }

    /** Ticks between pieces of taken ground falling, by players online. */
    public static int meteorEvery(int online) {
        return Math.max(80, 200 - 30 * Math.max(0, online - 1));
    }

    /** How fast falling ground comes down (blocks a tick), the crater it leaves, and how high it starts over someone. */
    public static final double METEOR_FALL = 0.45;
    public static final int METEOR_CRATER = 4, METEOR_HIGH = 140;

    // ---- the Wheels -----------------------------------------------------------------------------------------------

    /** Rings fought in order, their inner and outer radius and the height between them; sealed eyes per ring. */
    public static final int RINGS = 3, RING_IN = 30, RING_OUT = 40, RING_GAP = 36, EYES = 4;
    /** Blocks of a ring the Blight takes each beat, the lattice's bite, and how many of its creatures at most. */
    public static final int CREEP_PER_BEAT = 10, RING_MOBS = 6;
    public static final float LATTICE_BITE = 2;

    public static float eyeHealth(int online) {
        return 160 + 60 * Math.max(0, online - 1);
    }

    // ---- the Heart and the Recall (W6) ----------------------------------------------------------------------------

    /**
     * The Heart's health: big, scaled by players online, and fatter for every anchor beyond the wall still uncut ("every
     * anchor you cut has been starving it").
     */
    public static float heartHealth(int online, int anchorsLeft) {
        float base = 1200 + 500 * Math.max(0, online - 1);
        return base * (1 + 0.25f * Math.max(0, anchorsLeft));
    }

    /** At this share of its health the Recall goes off. */
    public static final float RECALL_AT = 0.25f;

    /**
     * The Recall's strength, 1 to 10, from every Finding the server's players have ever been paid, on a log scale: a
     * heavily played server (a thousand Findings or so) reaches 10, a light one (thirty or so) about 5, and nobody's
     * research still gives 1.
     */
    public static int recallStrength(long findings) {
        if (findings <= 0) return 1;
        double s = Math.log(1 + findings) / Math.log(2);
        return (int) Math.max(1, Math.min(10, Math.round(s)));
    }

    /** What's left of the Heart after the Recall, as a share of its full health: nothing at 10, a last stand below. */
    public static float afterRecall(int strength) {
        return Math.max(0, 10 - Math.max(1, Math.min(10, strength))) * 0.02f;
    }
}
