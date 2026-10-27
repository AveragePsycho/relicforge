package com.jams.relicforge.sundry;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.Triggers;
import com.jams.relicforge.effect.RelicScheduler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * How a sundry's relic goes off (design v2.1): through the same effect runtime a seated relic's cast does, as a relic of the
 * sundry's rank, paid for in uses instead of Mana or Stamina. A sundry has no seat, so the seat-bound parts of a cast (kits,
 * aims, toggles, cornerstones) never roll on one in the first place (core.sundry.SundryPool).
 */
public final class SundryCaster {
    private SundryCaster() {}

    /** Not a seat: what the HUD's refusal and the form break are told. */
    static final int NO_SEAT = -1;

    /** Whether {@code p} can use a sundry now; refuses with the thunk (no words, S7) when not. */
    static boolean free(ServerPlayer p) {
        if (p.isSpectator()) return false;
        boolean stunned = p.hasEffect(com.jams.relicforge.registry.ModEffects.STUNNED.get());
        boolean nulled = com.jams.relicforge.effect.NullZones.silenced(p) || com.jams.relicforge.effect.NullZones.nullified(p);
        if (!stunned && !nulled && !com.jams.relicforge.party.CrewDowned.down(p)) return true;
        if (nulled) com.jams.relicforge.effect.NullZones.fizzle(p.serverLevel(), p.getEyePosition().add(p.getLookAngle().scale(0.6)));
        com.jams.relicforge.juice.Juice.refused(p, NO_SEAT, JuiceRules.Refusal.OTHER);
        return false;
    }

    public static CastProfile profile(RelicGenome relic) {
        return CastProfile.of(relic, RelicContent.pool());
    }

    /** From the hand, where the player looks. */
    static void fire(ServerPlayer p, RelicGenome relic) {
        sideEffects(p, relic);
        EffectRunner.fire(CastContext.of(p, relic, 1.0));
    }

    /** From a spot away from the player (where a figurine stands, where a packet landed), facing {@code look}. */
    static void fireFrom(ServerPlayer p, RelicGenome relic, Vec3 feet, Vec3 look) {
        sideEffects(p, relic);
        EffectRunner.fire(CastContext.of(p, relic, 1.0).from(feet, flat(look)));
    }

    /** One pulse of a held lens: {@code interval} ticks' worth. */
    static void pulse(ServerPlayer p, RelicGenome relic, int interval) {
        CastProfile profile = profile(relic);
        EffectRunner.fire(CastContext.of(p, relic, profile, interval / 20.0, true, interval));
    }

    /** Ticks between a lens's pulses. */
    static int pulseTicks(RelicGenome relic) {
        return com.jams.relicforge.cast.CastingService.pulseTicks(CastMode.CHANNEL, relic.delivery());
    }

    /**
     * An armed fuse going off on its trigger, aimed as a seated reactive relic of that trigger would be: at whoever set it
     * off, at the spot, ahead, at the nearest foe. False if it couldn't (nobody to aim at, its conditions don't hold).
     */
    static boolean fireReactive(ServerPlayer p, RelicGenome relic, @Nullable Entity source, @Nullable Vec3 at) {
        Triggers.Spec t = Triggers.of(relic.trigger(), RelicContent.pool());
        if (!com.jams.relicforge.role.ReactiveService.holds(t, p, source, relic.seed())) return false;
        LivingEntity nearest = t.aim() == Triggers.Aim.NEAREST ? com.jams.relicforge.support.Allies.nearestFoe(p, Triggers.NEAREST_RANGE) : null;
        if (t.aim() == Triggers.Aim.NEAREST && nearest == null) return false;
        CastContext ctx = CastContext.of(p, relic, 1.0);
        Vec3 flat = flat(p.getLookAngle());
        switch (t.aim()) {
            case SOURCE -> {
                if (source != null && source.isAlive()) ctx = ctx.aimed(source.getBoundingBox().getCenter().subtract(p.getEyePosition()));
                else if (at != null && at.distanceToSqr(p.getEyePosition()) > 0.25) ctx = ctx.aimed(at.subtract(p.getEyePosition()));
            }
            case SELF -> ctx = ctx.aimed(new Vec3(0, -1, 0));
            case AHEAD -> ctx = ctx.aimed(flat);
            case VICTIM -> { if (at != null) ctx = ctx.from(at, flat); }
            case NEAREST -> ctx = ctx.aimed(nearest.getBoundingBox().getCenter().subtract(p.getEyePosition()));
        }
        final CastContext firing = ctx;
        RelicScheduler.later(1, () -> {
            if (!p.isAlive() || p.isRemoved() || p.level() != firing.level()) return;
            EffectRunner.fire(firing);
        });
        sideEffects(p, relic);
        return true;
    }

    /** A creature using the sundry it carries (S10 A), at {@code target}. */
    static void fireMob(Mob mob, RelicGenome relic, LivingEntity target) {
        CastProfile profile = profile(relic);
        Vec3 aim = com.jams.relicforge.bearer.BearerService.aim(mob, target, relic, profile);
        EffectRunner.fire(CastContext.of(mob, relic, profile, 1.0, false, 0).aimed(aim));
    }

    /** What every cast sets off besides itself (as CastingService's), for a power with no seat. */
    private static void sideEffects(ServerPlayer p, RelicGenome relic) {
        com.jams.relicforge.form.FormService.breakForm(p, NO_SEAT, true);
        com.jams.relicforge.stealth.Vanish.reveal(p, NO_SEAT);
        com.jams.relicforge.backrooms.LibraryNoise.cast(p, relic);
        com.jams.relicforge.alchemy.Seals.cast(p);
    }

    static Vec3 flat(Vec3 look) {
        Vec3 f = new Vec3(look.x, 0, look.z);
        return f.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : f.normalize();
    }
}
