package com.jams.relicforge.core.gore;

/**
 * Which way of moving a body falls back on, from its leg inventory alone (design: "Applying it to any mob", gait by
 * leg inventory). No per-mob keyframes: the client's pose layers read this and hand legs to IK together.
 */
public enum GaitPick {
    /** Every leg works: the creature's own walk animation. */
    ANIMATED,
    /** One leg hurt or broken on a biped: short step on it, long step on the good one. */
    LIMP,
    /** A biped's leg Broken past use or both legs bad: the bad leg dragged behind. */
    DRAG,
    /** A biped with one leg gone: hops on the other. */
    HOP,
    /** No working legs: pulls itself along by its arms or trunk. */
    CRAWL,
    /** A quadruped short one leg: three-legged hobble, body leaning off the gap. */
    TRIPOD,
    /** A quadruped with both front or both back legs out: scoots on the pair it has. */
    SCOOT,
    /** Nothing left to stand on and nothing to pull with: lies where it falls, turns to face. */
    FALLEN,
    /** Many legs, some gone: the rest spread out evenly and the walk carries on. */
    REGROUPED;

    public static GaitPick of(BodyPlan plan, long state) {
        int[] legs = plan.of(BodyPlan.Role.LEG);
        if (legs.length == 0) return ANIMATED;
        int whole = 0, hurt = 0, broken = 0, gone = 0;
        for (int i : legs) {
            switch (LimbState.stage(state, i)) {
                case LimbState.WHOLE -> whole++;
                case LimbState.HURT -> hurt++;
                case LimbState.BROKEN -> broken++;
                default -> gone++;
            }
        }
        if (hurt == 0 && broken == 0 && gone == 0) return ANIMATED;
        int working = whole + hurt;
        if (working == 0) {
            for (int i : plan.of(BodyPlan.Role.ARM)) if (LimbState.stage(state, i) < LimbState.GONE) return CRAWL;
            return broken > 0 ? CRAWL : FALLEN;
        }
        if (legs.length > 4) return gone + broken == 0 ? ANIMATED : REGROUPED;
        if (legs.length <= 2) {
            if (gone > 0) return HOP;
            if (broken > 0) return DRAG;
            return LIMP;
        }
        // Four legs (or three): front pair is the first half of the legs in plan order, back pair the rest.
        int bad = broken + gone;
        if (bad == 0) return LIMP;
        if (bad == 1) return TRIPOD;
        int half = legs.length / 2, badFront = 0, badBack = 0;
        for (int k = 0; k < legs.length; k++) {
            if (LimbState.stage(state, legs[k]) >= LimbState.BROKEN) {
                if (k < half) badFront++;
                else badBack++;
            }
        }
        if (badFront == half || badBack == legs.length - half) return SCOOT;
        return working >= 2 ? TRIPOD : CRAWL;
    }
}
