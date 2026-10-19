package com.jams.relicforge.core.covenant;

/**
 * Taming trials (rf444): how a creature is won into a covenant. Sneak-cast a covenant relic at a creature and it is
 * challenged. Which trial depends on what it is:
 * <ul>
 *   <li><b>Strength</b> (monsters): beat it down below a share of its health before time runs out. It can't die while
 *       the trial lasts, whoever hits it; a blow that would kill it leaves it on its last breath.</li>
 *   <li><b>Patience</b> (anything that isn't a monster): stay near it and strike nothing for a while, so it learns
 *       to trust you.</li>
 *   <li><b>Worth</b> (bosses, Mythic only): Strength, but deeper and longer, in a wider ring.</li>
 * </ul>
 * Either way the challenger must stay within the trial's ring of the creature. A creature carrying a trial mark (the
 * trial_mark payload on any of your relics) gives in sooner. Losing a trial spurns you: that kind of creature won't
 * face that relic again for {@link #SPURN_SECONDS}, and a monster comes out of it angrier.
 */
public final class Trials {
    private Trials() {}

    public static final String STRENGTH = "strength", PATIENCE = "patience", WORTH = "worth";
    /** A lost trial keeps that kind of creature from this relic for this long, in seconds. */
    public static final int SPURN_SECONDS = 60;
    /** How far a covenant relic reaches to challenge a creature, in blocks. */
    public static final double REACH = 16;

    /**
     * What a trial asks.
     *
     * @param kind        {@link #STRENGTH}, {@link #PATIENCE} or {@link #WORTH}
     * @param healthBelow beat it below this share of its max health (0 for patience)
     * @param seconds     the time allowed (patience: the time to wait)
     * @param ring        the challenger must stay within this many blocks of it
     */
    public record Goal(String kind, double healthBelow, int seconds, double ring) {}

    /** The trial a creature sets: monsters and bosses fight, everything else waits to be trusted. */
    public static String kindFor(boolean hostile, boolean boss) {
        return boss ? WORTH : hostile ? STRENGTH : PATIENCE;
    }

    /** {@code kind}'s goal; a trial-marked creature asks less. */
    public static Goal goal(String kind, boolean marked) {
        return switch (kind) {
            case PATIENCE -> new Goal(PATIENCE, 0, marked ? 6 : 12, 8);
            case WORTH -> new Goal(WORTH, marked ? 0.25 : 0.15, 60, 18);
            default -> new Goal(STRENGTH, marked ? 0.45 : 0.3, 30, 12);
        };
    }

    public enum Outcome {
        /** Still going. */
        ONGOING,
        /** Won: the creature joins. */
        WON,
        /** The challenger left the ring. */
        FLED,
        /** Time ran out (strength and worth). */
        TIMED_OUT,
        /** The challenger struck something during a trial of patience. */
        STRUCK,
        /** The creature is gone (died to something else, or left the world). */
        LOST
    }

    /**
     * Where a trial stands.
     *
     * @param health   the creature's health as a share of its max
     * @param ticks    ticks since the trial began
     * @param distance blocks between challenger and creature
     * @param struck   the challenger struck something since it began (patience only cares)
     * @param present  the creature is still alive and in the challenger's world
     */
    public static Outcome check(Goal g, double health, int ticks, double distance, boolean struck, boolean present) {
        if (!present) return Outcome.LOST;
        if (distance > g.ring()) return Outcome.FLED;
        if (g.kind().equals(PATIENCE)) {
            if (struck) return Outcome.STRUCK;
            return ticks >= g.seconds() * 20 ? Outcome.WON : Outcome.ONGOING;
        }
        if (health <= g.healthBelow()) return Outcome.WON;
        return ticks >= g.seconds() * 20 ? Outcome.TIMED_OUT : Outcome.ONGOING;
    }

    /** How far along a trial is, 0 to 1, for its bar. */
    public static double progress(Goal g, double health, int ticks) {
        if (g.kind().equals(PATIENCE)) return Math.min(1, ticks / (g.seconds() * 20.0));
        return Math.max(0, Math.min(1, (1 - health) / Math.max(0.01, 1 - g.healthBelow())));
    }
}
