package com.jams.relicforge.core.gore;

import com.jams.relicforge.core.horde.AgentEvents;

/**
 * Whether a body can use a limb (a move that needs an arm, a leg, the head): false once that limb is Broken or gone.
 * One question for both kinds of body: a creature's limb state (gore.Limbs: its BodyPlan and LimbState) and a crowd
 * agent's lost and Broken masks (Horde.lostParts / brokenParts, CrowdBodies.lost / broken). For an entity in game code,
 * {@code gore.Limbs.unusable(entity, role, side)} reads its capability and calls the first form. Pure.
 */
public final class LimbQuery {
    private LimbQuery() {}

    /**
     * A creature: true when every limb of {@code role} on {@code side} (-1 left, +1 right, 0 any side) is Broken or
     * gone. A plan with no such limb answers false (nothing to lose).
     */
    public static boolean unusable(BodyPlan plan, long state, BodyPlan.Role role, int side) {
        if (plan == null) return false;
        boolean any = false;
        for (int slot : plan.of(role)) {
            if (side != 0 && plan.limb(slot).side() != side) continue;
            any = true;
            if (LimbState.stage(state, slot) < LimbState.BROKEN) return false;
        }
        return any;
    }

    /**
     * A crowd agent: true when its limb of {@code role} on {@code side} is Broken or gone (side 0: both arms, or both
     * legs). Arms and legs can be Broken or lost, the head only lost; a body cut in two has lost its arms and head too.
     */
    public static boolean unusable(int lostParts, int brokenParts, BodyPlan.Role role, int side) {
        int lost = lostParts;
        if ((lost & AgentEvents.LOST_HALF) != 0) lost |= AgentEvents.LOST_ARM_L | AgentEvents.LOST_ARM_R | AgentEvents.LOST_HEAD;
        int gone = lost | brokenParts;
        int l, r;
        switch (role) {
            case ARM -> { l = AgentEvents.LOST_ARM_L; r = AgentEvents.LOST_ARM_R; }
            case LEG -> { l = AgentEvents.LOST_LEG_L; r = AgentEvents.LOST_LEG_R; }
            case HEAD -> { return (lost & AgentEvents.LOST_HEAD) != 0; }
            default -> { return false; }
        }
        if (side < 0) return (gone & l) != 0;
        if (side > 0) return (gone & r) != 0;
        return (gone & l) != 0 && (gone & r) != 0;
    }
}
