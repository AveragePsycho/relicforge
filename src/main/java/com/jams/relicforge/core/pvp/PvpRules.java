package com.jams.relicforge.core.pvp;

/**
 * Backrooms PvP (pvp/backrooms-pvp-design.md, Jams's answers P1-P12, all A). Where players may hurt each other, what a
 * kill is worth and the rules that keep it from being farmed. Pure; pvp.PvpZones and pvp.PvpKills apply it.
 *
 * <ul>
 *   <li><b>Where (P1A, P2A).</b> Both players in the Backrooms (any level, the Abyss too) with {@code backrooms} on:
 *       allowed, unless a Department Head's fight is on where they stand and {@code lairs} is off. Anywhere else only
 *       with {@code elsewhere} on, and then as server.properties says.</li>
 *   <li><b>Worth (P4A).</b> {@link #disparity}: x2 for every 10 the victim's {@link Standing} is above the killer's,
 *       capped at {@link #DISPARITY_CAP}; an equal is a Note; from {@link #DOWN_FADE} below, nothing.</li>
 *   <li><b>Notice (P7A).</b> Each kill of someone {@link #PUNCH_DOWN} or more below you is a point; points fade one an
 *       in-game day; at {@link #NOTICED_AT} you're Noticed and stand {@link #NOTICE_BOOST} higher to whoever kills you.</li>
 *   <li><b>Grievance (P8A).</b> Killed by a player: your next kill of them within {@link #GRIEVANCE_TICKS} carries the
 *       Grievance qualifier.</li>
 *   <li><b>Polish audit 2026-10-25 P8 (Q12 A).</b> PvP stays on, but an area hit spares a player you haven't fought
 *       ({@link #spared}): only a direct blow (melee, a shot, a power aimed at them) starts a fight, which then lasts
 *       {@link #FIGHT_TICKS} after the last direct blow either way. Falling in by accident gives a longer grace than
 *       walking in. Outside the Backrooms {@link Elsewhere#OFF} is the default (Jams 2026-10-28: the overworld stays PvE).</li>
 * </ul>
 */
public final class PvpRules {
    private PvpRules() {}

    /** A player's base worth as a deed, before the disparity: an equal's kill is a Note. */
    public static final double BASE = 20;
    /** The most the disparity multiplies. */
    public static final double DISPARITY_CAP = 6;
    /** Standing below the killer's from which a kill is worth nothing; between this and 0 its worth fades in. */
    public static final double DOWN_FADE = 5;

    /** Gap (victim below killer) that counts as punching down. */
    public static final double PUNCH_DOWN = 15;
    /** Notice points that make a player Noticed. */
    public static final double NOTICED_AT = 3;
    /** How much higher a Noticed player stands to whoever kills them. */
    public static final double NOTICE_BOOST = 15;
    /** Ticks for one Notice point to fade (an in-game day). */
    public static final long NOTICE_FADE = 24000;

    /** How long a Grievance against your killer lasts (three in-game days). */
    public static final long GRIEVANCE_TICKS = 3 * 24000;

    /** Ticks after arriving on a level that a victim is worth nothing (two minutes). */
    public static final long FRESH_TICKS = 2400;
    /** A victim who has neither moved under their own power nor hurt anyone in this long is idle: worth nothing. */
    public static final long IDLE_TICKS = 600;
    /** The window the killer's share of the victim's harm is read over, and the share they need. */
    public static final long CREDIT_TICKS = 200;
    public static final double CREDIT_SHARE = 0.5;
    /** Victims under this level are worth nothing. */
    public static final int MIN_LEVEL = 5;
    /** Kill-trading: within this long of each other, a third kill between the same two players pays nothing. */
    public static final long TRADE_TICKS = 24000;
    /** A share of a Crew kill: who dealt or tanked this much of the victim's harm helped (as party deeds). */
    public static final double HELPED = 0.15;
    /** No reward for killing someone who shared your Crew this recently (30 minutes). */
    public static final long CREW_RECENT = 36000;

    /** PvP heat (P12A): each player blow warms both by this, never past {@link #HEAT_CAP} from PvP alone. */
    public static final double HEAT_PER_HIT = 0.02, HEAT_CAP = 0.6;
    /** Facsimiles this close to a PvP blow drift toward the noise, at most once a second per fighter. */
    public static final double DRIFT_RADIUS = 24;

    /** How long a fight between two players lasts after the last direct blow either way (30 s). */
    public static final long FIGHT_TICKS = 600;

    /** PvP outside the Backrooms: as server.properties says, always, or never. */
    public enum Elsewhere { FOLLOW, ON, OFF }

