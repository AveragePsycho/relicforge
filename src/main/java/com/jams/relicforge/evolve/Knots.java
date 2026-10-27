package com.jams.relicforge.evolve;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.rank.Evolutions;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;

/**
 * A Knotted relic's casts (the Dragon's evolution, Nether/End step 8, core.rank.Evolutions): each also carries its
 * partner's payloads at {@link Evolutions#KNOT_SHARE}: the partner's hit on top of its own, the partner's control and
 * composed payloads at half strength, on the caster too where they act on the caster. The knot is slack (nothing
 * rides) while the partner isn't in the caster's core; only a player's core holds a partner.
 */
public final class Knots {
    private Knots() {}

    /** The partner tied to {@code g} and in {@code caster}'s core, or null (no knot, slack, not a player). */
    @Nullable
    public static RelicGenome partner(LivingEntity caster, RelicGenome g) {
        long seed = Evolutions.partner(g);
        if (seed == 0 || !(caster instanceof Player p)) return null;
        SpatialCore core = SpatialCore.get(p).orElse(null);
        return core == null ? null : partner(core, seed);
    }

    /** The relic with {@code seed} in the core, or null. */
    @Nullable
    public static RelicGenome partner(SpatialCore core, long seed) {
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome g = core.genome(i);
            if (g != null && g.seed() == seed) return g;
        }
        return null;
    }

    /** The seat the partner of the relic in {@code seat} sits in, or -1. */
    public static int partnerSeat(SpatialCore core, int seat) {
        RelicGenome g = core.genome(seat);
        long seed = g == null ? 0 : Evolutions.partner(g);
        if (seed == 0) return -1;
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome o = core.genome(i);
            if (i != seat && o != null && o.seed() == seed) return i;
        }
        return -1;
    }

    /** The firing the partner's payloads ride: its genome (its own knot left off, so nothing rides twice) at the share. */
    @Nullable
    private static CastContext riding(CastContext ctx) {
        RelicGenome partner = partner(ctx.caster(), ctx.genome());
        if (partner == null) return null;
        RelicGenome plain = partner.withRank(partner.rank().withEvolution(""));
        return ctx.withGenome(plain).withIntensity(ctx.intensity() * Evolutions.KNOT_SHARE);
    }

    /** On each target the cast hits: the partner's hit, control and composed payloads, at the share. */
    public static void onHit(CastContext ctx, LivingEntity target) {
        CastContext k = riding(ctx);
        if (k == null || !target.isAlive()) return;
        var payloads = k.genome().payloads();
        double share = EffectProfile.hitShare(payloads, RelicContent.pool(), ctx.scale());
        if (share > 0) {
            AfflictionService.damage(k, target, ctx.profile().damage() * share * k.intensity(),
                    EffectProfile.hitType(payloads, RelicContent.pool()));
        }
        if (!target.isAlive()) return;
        PayloadApplier.controls(k, target, payloads);
        EffectPrimitives.applyToTarget(k, EffectPrimitives.payloadEffects(k.genome()), target);
    }

    /** Once a firing, the partner's payloads that act on the caster. */
    public static void onSelf(CastContext ctx) {
        CastContext k = riding(ctx);
        if (k != null) EffectPrimitives.applyToSelf(k, EffectPrimitives.payloadEffects(k.genome()));
    }
}
