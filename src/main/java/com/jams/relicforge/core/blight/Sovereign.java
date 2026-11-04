package com.jams.relicforge.core.blight;

/**
 * Sovereigns and Wardens (part 2, step 2 of project files blight/blight-dungeons-design.md). A Sovereign is one creature
 * that was a real mob, crowned by its Hold and grown to 8 to 20 blocks: its own boss entity wearing the host's model
 * (Jams's answer 10A), on the Hold's Throne, the floor below its last Knot. The first archetype is the Colossus (a huge
 * walker: you fight its legs, which bring its heart down to you), with the Hollow aspect's set piece, "The Listening".
 * The arena's mechanic: heart nodes in its walls shield it while they stand. A Warden is the same recipe at 3 to 6
 * blocks on a real creature, guarding a floor's Knot: one set piece (a short Listening), no phases.
 */
public final class Sovereign {
    private Sovereign() {}

    // --- size and health ------------------------------------------------------------------------------------

    /** How tall it stands, blocks: 8, one more every 8 strain, up to 20. */
    public static double height(int strain) {
        return Math.min(20, 8 + Math.max(0, strain) / 8.0);
    }

    /** Its model's scale over its host's: tall enough, measured on its height or (for a long, low body) its length. */
    public static double scale(int strain, double hostWidth, double hostHeight) {
        double basis = Math.max(0.3, Math.max(hostHeight, hostWidth * 0.75));
        return Math.max(2, height(strain) / basis);
    }

    /** Its health: 500, grown with strain, and half again for every player past the first in its arena (16A). */
    public static double health(int strain, int players) {
        return 500 * (1 + Math.max(0, strain) / 40.0) * (1 + party(players));
    }

    /** What a party adds to a boss's health over one player's, as a share: half again for every player past the first. */
    public static double party(int players) {
        return 0.5 * Math.max(0, players - 1);
    }

    public static double armour(int strain) {
        return Math.min(20, 8 + Math.max(0, strain) / 15.0);
    }

    /** Its strain over its Hold's (on top of the Throne floor's own). */
    public static final int BONUS = 20;

    /** Its phase by health share, as the Lord's: at two thirds and one third. */
    public static int phase(double share) {
        return HiveLord.phase(share);
    }

    /** The health share a phase starts at (where a reset puts it back). */
    public static double phaseTop(int phase) {
        return HiveLord.phaseTop(phase);
    }

    /** Ticks its hall stands empty after a fight before it resets (as a Crucible's Hegemon does). */
    public static final int RESET_AFTER = 100;

    // --- where it is hit -------------------------------------------------------------------------------------

    /** Parts of its body: four legs, the trunk (its chitin) and the heart (the weak point). */
    public enum Part { LEG, TRUNK, HEART }

    /** What a blow on each part counts for. */
    public static double hitScale(Part part, boolean listening) {
        return switch (part) {
            case LEG -> 1.0;
            case TRUNK -> 0.5;
            case HEART -> listening ? 3.0 : 2.0;
        };
    }

    /** While a heart node of its phase stands, what gets through. */
    public static final double SHIELDED = 0.25;

    /** Damage dealt to its legs (a share of its health) that brings it to its knees; how long it kneels. */
    public static final double KNEEL_AT = 0.1;
    public static final int KNEEL = 80;

    /** Heart nodes grown in the walls at each phase: 2, 3, 4. */
    public static int nodes(int phase) {
        return 2 + Math.max(0, phase);
    }

    /** Creatures it calls from the walls when a phase turns. */
    public static int adds(int phase, int strain) {
        return Math.min(8, 2 + phase + Math.max(0, strain) / 40);
    }

    // --- how it moves and fights -----------------------------------------------------------------------------

    /** Walking speed (a share of the base) and turning, degrees a tick; both quicker each phase. */
    public static double walk(int phase) {
        return 0.55 + 0.12 * phase;
    }

    public static float turn(int phase) {
        return 2.5f + phase;
    }

    /** How far it reaches: across its own front half and a few blocks more. */
    public static double reach(double width) {
        return width * 0.6 + 3;
    }

    /** Stomp: the ground under you marked, then it lands. */
    public static final int STOMP_CHARGE = 24, STOMP_COOLDOWN = 50;
    public static final double STOMP_RADIUS = 3.5;

    /** Sweep: a fan of its reach in front of it, telegraphed; jump it. */
    public static final int SWEEP_CHARGE = 20, SWEEP_COOLDOWN = 90;
    public static final double SWEEP_ARC = 120;

    /** Earthshaker (Colossus): it rears, then three rings run out across the ground; jump each. From phase 2. */
    public static final int QUAKE_REAR = 24, QUAKE_RINGS = 3, QUAKE_GAP = 22, QUAKE_COOLDOWN = 360;
    public static final double QUAKE_SPEED = 0.55;

