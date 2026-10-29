package com.jams.relicforge.core.blight;

/**
 * What a blighted creature does (step 3 of project files blight/blight-design.md): each mutation's numbers, the
 * hostility shim's attack, the Hive's alert (a ripple, a beat frozen, then the charge) and spreading by wounds.
 * Mutations never repeat, so strain makes each one stronger instead ({@link #power}).
 */
public final class Behaviour {
    private Behaviour() {}

    /** How much stronger a mutation is at {@code strain}: 1 at 0, 2 at 50, no ceiling. */
    public static double power(int strain) {
        return 1 + Math.max(0, strain) / 50.0;
    }

    // --- the hostility shim -----------------------------------------------------------------------------

    /** Melee damage for a creature that had no attack of its own (a cow): 2, then the Blight's damage scaling. */
    public static double baseMelee(int strain) {
        return 2 * Strain.damage(strain);
    }

    /** How far a blighted creature looks for something to kill that isn't the Hive. */
    public static final double HUNT_RANGE = 16;
    /** Ticks between a shim attacker's blows. */
    public static final int MELEE_COOLDOWN = 20;

    // --- CROWN: knows where you are through walls -------------------------------------------------------

    /** Blocks within which a crowned creature finds and keeps its prey without seeing it: 12, up to 32. */
    public static double senseRange(int strain) {
        return Math.min(32, 12 + Math.max(0, strain) / 10.0);
    }

    // --- COMB: armour, regrown by lit resin cells ------------------------------------------------------

    /** The comb crust's lit cells: 3, one more every 30 strain, up to 8. */
    public static int combCells(int strain) {
        return Math.min(8, 3 + Math.max(0, strain) / 30);
    }

    /** Armour the comb crust adds on top of the chitin. */
    public static final double COMB_ARMOUR = 4;
    /** A hit at least this hard breaks one lit cell (they never regrow). */
    public static final double CELL_BREAK = 2;
    /** Ticks the comb waits after a hit before it regrows, and between regrowths. */
    public static final int COMB_QUIET = 60, COMB_EVERY = 40;

    /** Health the comb regrows every {@link #COMB_EVERY} ticks with {@code cells} still lit. */
    public static double combHeal(int cells, int strain) {
        return Math.max(0, cells) * 0.25 * power(strain);
    }

    // --- RESIN: spits resin that slows and burns -------------------------------------------------------

    public static final int RESIN_COOLDOWN = 80, RESIN_BURN_SECONDS = 3, RESIN_SLOW_TICKS = 60;
    public static final double RESIN_MIN = 3, RESIN_MAX = 16;
    /** The glob is a real projectile you can sidestep: its speed, and how wide its splash is. */
    public static final float RESIN_SPEED = 1.0f;
    public static final double RESIN_SPLASH = 1.6;

    /** How much higher than straight at you the glob is thrown, so it arcs onto you from {@code distance} away. */
    public static double resinLift(double distance) {
        return Math.max(0, distance) * 0.12;
    }

    public static double resinDamage(int strain) {
        return 1.5 * Strain.damage(strain);
    }

    /** Slowness amplifier: I, then one more level every 30 strain, up to IV. */
    public static int resinSlow(int strain) {
        return Math.min(3, Math.max(0, strain) / 30);
    }

    // --- REACH: the limb shoots out along its threads ---------------------------------------------------

    public static final int REACH_COOLDOWN = 30;
    /** The limb's flight out (it lands its blow when it gets there) and the slower pull back, in ticks. */
    public static final int REACH_OUT = 4, REACH_BACK = 9;

    /** How far the hovering limb strikes: 4.5 blocks, up to 7. */
    public static double reach(int strain) {
        return Math.min(7, 4.5 + Math.max(0, strain) / 40.0);
    }

    // --- BUDDING: splits into its buds ------------------------------------------------------------------

    /** Buds that fall off on death: 2, one more every 40 strain, up to 4 (one more at half health, once). */
    public static int buds(int strain) {
        return Math.min(4, 2 + Math.max(0, strain) / 40);
    }

    /** A bud's strain: half its parent's. Buds never bud. */
    public static int budStrain(int strain) {
        return Math.max(0, strain) / 2;
    }

    // --- CORE: a weak point that fires hive light -------------------------------------------------------

