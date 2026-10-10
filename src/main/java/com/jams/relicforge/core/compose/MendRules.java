package com.jams.relicforge.core.compose;

/**
 * Healing over time and coming back (rf226; runtime in effect.Mending and effect.Revival), beside the instant heal and
 * the ward:
 * <ul>
 *   <li>{@code mend} [share, seconds, interrupt]: share of the relic's damage heals back over seconds, a little each
 *   second; with interrupt, being hurt ends what's left. One mend per relic on each creature: casting again starts
 *   it over rather than stacking. Works on the creature hit, the caster, or the caster and allies.</li>
 *   <li>{@code undying} [seconds, health]: for seconds, the next blow that would kill leaves its bearer on health (a
 *   share of their most) instead, once. Not in a duel, and not against what ignores invulnerability (the void,
 *   /kill).</li>
 *   <li>{@code revive} [radius, window, health]: a player who fell within radius of where the power lands (or where
 *   the caster stands), no more than window seconds ago and not yet risen, gets up there on health. Not in
 *   hardcore.</li>
 * </ul>
 */
public final class MendRules {
    private MendRules() {}

    public static final double MAX_MEND_SECONDS = 30, MAX_UNDYING_SECONDS = 60, MAX_WINDOW = 300, MAX_REVIVE_RADIUS = 8;
    /** Most of the relic's damage one mend heals back, all told. */
    public static final double MAX_MEND_SHARE = 3;
    /** Ticks a saved creature can't be hurt again after undying catches them, so the next blow of a volley doesn't finish it. */
    public static final int UNDYING_GRACE = 20;

    /** What a mend heals each second when {@code total} heals over {@code seconds}. */
    public static double perSecond(double total, double seconds) {
        return seconds <= 0 ? total : total / Math.max(1, Math.round(seconds));
    }

    /** How many times a mend over {@code seconds} heals (once a second, at least once). */
    public static int pulses(double seconds) {
        return (int) Math.max(1, Math.round(seconds));
    }

    /** Health (of {@code max}) a creature is left on, for a health share: at least one point, never more than all. */
    public static float leftOn(float max, double share) {
        return (float) Math.max(1, Math.min(max, max * share));
    }

    /** Whether a fall {@code agoTicks} ago is still within a window of {@code windowSeconds}. */
    public static boolean withinWindow(long agoTicks, double windowSeconds) {
        return agoTicks >= 0 && agoTicks <= windowSeconds * 20;
    }

    /** Why a mend, undying or revive effect can't be used, or null. */
    public static String problem(EffectSpec e) {
        String t = e.target();
        switch (e.type()) {
            case "mend", "undying" -> {
                if (t.equals("point")) return e.type() + " works on what the power hits, you, or your allies (\"target\", \"self\" or \"allies\")";
            }
            case "revive" -> {
                if (!t.equals("point") && !t.equals("self")) return "revive reaches the fallen where the power lands (\"point\") or where you stand (\"self\")";
            }
            default -> {}
        }
        switch (e.type()) {
            case "mend" -> {
                double share = e.num("share", 0.4);
                if (share <= 0 || share > MAX_MEND_SHARE) return "mend heals a share above 0 and at most " + (int) MAX_MEND_SHARE;
                double s = e.num("seconds", 8);
                if (s < 1 || s > MAX_MEND_SECONDS) return "mend lasts 1 to " + (int) MAX_MEND_SECONDS + " seconds";
            }
            case "undying" -> {
                double s = e.num("seconds", 10);
                if (s <= 0 || s > MAX_UNDYING_SECONDS) return "undying lasts 1 to " + (int) MAX_UNDYING_SECONDS + " seconds";
                double h = e.num("health", 0.3);
                if (h <= 0 || h > 1) return "undying's health is a share above 0 and at most 1";
            }
            case "revive" -> {
                double r = e.num("radius", 4);
                if (r <= 0 || r > MAX_REVIVE_RADIUS) return "revive reaches 1 to " + (int) MAX_REVIVE_RADIUS + " blocks";
                double w = e.num("window", 60);
                if (w <= 0 || w > MAX_WINDOW) return "revive's window is 1 to " + (int) MAX_WINDOW + " seconds";
                double h = e.num("health", 0.5);
                if (h <= 0 || h > 1) return "revive's health is a share above 0 and at most 1";
            }
            default -> {}
        }
        return null;
    }
}
