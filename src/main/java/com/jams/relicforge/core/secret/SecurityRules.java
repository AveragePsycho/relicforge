package com.jams.relicforge.core.secret;

/**
 * The Research Floor's security numbers (plan 3, secret.Security). Pure.
 */
public final class SecurityRules {
    private SecurityRules() {}

    /** How long the alarm sounds after the last offence: a minute. */
    public static final int ALARM_TICKS = 1200;
    /** How long a dock stands empty after its defender is destroyed: five minutes. */
    public static final int DOCK_REST = 6000;
    /** How long the Head of Security rests in its cradle after it's let go: half an hour (a keycard wakes it anyway). */
    public static final int HEAD_REST = 36000;
    /** A sentry's lens charge, its reach and its rest between bolts. */
    public static final int CHARGE = 30, SENTRY_RANGE = 32, SENTRY_COOLDOWN = 50;
    /** A sentry's bolt against its own melee. */
    public static final double BOLT_SCALE = 0.8;
    /** How far a seeker sees to light someone up. */
    public static final int SEEKER_SIGHT = 20;

    /** Whether a plan-local position is inside the Security hall (walking in sets the alarm off). */
    public static boolean inHall(ResearchPlan plan, int x, int y, int z) {
        int[] h = plan.hall;
        return x >= h[0] && x <= h[3] && z >= h[2] && z <= h[5] && y >= h[1] && y <= h[4];
    }
}
