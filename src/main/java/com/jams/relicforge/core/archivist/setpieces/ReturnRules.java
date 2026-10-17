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

    // ---- the Reach ------------------------------------------------------------------------------------------------

    /** Arms freed in the Reach (the rest are pinned at the Rim and freed in the Falling Sky). */
    public static final int REACH_ARMS = 2;
    /** Thread-seams up an arm, and how long (ticks) between the wrist's drags while nobody holds it. */
    public static final int SEAMS = 3, DRAG_EVERY = 10;
    /** The wrist stops this far short of anyone's home and pounds the ground there instead. */
    public static final int HOME_CLEAR = 40;
    /** How far from a player the wrist comes down, and how far it drags at most. */
    public static final int REACH_NEAR = 80, REACH_FAR = 160, DRAG_MAX = 220;

    /** A seam's health, by players online: more hands, tougher seams. */
    public static float seamHealth(int online) {
        return 120 + 60 * Math.max(0, online - 1);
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