    /** The Listening (Hollow): the lights go, it goes still, and every sound you make draws a strike. Phase 3. */
    public static final int LISTEN = 240, LISTEN_COOLDOWN = 700;
    /** A strike drawn by a sound: marked at your feet, then it comes up from under you. */
    public static final int STRIKE_CHARGE = 14, STRIKE_EACH = 24;
    public static final double STRIKE_RADIUS = 1.6;
    /** How far you may move in a few ticks without a sound (crouching is always quiet). */
    public static final double QUIET = 0.35;

    /** A phase turning: it roars and the walls grow new nodes. */
    public static final int ROAR = 40;

    public static double stompDamage(int strain) {
        return 12 * Strain.damage(strain);
    }

    public static double sweepDamage(int strain) {
        return 9 * Strain.damage(strain);
    }

    public static double quakeDamage(int strain) {
        return 7 * Strain.damage(strain);
    }

    public static double strikeDamage(int strain) {
        return 8 * Strain.damage(strain);
    }

    /** Assimilation XP for a Sovereign, and its prize ranked this far over its strain (two of them). */
    public static long xp(int strain) {
        return 1000 + 60L * Math.max(0, strain);
    }

    public static final int PRIZE_BONUS = 40, PRIZES = 2;

    // --- the Hold dies with it (15A) ---------------------------------------------------------------------------

    /** Ticks you have to climb out once it falls, and how often the ceilings drop on you meanwhile. */
    public static final int COLLAPSE = 1_800, FALL_EVERY = 10;

    /** Caught below when it all comes down: this share of your health. */
    public static final double CRUSHED = 0.5;

    // --- Wardens ---------------------------------------------------------------------------------------------

    /** A Warden's size, as a Grown level (BodyScale.GROW: 2.0 times, 2.5 from strain 60, 3.0 from 120). */
    public static int wardenGrown(int strain) {
        return strain >= 120 ? 4 : strain >= 60 ? 3 : 2;
    }

    /** A Warden's strain over its floor's, and its health on top of that (a share of its own). */
    public static final int WARDEN_BONUS = 15;
    public static final double WARDEN_HEALTH = 3.0;
    /** It keeps to its Knot: how far it strays. */
    public static final double WARDEN_LEASH = 14;
    /** Its Hush: a short Listening, every so often once it has seen you. */
    public static final int HUSH = 120, HUSH_COOLDOWN = 520;

    public static long wardenXp(int strain) {
        return 300 + 30L * Math.max(0, strain);
    }

    public static final int WARDEN_PRIZE_BONUS = 10;

    // --- its phase set pieces (audit P12, finding 22) ------------------------------------------------------------

    /**
     * Its second phase opens with the Throne floor splitting: cracks of hive light run across the hall through its
     * middle ({@code SPLIT_LINES} of them, the tell, for {@code SPLIT_TELL} ticks), then burst; off a crack, you're spared.
     */
    public static final int SPLIT_LINES = 4, SPLIT_TELL = 50;
    public static final double SPLIT_WIDTH = 1.4;

    public static double splitDamage(int strain) {
        return quakeDamage(strain) * 1.2;
    }

    /**
     * Its third opens with the walls closing in: a ring of hive light runs in from the hall's walls to
     * {@code CLOSE_TO} of its radius over {@code CLOSE_TICKS}; anyone left outside it is struck every {@code CLOSE_EVERY}
     * ticks and shoved inward, toward it.
     */
    public static final int CLOSE_TICKS = 140, CLOSE_EVERY = 10;
    public static final double CLOSE_TO = 0.45;

    /** The closing ring's radius {@code t} ticks in, for a hall of {@code radius}. */
    public static double closing(double radius, long t) {
        double k = Math.max(0, Math.min(1, t / (double) CLOSE_TICKS));
        return radius * (1 - (1 - CLOSE_TO) * k);
    }

    public static double closeDamage(int strain) {
        return quakeDamage(strain) * 0.3;
    }
    // --- its signature and its scars (rf724, audit finding 5) -------------------------------------------------------

    /**
     * The Lances, from its second phase: every heart node still in the walls lights a line at one of you (the tell),
     * then fires along it. Each node cut is a lance fewer. {@code LANCE_MOST} at most.
     */
    public static final int LANCE_CHARGE = 30, LANCE_COOLDOWN = 260, LANCE_MOST = 6;
    public static final double LANCE_WIDTH = 1.0;

    public static double lanceDamage(int strain) {
        return 5 * Strain.damage(strain);
    }

    /**
     * Its scars: from its second phase each stomp leaves the floor torn where it landed, a pool of ichor that slows and
     * stings ({@code SCAR_EVERY}) for {@code scarTicks(phase)}, {@code SCAR_MOST} at once (the oldest heals first).
     */
    public static final int SCAR_EVERY = 20, SCAR_MOST = 6;

    public static int scarTicks(int phase) {
        return phase >= 2 ? 900 : 600;
    }

    public static double scarRadius(int phase) {
        return phase >= 2 ? 2.6 : 2.0;
    }

    public static double scarDamage(int strain) {
        return 1.2 * Strain.damage(strain);
    }
}
