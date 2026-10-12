package com.jams.relicforge.core.backrooms.boss;

/**
 * How the Library's Archivist hears (rf291, design 3.8): it is nearly blind and hunts by sound. Each player has a noise
 * meter from 0 to {@link #MAX}: sprinting, jumping, casting, breaking blocks and being hit fill it, walking barely, and
 * it drains all the time, so a player who stops making noise goes quiet in a few seconds. The farther off a player is,
 * the louder they must be for it to hear them; once it is hunting someone it keeps hearing them down to half that
 * (they have to go properly quiet to lose it). Right next to it, it finds you by touch however quiet you are.
 */
public final class Hearing {
    private Hearing() {}

    public static final double MAX = 100;
    /** What a tick of each fills the meter by (sprinting and walking each tick; the rest once). */
    public static final double SPRINT = 2.2, WALK = 0.5, JUMP = 14, CAST = 30, BREAK = 22, HURT = 18;
    /** What the meter drains each tick. */
    public static final double DRAIN = 1.0;
    /** How loud a player must be to be heard right beside it, and how much more per block off. */
    public static final double NEAR = 14, PER_BLOCK = 1.6;
    /** The share of {@link #threshold} it keeps hearing its quarry down to. */
    public static final double KEEP = 0.5;
    /** Within this many blocks it finds you anyway (it bumps into you). */
    public static final double TOUCH = 2.5;
    /**
     * rf291: striking it gives you away: your meter jumps to twice the line at your distance (capped at
     * {@link #MAX}), so it hears you from wherever the blow came and hunts you a couple of seconds after, however
     * quietly (and from however far) you struck.
     */
    public static final double GIVEN_AWAY = 2.0;

    /** The meter a player who has just struck it from {@code distance} blocks has at least ({@link #GIVEN_AWAY}). */
    public static double givenAway(double distance) {
        return Math.min(MAX, threshold(distance) * GIVEN_AWAY);
    }

    /** The meter one tick on: the noise made this tick added, the drain taken, held between 0 and {@link #MAX}. */
    public static double step(double meter, double made) {
        return Math.max(0, Math.min(MAX, meter + made - DRAIN));
    }

    /** What moving makes a tick: sprinting, walking (not sneaking), or nothing. */
    public static double moving(boolean sprinting, boolean walking, boolean sneaking) {
        if (sneaking) return 0;
        return sprinting ? SPRINT : walking ? WALK : 0;
    }

    /** How loud a player must be to be heard {@code distance} blocks off. */
    public static double threshold(double distance) {
        return NEAR + PER_BLOCK * Math.max(0, distance);
    }

    /**
     * Whether it hears (or feels) a player with this meter this far off; {@code hunting} if they're already its quarry,
     * who need only stay above half the line.
     */
    public static boolean hears(double meter, double distance, boolean hunting) {
        if (distance <= TOUCH) return true;
        return meter >= threshold(distance) * (hunting ? KEEP : 1);
    }

    /** How loud a player sounds to it, against the line at their distance: above 1 it hears them; the loudest it goes for. */
    public static double loudness(double meter, double distance) {
        return meter / threshold(distance);
    }

    /** The meter as a row of bars for the player's own screen (0 to {@code bars}). */
    public static int bars(double meter, int bars) {
        return (int) Math.ceil(Math.max(0, Math.min(MAX, meter)) / MAX * bars);
    }
}
