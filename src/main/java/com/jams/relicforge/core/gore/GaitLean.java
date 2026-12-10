package com.jams.relicforge.core.gore;

/**
 * How a whole wounded body leans and sinks for its gait (design "Gait by leg inventory": tripod lists toward the gap,
 * scoot drops the chest, a quadruped short a side falls on it, a many-legged body tips toward the side that lost
 * most). Worked out from the plan and the packed state alone, so any model gets the same lean: the client turns the
 * whole figure by it about its feet. Body space: {@code roll} > 0 dips the creature's right side, {@code pitch} > 0
 * dips its front, both radians; {@code drop} is how far it sinks, as a share of its leg length.
 */
public record GaitLean(double roll, double pitch, double drop) {
    public static final GaitLean NONE = new GaitLean(0, 0, 0);

    /** A tripod's list toward the gap and its dip that way, radians. */
    static final double TRIPOD_ROLL = 0.14, TRIPOD_PITCH = 0.10;
    /** A scoot's chest (or hindquarters) down on the ground, radians. */
    static final double SCOOT_PITCH = 0.32;
    /** Lying on its side. */
    static final double SIDE_ROLL = 1.35;
    /** A many-legged body's tip per leg lost on one side more than the other, and its most. */
    public static final double REGROUP_ROLL = 0.07, REGROUP_MAX = 0.25;

    public static GaitLean of(BodyPlan plan, long state, GaitPick gait) {
        int[] legs = plan.of(BodyPlan.Role.LEG);
        if (legs.length == 0) return NONE;
        int half = legs.length / 2;
        double badRight = 0, badLeft = 0, badFront = 0, badBack = 0;
        for (int k = 0; k < legs.length; k++) {
            if (LimbState.stage(state, legs[k]) < LimbState.BROKEN) continue;
            int side = plan.limb(legs[k]).side();
            if (side > 0) badRight++;
            else if (side < 0) badLeft++;
            if (k < half) badFront++;
            else badBack++;
        }
        double sideSign = Math.signum(badRight - badLeft), endSign = Math.signum(badFront - badBack);
        return switch (gait) {
            case TRIPOD -> new GaitLean(TRIPOD_ROLL * sideSign, TRIPOD_PITCH * endSign, 0.12);
            case SCOOT -> new GaitLean(0, SCOOT_PITCH * endSign, 0.25);
            case ON_SIDE -> new GaitLean(SIDE_ROLL * (sideSign == 0 ? 1 : sideSign), 0, 0.55);
            case REGROUPED -> new GaitLean(Math.max(-REGROUP_MAX, Math.min(REGROUP_MAX, REGROUP_ROLL * (badRight - badLeft))), 0, 0.08 * (badRight + badLeft));
            case CRAWL, FALLEN -> plan.kind() == BodyPlan.Kind.BIPED ? NONE : new GaitLean(0, 0, 0.9);
            default -> NONE;
        };
    }

    /**
     * How tall the creature's box stays for its gait, a share of its standing height (1: standing), so a creature
     * lying on the ground is hit where it lies (Jams playtest 2026-12-10: boxes left standing over crawlers).
     */
    public static double height(BodyPlan plan, GaitPick gait) {
        return switch (gait) {
            case CRAWL, FALLEN -> plan.kind() == BodyPlan.Kind.BIPED ? 0.32 : 0.55;
            case ON_SIDE -> 0.65;
            case SCOOT -> 0.8;
            default -> 1;
        };
    }

    /** The width a creature lying full length along the ground needs, blocks: a crawling biped is as long as it was tall. */
    public static double width(BodyPlan plan, GaitPick gait, double width) {
        return (gait == GaitPick.CRAWL || gait == GaitPick.FALLEN) && plan.kind() == BodyPlan.Kind.BIPED ? Math.max(width, 0.9) : width;
    }
}
