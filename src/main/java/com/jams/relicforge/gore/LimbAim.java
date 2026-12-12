package com.jams.relicforge.gore;

import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.LimbLookup;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.core.gore.PosedPlan;
import com.jams.relicforge.entity.Facsimile;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Hitting what you aim at (Jams 2026-12-11, "posed boxes + precise aiming"): a creature with a body plan is struck
 * only where its limbs are, as they're drawn (core.gore.PosedPlan), not anywhere in its box; a zombie's reaching arms
 * count though they stick out of it. Both sides: the client's crosshair (client.gore.GoreAim), the server's gun rounds,
 * and the check on the limb a player's client says it hit.
 */
public final class LimbAim {
    private LimbAim() {}

    /** A creature this doesn't judge (no plan, a Facsimile with its own parts, a player, dead): use its box. */
    public static final double NOT_MINE = -2;

    /** How far a claimed hit may be off the limb it names, body pixels (lag, a swing's turn of the head). */
    static final double CLAIM_SLACK = 12;

    /**
     * How far along a world ray (unit {@code dir}) it first meets one of {@code e}'s limbs as drawn, writing the limb
     * into {@code limb[0]}; -1 if it passes between them, {@link #NOT_MINE} if this creature is judged by its box.
     */
    public static double hit(LivingEntity e, Vec3 o, Vec3 dir, int[] limb) {
        return hit(e, o, dir, limb, 1);
    }

    /** As above, the creature where it's drawn {@code partial} of the way through this tick (the client's crosshair). */
    public static double hit(LivingEntity e, Vec3 o, Vec3 dir, int[] limb, float partial) {
        if (!(e instanceof Mob) || e instanceof Facsimile || !e.isAlive()) return NOT_MINE;
        Limbs l = GorePlans.resolve(e);
        if (l == null || l.plan() == null) return NOT_MINE;
        double[][] r;
        if (partial >= 1) r = bodyRay(e, l, o, dir);
        else {
            BodyFrame at = GoreEvents.frame(e, l.plan());
            BodyFrame drawn = new BodyFrame(net.minecraft.util.Mth.lerp(partial, e.xo, e.getX()), net.minecraft.util.Mth.lerp(partial, e.yo, e.getY()),
                    net.minecraft.util.Mth.lerp(partial, e.zo, e.getZ()), net.minecraft.util.Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot), at.scale());
            r = GoreEvents.bodyRay(e, l, drawn, o, dir);
        }
        double[] f = LimbLookup.first(l.plan(), r[0], r[1], PosedPlan.goneMask(l.plan(), l.state()));
        if (f == null) return -1;
        if (limb != null) limb[0] = (int) f[0];
        return f[1] * dir.length();
    }

    static double[][] bodyRay(LivingEntity e, Limbs l, Vec3 o, Vec3 dir) {
        BodyFrame frame = GoreEvents.frame(e, l.plan());
        return GoreEvents.bodyRay(e, l, frame, o, dir);
    }

    // --- what a player's client says it hit ---------------------------------------------------------------------

    private static final Map<ServerPlayer, int[]> CLAIMS = new WeakHashMap<>();

    /** From the client: the creature and limb under its crosshair now (entity -1: none). */
    public static void claim(ServerPlayer p, int entityId, int limb) {
        if (entityId < 0) CLAIMS.remove(p);
        else CLAIMS.put(p, new int[]{entityId, limb});
    }

    /**
     * The limb {@code p} says it's aiming at on {@code e}, if it's there to hit and its look passes near it; else -1.
     * (A claim is only ever trusted this far: the server's own line from the player's eyes has to agree.)
     */
    public static int claimed(ServerPlayer p, LivingEntity e, Limbs l) {
        int[] c = CLAIMS.get(p);
        BodyPlan plan = l.plan();
        if (c == null || c[0] != e.getId() || plan == null || c[1] < 0 || c[1] >= plan.size()) return -1;
        if (LimbState.stage(l.state(), c[1]) == LimbState.GONE) return -1;
        if (p.distanceToSqr(e) > 12 * 12) return -1;
        double[][] r = bodyRay(e, l, p.getEyePosition(), p.getLookAngle());
        return LimbLookup.near(plan, c[1], r[0], r[1], CLAIM_SLACK) ? c[1] : -1;
    }
}
