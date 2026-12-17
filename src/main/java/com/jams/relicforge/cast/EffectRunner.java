package com.jams.relicforge.cast;

import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.effect.LingeringZone;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.TerrainSpikes;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Runs a firing end to end:
 *   self payloads -> targeting -> per-target payloads -> ground effects -> healing -> echo.
 * Projectiles skip straight to {@link #resolve} when they land.
 */
public final class EffectRunner {
    private EffectRunner() {}

    private static final double ALLY_HEAL_RADIUS = 8;

    public static void fire(CastContext ctx) {
        // Inside a nullification zone nothing fires, whoever casts it (rf97e).
        if (com.jams.relicforge.effect.NullZones.nullified(ctx.caster())) return;
        com.jams.relicforge.rite.MimicryService.castSeen(ctx); // rf443: a Mimicry relic watching can copy the cast
        // The remote motif: with your Manifest spirit away from your side, the power leaves from where it stands.
        ctx = com.jams.relicforge.manifest.ManifestService.remote(ctx);
        // Composed motifs: a real cast is counted and may be empowered; pulses take the simple rules.
        if (ctx.sustained()) ctx = MotifRuntime.onPulse(ctx);
        else if (!ctx.echo() && ctx.depth() == 0) ctx = MotifRuntime.onCast(ctx);
        com.jams.relicforge.effect.Wounds.fired(ctx); // a wound-up relic's wait starts over (2026-10-23)
        // The muzzle: element flash and cast sound at the hand. Touch draws its own infusion instead.
        boolean conjures = Conjured.conjures(ctx);
        Targeting.Shape shape = Targeting.shapeOf(ctx.genome().delivery());
        // A martial art is swung, not cast: its weapon trail and blows are its visuals.
        if (!ctx.sustained() && !conjures && shape != Targeting.Shape.TOUCH && shape != Targeting.Shape.MARTIAL) {
            Visuals.cast(ctx, ctx.hand(), ctx.look());
        }
        // rf442: the caster feels it leave the hand (a kick of the view and the arm), a martial art's swing aside.
        if (!ctx.sustained() && !ctx.echo() && !ctx.fromAfar() && ctx.depth() == 0 && shape != Targeting.Shape.MARTIAL
                && ctx.caster() instanceof net.minecraft.server.level.ServerPlayer sp) {
            com.jams.relicforge.juice.Juice.cast(sp, ctx.genome().rarity(), ctx.intensity());
        }
        if (!ctx.fromAfar()) PayloadApplier.applySelf(ctx); // an afterimage doesn't buff or heal you again
        Targeting.Hit hit = Targeting.find(ctx);
        CastContext scaled = hit.intensityScale() == 1.0 ? ctx : ctx.withIntensity(ctx.intensity() * hit.intensityScale());
        resolve(scaled, hit.targets(), hit.point(), hit.avoidCenter());
        // Horde rework W5: an area that comes down at a point also lands on the crowd's bodies there (they aren't entities).
        if (shape == Targeting.Shape.AREA_AT_POINT && hit.point() != null) crowdArea(scaled, hit.point());

        // echo_recast: the power repeats itself once, weaker, a moment later, wherever you're aiming then.
        if (ctx.effects().echo() && !ctx.echo() && !ctx.sustained() && !conjures) {
            final CastContext cast = ctx;
            CastContext echo = cast.asEcho();
            RelicScheduler.later(EffectProfile.ECHO_DELAY_TICKS, () -> {
                LivingEntity caster = echo.caster();
                if (caster.isRemoved() || !caster.isAlive() || caster.level() != echo.level()) return;
                com.jams.relicforge.effect.RelicSounds.play(caster.level(), caster.getX(), caster.getY(), caster.getZ(),
                        SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.5f, 1.8f);
                fire(com.jams.relicforge.bearer.BearerService.reaim(echo)); // a mob aims at its target again
            });
        }
    }

    /**
     * rf236: an aimed relic's confirming press (cast.Presses): the power comes down at {@code at} rather than going
     * where its delivery would, on everything within its radius there. Motifs count it as a cast, as fire does.
     */
    public static void fireAt(CastContext ctx, Vec3 at) {
        if (com.jams.relicforge.effect.NullZones.nullified(ctx.caster())) return;
        com.jams.relicforge.rite.MimicryService.castSeen(ctx); // rf443
        ctx = MotifRuntime.onCast(ctx);
        Visuals.cast(ctx, ctx.hand(), at.subtract(ctx.hand()).normalize());
        if (ctx.caster() instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.juice.Juice.cast(sp, ctx.genome().rarity(), ctx.intensity());
        PayloadApplier.applySelf(ctx);
        double radius = Math.max(2, ctx.profile().radius());
        Visuals.ring(ctx, at.add(0, 0.1, 0), radius);
        Visuals.burst(ctx, at.add(0, 0.5, 0), 24);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6f, 1.4f);
        resolve(ctx, Targeting.inArea(ctx, at, radius), at, false);
        crowdArea(ctx, at);
    }

    /**
     * W5: an area power's damage on the horde's crowd bodies within its radius (the profile's damage at this cast's
     * intensity; the payload's share and type are not read: a body is not an entity). A player's kill.
     */
    private static void crowdArea(CastContext ctx, Vec3 at) {
        double dmg = ctx.profile().damage() * ctx.intensity();
        if (dmg <= 0) return;
        com.jams.relicforge.horde.HordeService.hurtArea(ctx.level(), at.x, at.y, at.z, Math.max(1, ctx.profile().radius()), (float) dmg,
                ctx.caster() instanceof net.minecraft.server.level.ServerPlayer sp ? sp : null);
    }

    public static void resolve(CastContext ctx, List<LivingEntity> targets, @Nullable Vec3 point) {
        resolve(ctx, targets, point, false);
    }

    public static void resolve(CastContext ctx, List<LivingEntity> targets, @Nullable Vec3 point, boolean avoidCenter) {
        double dealt = 0;
        for (LivingEntity target : targets) dealt += PayloadApplier.applyTo(ctx, target);

        if (point != null && ctx.depth() == 0) {
            // Sustained effects raise spikes every few seconds rather than every pulse.
            boolean spikesNow = !ctx.sustained() || ctx.caster().tickCount % 60 == 0;
            if (ctx.hasPayload("terrain_spikes") && spikesNow) TerrainSpikes.erupt(ctx, point, avoidCenter);
            if (spikesNow) EffectPrimitives.applyAtPoint(ctx, EffectPrimitives.payloadEffects(ctx.genome()), point);
            Verdant.grow(ctx, point, ctx.profile().radius()); // rf96: things grow where verdant strikes
            if (!ctx.sustained()) {
                EffectProfile fx = ctx.effects();
                if (fx.lingeringZone()) {
                    // Rain keeps falling and flasks leave a puddle (lingering_residue makes it last longer).
                    boolean rain = ctx.genome().delivery().equals("rain_zone");
                    double radius = rain ? ctx.profile().radius() : Math.min(3.0, ctx.profile().radius());
                    LingeringZone.start(ctx, point, radius, fx.zoneTicks(), fx.zoneIntensity(), rain);
                } else if (fx.residue()) {
                    LingeringZone.start(ctx, point, Math.min(3.0, ctx.profile().radius()), fx.residueTicks(), 0.15, false);
                }
            }
        }
        heal(ctx, dealt);
    }

    /** Lifesteal, damage_to_healing and an active secondary conversion all turn damage into health. */
    public static void heal(CastContext ctx, double dealt) {
        if (dealt <= 0) return;
        LivingEntity caster = ctx.caster();
        boolean converting = caster instanceof Player p && SpatialCore.get(p)
                .map(core -> core.conversionActive(ctx.genome().seed(), ctx.level().getGameTime())).orElse(false);
        double share = ctx.profile().lifestealFraction()
                + (ctx.effects().damageToHealing() ? EffectProfile.HEALING_SHARE : 0)
                + (converting ? EffectProfile.HEALING_SHARE : 0);
        if (share <= 0) return;
        double amount = dealt * share * com.jams.relicforge.stats.StatEffects.healing(caster);
        // The Margin's Ward Eater (into absorption) and Blood Debt (doubled, past the regeneration it forbids).
        double healed = caster instanceof net.minecraft.server.level.ServerPlayer sp ? com.jams.relicforge.leaf.margin.MarginKeys.hitHeal(sp, amount) : amount;
        if (healed > 0) com.jams.relicforge.leaf.margin.MarginKeys.healing(() -> VariantHealth.heal(caster, healed));
        if (!ctx.sustained() || caster.tickCount % 20 == 0) Visuals.heal(ctx, caster);
        if (ctx.effects().damageToHealing() || converting) {
            AABB near = caster.getBoundingBox().inflate(ALLY_HEAL_RADIUS);
            List<? extends LivingEntity> allies = caster instanceof Player
                    ? ctx.level().getEntitiesOfClass(Player.class, near, p -> p != caster && p.isAlive() && caster.isAlliedTo(p))
                    : ctx.level().getEntitiesOfClass(LivingEntity.class, near, o -> o != caster && o.isAlive() && Casters.spares(caster, o));
            for (LivingEntity ally : allies)
                if (com.jams.relicforge.phoenix.PhoenixService.mayHeal(caster, ally)) VariantHealth.heal(ally, com.jams.relicforge.leaf.ascend.AscendBlood.lend(caster, ally, amount));
        }
    }
}
