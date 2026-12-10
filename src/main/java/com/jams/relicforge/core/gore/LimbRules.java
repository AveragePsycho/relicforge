package com.jams.relicforge.core.gore;

/**
 * How a blow changes a limb (design: limb health and stages; Jams 2026-12-10 Q4). A limb's health is a share of the
 * creature's max health, kept as the fraction left (1 whole, 0 spent); it is a tracker beside the creature's health,
 * not a second bar. Stages: over 60% whole, 30-60% hurt, under 30% broken, gone when spent. A limb comes off only
 * once it is Broken, or at once if a single blow deals at least {@link #ONE_BLOW} times the limb's full health. Only
 * some families can take a limb away (sever, pulp, ash, drip, burn off, erase, slice); a frozen Broken limb shatters
 * on the next crushing or piercing blow. Stages never go down from a blow.
 */
public final class LimbRules {
    private LimbRules() {}

    /** A single blow severs a limb that isn't yet Broken only if it deals this many times the limb's health. */
    public static final double ONE_BLOW = 2.5;
    public static final double HURT_BELOW = 0.85, BROKEN_BELOW = 0.45;
    /**
     * A vital head comes off (and kills) only once the creature is down to this share of its max health, or from a
     * blow of at least this share (Jams playtest 2026-12-10: four punches to the head killed almost anything).
     */
    public static final double HEAD_KILL_SHARE = 0.5;
    /** What's left of a limb held at Broken by a blow that couldn't take it off. */
    static final float CLAMP = 0.01f;

    /** What a blow did: the new packed state, the stage before and after, and whether it killed (a vital head gone). */
    public record Outcome(long state, int before, int after, boolean killed) {
        public boolean changed() {
            return after != before;
        }

        public boolean gone() {
            return after == LimbState.GONE && before != LimbState.GONE;
        }
    }

    /** Whether a family can take a limb away once it is spent. */
    public static boolean takes(WoundFamily f) {
        return f.severs() || f == WoundFamily.BURN || f == WoundFamily.CORRODE || f == WoundFamily.SHOCK;
    }

    public static int stageFor(double left) {
        return left > HURT_BELOW ? LimbState.WHOLE : left > BROKEN_BELOW ? LimbState.HURT : LimbState.BROKEN;
    }

    /**
     * Applies a blow of {@code damage} (after armour) to limb {@code limb}. {@code health} holds each limb's
     * fraction left and is changed in place.
     */
    public static Outcome apply(BodyPlan plan, float[] health, long state, int limb, double damage, double maxHealth,
                                WoundFamily family, int side) {
        return apply(plan, health, state, limb, damage, maxHealth, family, side, false);
    }

    /**
     * As {@link #apply}, for a boss's breakable parts (Jams Q12, approach 6) when {@code boss}: no one-blow severs, the
     * head never comes off (no blow ends the fight early), and a part only comes off while at least one other of its
     * kind is still on (it never loses the last limb it fights with).
     */
    public static Outcome apply(BodyPlan plan, float[] health, long state, int limb, double damage, double maxHealth,
                                WoundFamily family, int side, boolean boss) {
        return apply(plan, health, state, limb, damage, maxHealth, family, side, boss, true);
    }

    /** Whether a blow of {@code damage} on a creature at {@code health} of {@code max} may take its vital head. */
    public static boolean headMayGo(double health, double damage, double max) {
        return health - damage <= max * HEAD_KILL_SHARE || damage >= max * HEAD_KILL_SHARE;
    }

