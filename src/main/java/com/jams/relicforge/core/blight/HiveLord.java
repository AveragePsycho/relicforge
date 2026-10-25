package com.jams.relicforge.core.blight;

/**
 * The Hive Lord (step 5 of project files blight/blight-design.md): one per Hive, a mini-boss and the Mutant's peer.
 * The Hive crowns its strongest creature once it has grown enough; the Lord stays near its Heart and wards it (the
 * Heart can't be broken while it lives), wears the Hive's victims, fires every attack the Blight has and adds a
 * ground pulse of its own, and calls the Hive and hatches its cocoons as it weakens. When it dies the Hive grows
 * another, given time.
 */
public final class HiveLord {
    private HiveLord() {}

    /** A Hive's strain from which it crowns a Lord. */
    public static final int FROM = 10;
    /** The Lord's strain over its Hive's, and its extra health on top of that (a share of its own). */
    public static final int BONUS = 25;
    public static final double HEALTH = 2.0;
    /** Its size, as a Grown level (BodyScale.GROW[1] = 1.6 times). */
    public static final int GROWN = 1;
    /** How long a Hive takes to grow another Lord after one dies, in ticks (10 minutes). */
    public static final int REGROW = 12_000;
    /** How far it strays from its Heart before it turns back, and how far its boss bar shows. */
    public static final double LEASH = 18, BAR_RANGE = 48;

    /** Its ground pulse: the tell, the reach, the cooldown. */
    public static final int PULSE_CHARGE = 30, PULSE_COOLDOWN = 160;
    public static final double PULSE_RADIUS = 6;

    public static double pulseDamage(int strain) {
        return 4 * Strain.damage(strain);
    }

    /** Off the ground when it lands (mid-jump), you take only this share. */
    public static final double PULSE_AIRBORNE = 0.4;

    /** Its phase by health share: 0 above two thirds, 1 above a third, 2 below. */
    public static int phase(double healthShare) {
        return healthShare > 2 / 3.0 ? 0 : healthShare > 1 / 3.0 ? 1 : 2;
    }

    /** The health share a phase starts at: whole, two thirds, one third. */
    public static double phaseTop(int phase) {
        return phase <= 0 ? 1 : phase == 1 ? 2 / 3.0 : 1 / 3.0;
    }

    /**
     * When nobody is left within {@link #BAR_RANGE} of a hurt Lord (or a Warden's reach of its Knot) for this many
     * ticks, it resets: back to the top of its phase and home. How often its health is reckoned for the party near it.
     */
    public static final int RESET_AFTER = 160, RESCALE_EVERY = 100;

    /** Assimilation XP for killing a Lord. */
    public static long xp(int strain) {
        return 200 + 25L * Math.max(0, strain);
    }

    /** A Lord's prize is ranked as if its strain were this much higher. */
    public static final int PRIZE_BONUS = 20;

    // --- its own moves past the pulse (audit P12, finding 21) ----------------------------------------------------

    /**
     * The Vein Lash, from its second phase: veins light along the ground toward you in a fan (the tell), then burst
     * along their length. {@code lines} veins, {@code LASH_LENGTH} long; step off a lit vein.
     */
    public static final int LASH_CHARGE = 24, LASH_COOLDOWN = 220, LASH_LENGTH = 12;
    public static final double LASH_WIDTH = 1.1, LASH_FAN = 0.45;

    public static int lashLines(int phase) {
        return phase >= 2 ? 5 : 3;
    }

    public static double lashDamage(int strain) {
        return 3 * Strain.damage(strain);
    }

    /**
     * The Lattice Snare, from its third phase (a Warden's from the start): a ring of hive light closes on your feet (the
     * tell); still inside when it shuts, you're held fast, and the place the Hive grew in adds its own.
     */
    public static final int SNARE_CHARGE = 30, SNARE_COOLDOWN = 280, SNARE_HOLD = 50;
    public static final double SNARE_RADIUS = 2.5, SNARE_RANGE = 16;

    /** What a snare adds by the Hive's aspect, past holding you. */
    public enum Snare { NONE, BURN, DARK, WEAKEN, CHOKE }

    public static Snare snare(Aspect a) {
        return switch (a) {
            case CINDER, FURNACE, ENGINE -> Snare.BURN;
            case ABYSSAL, DROWNED, VOID, ECHO -> Snare.DARK;
            case HOST, MANNEQUIN, INDEX -> Snare.WEAKEN;
            case CHLORINE, OVERGROWN, LESSON -> Snare.CHOKE;
            default -> Snare.NONE;
        };
    }
}