    /** Whether players may fight outside the Backrooms, with {@code vanilla} what server.properties says. */
    public static boolean elsewhere(Elsewhere mode, boolean vanilla) {
        return mode == Elsewhere.ON || mode == Elsewhere.FOLLOW && vanilla;
    }

    /**
     * Whether a hit on a player is spared: not {@code direct} (an area power, a cloud, a blast caught in passing), and
     * no fight between the two since {@code lastFought} (Long.MIN_VALUE for never).
     */
    public static boolean spared(boolean direct, long lastFought, long now) {
        return !direct && !recent(lastFought, now, FIGHT_TICKS);
    }

    /** Seconds of arrival grace: {@code accident}'s when falling in by accident, if longer. */
    public static int grace(int walked, int accident, boolean byAccident) {
        return byAccident ? Math.max(walked, accident) : walked;
    }

    /** {@link #allowed}, with PvP outside the Backrooms decided by {@code mode} and server.properties. */
    public static boolean allowed(boolean inA, boolean inB, boolean backrooms, boolean lairs, boolean lairFight, Elsewhere mode,
                                  boolean vanilla) {
        return allowed(inA, inB, backrooms, lairs, lairFight, elsewhere(mode, vanilla), true);
    }

    /**
     * Whether two players may hurt each other.
     *
     * @param inA        whether the first stands in the Backrooms
     * @param inB        whether the second does
     * @param lairFight  whether a Department Head's fight is on where either stands
     * @param vanilla    what server.properties says
     */
    public static boolean allowed(boolean inA, boolean inB, boolean backrooms, boolean lairs, boolean lairFight, boolean elsewhere,
                                  boolean vanilla) {
        if (backrooms && inA && inB) return lairs || !lairFight;
        if (backrooms && (inA || inB)) return false; // one in, one out: a blow across the boundary
        return elsewhere && vanilla;
    }

    /** What a kill is worth for this gap (victim's Standing minus the killer's): 0, fading in to 1 at 0, x2 per 10, capped. */
    public static double disparity(double gap) {
        if (gap <= -DOWN_FADE) return 0;
        if (gap < 0) return (gap + DOWN_FADE) / DOWN_FADE;
        return Math.min(DISPARITY_CAP, Math.pow(2, gap / 10.0));
    }

    /** Notice points left after {@code ticks}. */
    public static double cooled(double points, long ticks) {
        if (ticks <= 0) return Math.max(0, points);
        return Math.max(0, points - ticks / (double) NOTICE_FADE);
    }

    public static boolean noticed(double points) {
        return points >= NOTICED_AT - 1e-9;
    }

    /** Whether a kill at this gap is punching down. */
    public static boolean punchingDown(double gap) {
        return gap <= -PUNCH_DOWN;
    }

    /**
     * Kill-trading: the killer killed this victim before and the victim killed them back, both within {@link #TRADE_TICKS}
     * of now. The first kill and its revenge pay; the third between them doesn't. Times are Long.MIN_VALUE for never.
     */
    public static boolean traded(long killerKilledVictimAt, long victimKilledKillerAt, long now) {
        return recent(killerKilledVictimAt, now, TRADE_TICKS) && recent(victimKilledKillerAt, now, TRADE_TICKS);
    }

    /** Whether a Grievance filed at {@code filedAt} still holds. */
    public static boolean grievance(long filedAt, long now) {
        return recent(filedAt, now, GRIEVANCE_TICKS);
    }

    static boolean recent(long at, long now, long window) {
        return at != Long.MIN_VALUE && now - at >= 0 && now - at <= window;
    }

    /**
     * Why a kill pays nothing, or null when it counts. {@code killerShare} is the killer's side's share of the victim's
     * harm over {@link #CREDIT_TICKS}; {@code arrivedAgo} and {@code idleFor} are the victim's.
     */
    public static String refused(double killerShare, long arrivedAgo, long idleFor, int victimLevel, boolean recentCrew, boolean traded) {
        if (killerShare < CREDIT_SHARE) return "share";
        if (arrivedAgo < FRESH_TICKS) return "fresh";
        if (idleFor > IDLE_TICKS) return "idle";
        if (victimLevel < MIN_LEVEL) return "low";
        if (recentCrew) return "crew";
        if (traded) return "traded";
        return null;
    }

    /** PvP heat after a blow. */
    public static double heat(double heat) {
        if (heat >= HEAT_CAP) return heat;
        return Math.min(HEAT_CAP, heat + HEAT_PER_HIT);
    }
}