    /** As above; {@code headMayGo} false holds a vital head at Broken ({@link #headMayGo}). */
    public static Outcome apply(BodyPlan plan, float[] health, long state, int limb, double damage, double maxHealth,
                                WoundFamily family, int side, boolean boss, boolean headMayGo) {
        int before = LimbState.stage(state, limb);
        if (family == null || family == WoundFamily.NONE || limb < 0 || limb >= plan.size() || before == LimbState.GONE
                || damage <= 0) {
            return new Outcome(state, before, before, false);
        }
        BodyPlan.Limb l = plan.limb(limb);
        if (family == WoundFamily.MIND && l.role() != BodyPlan.Role.HEAD) return new Outcome(state, before, before, false);
        double limbMax = Math.max(1, l.share() * maxHealth);
        double frac = damage / limbMax;
        double left = health[limb] - frac;
        int after;
        WoundFamily prior = LimbState.family(state, limb);
        boolean trunk = l.role() == BodyPlan.Role.TRUNK || (!headMayGo && l.role() == BodyPlan.Role.HEAD && plan.headVital());
        if (!trunk && (!boss || bossMayLose(plan, state, limb)) && before == LimbState.BROKEN && prior == WoundFamily.FREEZE
                && (family == WoundFamily.CRUSH || family == WoundFamily.PIERCE || family == WoundFamily.BLAST)) {
            // Frozen brittle: it shatters, and keeps the frost as its look.
            health[limb] = 0;
            return finish(plan, state, limb, before, LimbState.GONE, WoundFamily.FREEZE, side);
        }
        if (left <= 0) {
            boolean mayTake = !trunk && takes(family) && family != WoundFamily.MIND && (!boss || bossMayLose(plan, state, limb));
            if (mayTake && (before == LimbState.BROKEN || (!boss && frac >= ONE_BLOW))) {
                health[limb] = 0;
                after = LimbState.GONE;
            } else {
                health[limb] = CLAMP;
                after = LimbState.BROKEN;
            }
        } else {
            health[limb] = (float) left;
            after = Math.max(before, stageFor(left));
        }
        if (family == WoundFamily.MIND) after = Math.min(after, LimbState.BROKEN);
        return finish(plan, state, limb, before, after, family, side);
    }

    /** A boss can lose this part: not its head, and another of the same kind is still on. */
    static boolean bossMayLose(BodyPlan plan, long state, int limb) {
        BodyPlan.Role role = plan.limb(limb).role();
        if (role == BodyPlan.Role.HEAD || role == BodyPlan.Role.TRUNK) return false;
        for (int i : plan.of(role)) if (i != limb && LimbState.stage(state, i) != LimbState.GONE) return true;
        return false;
    }

    private static Outcome finish(BodyPlan plan, long state, int limb, int before, int after, WoundFamily family, int side) {
        long s = after > before ? LimbState.with(state, limb, after, family, side) : state;
        boolean killed = after == LimbState.GONE && plan.limb(limb).role() == BodyPlan.Role.HEAD && plan.headVital();
        return new Outcome(s, before, after, killed);
    }

    /** A killing blow with this share of max health left over takes off the limb it hit (impact pass V8 A). */
    public static final double OVERKILL = 0.5;
    /** A blast kill with this much left over throws every limb facing it. */
    public static final double BLAST_OVERKILL = 0.25;

    /**
     * What a killing blow does past death (impact pass step 5): {@code over} health left over takes off the limb it
     * hit (never the trunk) when it's at least {@link #OVERKILL} of {@code max}; a cutting kill to the head takes the
     * head whatever is left over; a blast kill ({@code blast}: each limb's share of it, or null) with
     * {@link #BLAST_OVERKILL} over throws every limb that faced it. Bosses keep their bodies (their deaths are their
     * own).
     */
    public static long overkill(BodyPlan plan, long state, int limb, float[] blast, WoundFamily family, int side, double over, double max, boolean boss) {
        if (boss || family == null || !family.wounds() || plan == null) return state;
        if (blast != null) {
            if (over < max * BLAST_OVERKILL) return state;
            for (int i = 0; i < plan.size() && i < blast.length; i++) {
                if (blast[i] >= 0.6f && plan.limb(i).role() != BodyPlan.Role.TRUNK) state = LimbState.with(state, i, LimbState.GONE, family, side);
            }
            return state;
        }
        if (limb < 0 || limb >= plan.size() || plan.limb(limb).role() == BodyPlan.Role.TRUNK) return state;
        boolean head = plan.limb(limb).role() == BodyPlan.Role.HEAD;
        if ((head && family == WoundFamily.CUT) || over >= max * OVERKILL) state = LimbState.with(state, limb, LimbState.GONE, family, side);
        return state;
    }
}