    /** Damage taken through the exposed core. */
    public static final double CORE_WEAKNESS = 1.25;
    public static final int CORE_COOLDOWN = 100;
    public static final double CORE_RANGE = 10;
    /**
     * The core charges for {@link #CORE_CHARGE} ticks before it fires (it swells and gathers light, the tell), and its
     * aim locks {@link #CORE_LOCK} ticks before the shot: step aside in that window and the beam misses.
     */
    public static final int CORE_CHARGE = 22, CORE_LOCK = 7, CORE_BEAM = 8;
    /** How far past its range the beam still reaches once fired, and how wide it is when it decides who it hit. */
    public static final double CORE_BEAM_RANGE = CORE_RANGE + 6, CORE_BEAM_WIDTH = 0.35;

    public static double corePulse(int strain) {
        return 3 * Strain.damage(strain);
    }

    // --- TETHER: pulls you in; alerts the hive faster ---------------------------------------------------

    public static final int TETHER_COOLDOWN = 80;
    public static final double TETHER_RANGE = 10, TETHER_ALERT = 16;
    /** The threads fly out ({@link #TETHER_SHOT} ticks), latch and reel you in for {@link #TETHER_HOLD} ticks, then snap. */
    public static final int TETHER_SHOT = 3, TETHER_HOLD = 14;
    /** Past this far (or out of sight) the threads snap early. */
    public static final double TETHER_SNAP = TETHER_RANGE + 5;

    /**
     * Speed the threads drag you towards it each tick of the reel (they set it, never add to it, so nothing builds up
     * into a fling): 0.18 blocks a tick, up to 0.26. Over the whole reel that's about 3 blocks, and you can walk against it.
     */
    public static double tetherSpeed(int strain) {
        return Math.min(0.26, 0.18 + Math.max(0, strain) * 0.0004);
    }

    /** Blocks the whole reel drags you, standing still: about {@link #tetherSpeed} times {@link #TETHER_HOLD}. */
    public static double tetherDrag(int strain) {
        return tetherSpeed(strain) * TETHER_HOLD;
    }

    /** Ticks after a reel ends before any other thread can catch the same prey (one reel at a time). */
    public static final int REEL_GRACE = 100;

    // --- shoves: a pack can't juggle you ------------------------------------------------------------------

    /** Ticks after one Blight shove or reel during which further Blight knockback is mostly ignored. */
    public static final int SHOVE_GRACE = 10;
    /** What's left of a Blight blow's knockback inside {@link #SHOVE_GRACE}. */
    public static final double SHOVE_DAMP = 0.2;

    // --- BLOOM: a frontal guard that opens to strike ----------------------------------------------------

    /** Half the width of the guarded front, in degrees. */
    public static final double BLOOM_ARC = 70;
    /** Damage that gets through the closed bloom from the front. */
    public static final double BLOOM_THROUGH = 0.4;
    /** Ticks the bloom stays open after the creature strikes. */
    public static final int BLOOM_OPEN = 15;

    /**
     * Whether an attacker at ({@code dx}, {@code dz}) from the creature is in front of it. {@code yaw} is Minecraft's
     * body yaw in degrees (0 faces +z, 90 faces -x).
     */
    public static boolean inFront(double yaw, double dx, double dz) {
        double len = Math.hypot(dx, dz);
        if (len < 1e-6) return true;
        double fx = -Math.sin(Math.toRadians(yaw)), fz = Math.cos(Math.toRadians(yaw));
        return (fx * dx + fz * dz) / len >= Math.cos(Math.toRadians(BLOOM_ARC));
    }

    // --- the Hive's alert --------------------------------------------------------------------------------

    /** How far an alert carries through the Hive: 24 blocks, {@link #TETHER_ALERT} more from a tethered creature. */
    public static double alertRadius(boolean tethered) {
        return 24 + (tethered ? TETHER_ALERT : 0);
    }

    /**
     * Ticks before a creature {@code distance} blocks from the one that saw you flares: the alert ripples out at
     * about 13 blocks a second, or arrives at once along a tethered creature's threads.
     */
    public static int alertDelay(double distance, boolean tethered) {
        return tethered ? 0 : (int) Math.round(Math.max(0, distance) * 1.5);
    }

    /** Ticks every alerted creature stands frozen mid-step before it turns on you: one beat of the Hive. */
    public static final int FREEZE = Rot.BEAT;
    /** Ticks before the same Hive can be alerted to the same prey again. */
    public static final int ALERT_COOLDOWN = 200;

    // --- spreading by wounds ----------------------------------------------------------------------------

    /** Chance that a wound from a blighted creature infects a creature the Blight can take. */
    public static final double INFECT_CHANCE = 0.2;

    /** The strain an infection from a wound takes: three quarters of the wounder's. */
    public static int woundStrain(int strain) {
        return Math.max(0, strain) * 3 / 4;
    }
}
