package com.jams.relicforge.cast;

import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.effect.MotifEffects;
import com.jams.relicforge.core.support.SupportRules;
import com.jams.relicforge.support.SupportService;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Applies payloads to the caster and to each target, with every damage modifier and the
 * per-hit motifs (execute, shatter, delayed detonation, chain reaction).
 */
public final class PayloadApplier {
    private PayloadApplier() {}

    private static boolean isSelfPayload(String payload) {
        return switch (payload) {
            case "heal", "haste", "invisibility", "phase", "barrier" -> true;
            default -> false;
        };
    }

    /**
     * Payloads that act on the caster. Runs once per firing. Heal, haste and barrier are support: they
     * land on the ally the caster is looking at instead, and centred and zone powers also reach allies
     * around the caster ({@link SupportService#recipients}).
     */
    public static void applySelf(CastContext ctx) {
        LivingEntity caster = ctx.caster();
        int duration = ctx.sustained() ? 40 : 100;
        List<LivingEntity> helped = null;
        for (String payload : ctx.genome().payloads()) {
            if (!isSelfPayload(payload)) continue;
            switch (payload) {
                case "heal" -> {
                    double amount = ctx.profile().damage() * SupportRules.HEAL_SHARE * ctx.intensity()
                            * com.jams.relicforge.stats.StatEffects.healing(caster);
                    for (LivingEntity r : helped = recipients(ctx, helped)) {
                        if (!com.jams.relicforge.phoenix.PhoenixService.mayHeal(caster, r)) continue; // the Ashen heal only themselves
                        VariantHealth.heal(r, amount);
                        if (!ctx.sustained() || caster.tickCount % 20 == 0) Visuals.heal(ctx, r);
                    }
                }
                case "haste" -> {
                    for (LivingEntity r : helped = recipients(ctx, helped)) {
                        effect(r, MobEffects.MOVEMENT_SPEED, duration, 1);
                        SupportService.buff(ctx, r, MobEffects.MOVEMENT_SPEED, duration);
                    }
                }
                case "invisibility" -> {
                    if (MobVeil.replaces(caster, MobEffects.INVISIBILITY)) MobVeil.give(caster, duration, caster); // rf557
                    else effect(caster, MobEffects.INVISIBILITY, duration, 0);
                }
                case "phase" -> {
                    // rf87: a parry: a player takes the intangible form the relic's element picks for a moment;
                    // a mob keeps the old stand-in, as briefly (veiled, rf557).
                    int parry = com.jams.relicforge.core.form.VeilForm.parryTicks(ctx.genome().rarity());
                    if (caster instanceof net.minecraft.server.level.ServerPlayer sp) {
                        com.jams.relicforge.form.FormService.phase(sp, ctx.genome(), parry);
                    } else {
                        // rf557: the veil, not invisibility (MobVeil); the parry's Resistance III stays
                        MobVeil.give(caster, parry, caster);
                        effect(caster, MobEffects.DAMAGE_RESISTANCE, parry, 2);
                    }
                }
                case "barrier" -> {
                    double healing = com.jams.relicforge.stats.StatEffects.healing(caster);
                    int ticks = ctx.sustained() ? SupportRules.SUSTAINED_BARRIER_TICKS : SupportRules.BARRIER_TICKS;
                    for (LivingEntity r : helped = recipients(ctx, helped)) {
                        double points = SupportRules.barrierPoints(ctx.profile().damage(), ctx.intensity(), healing,
                                ctx.sustained(), VariantHealth.max(r));
                        SupportService.barrier(ctx, r, points, ticks);
                    }
                }
                default -> {}
            }
        }
        EffectPrimitives.applyToSelf(ctx, EffectPrimitives.payloadEffects(ctx.genome()));
        com.jams.relicforge.evolve.Knots.onSelf(ctx); // a Knotted relic's partner rides along (Nether/End step 8)
    }

    private static List<LivingEntity> recipients(CastContext ctx, List<LivingEntity> known) {
        return known != null ? known : SupportService.recipients(ctx);
    }

    /** Payloads that act on one target. Returns the variant damage dealt, for healing effects. */
    public static double applyTo(CastContext ctx, LivingEntity target) {
        if (com.jams.relicforge.glass.GlassService.apart(ctx, target)) return 0; // Looking-Glass: across the glass nothing lands
        // A player PvP spares takes nothing of a hit: no damage, stacks, wear, controls or riders (the blow alone was refused).
        if (!com.jams.relicforge.support.Allies.pvp(ctx.caster(), target)) return 0;
        // Nor does a tamed pet its owner's side spares (Targeting.sparedPet): a stray shot or splash leaves your dog be.
        if (Targeting.sparedPet(ctx.caster(), target)) return 0;
        LivingEntity caster = ctx.caster();
        EffectProfile fx = ctx.effects();
        List<String> payloads = ctx.genome().payloads();
        boolean resisted = fx.touchStatCheck() && resists(ctx, target);
        int stacksBefore = AfflictionService.stacksFrom(target, ctx.genome().seed());

        // --- the hit ---------------------------------------------------------------------
        // 2026-10-23: the damage payloads' hits that grow with the moment, and a breach through a guard (effect.Wounds).
        com.jams.relicforge.effect.Wounds.Hit wound = com.jams.relicforge.effect.Wounds.before(ctx, target);
        double share = EffectProfile.hitShare(payloads, com.jams.relicforge.RelicContent.pool(), ctx.scale()) + wound.extra();
        double dealt = 0;
        double healthBefore = VariantHealth.current(target);
        if (share > 0) {
            double amount = ctx.profile().damage() * share * ctx.intensity() * wound.multiplier();
            amount *= MotifRuntime.hitMultiplier(ctx, target);
            amount *= com.jams.relicforge.rite.FortuneService.coin(ctx, target); // rf453: double or nothing
            amount *= com.jams.relicforge.phoenix.PhoenixService.hitMultiplier(ctx, target); // Phoenix: last_flame and embers
            amount *= com.jams.relicforge.warband.WarbandService.hitMultiplier(ctx, target); // Warband: the battle standard
            amount *= com.jams.relicforge.ritual.RitualService.hitMultiplier(ctx, target); // Ritualist: the vigil motif
            amount *= com.jams.relicforge.ravenous.RavenousService.hitMultiplier(ctx, target); // Ravenous Edge: bane, final form, glut
            amount *= com.jams.relicforge.stats.StatEffects.relicHit(ctx, target); // stat crits and armour penetration
            amount *= AfflictionService.cascadeMultiplier(ctx, target);
            amount *= SignatureService.unleash(caster); // full unleash blessings are spent on the next hit
            if (fx.execute() && target.getHealth() < target.getMaxHealth() * EffectProfile.EXECUTE_HEALTH_FRACTION) amount *= 2;
            if (fx.armorPiercing()) amount *= Math.min(1.8, 1 + 0.04 * target.getArmorValue());
            if (fx.shatter() && AfflictionService.imprisoned(target)) amount *= 2;
            // rf282: a payload may name the hit's own damage type (the Boiler Rooms' scald is steam).
            String type = EffectProfile.hitType(payloads, com.jams.relicforge.RelicContent.pool());
            // Gore: the wound takes the delivery's shape (gore.GoreStyles, impact pass section 8).
            final double hitAmount = amount;
            String del = ctx.genome().delivery();
            if (com.jams.relicforge.gore.GoreStyles.relic(del, Targeting.shapeOf(del).name(),
                    () -> AfflictionService.damage(ctx, target, hitAmount, type))) dealt = amount;
            com.jams.relicforge.ravenous.RavenousService.struck(ctx, target, dealt); // its grown branches
            com.jams.relicforge.effect.Wounds.after(ctx, target, wound, dealt > 0);
        }

        if (dealt > 0 && target.isDeadOrDying()) {
            if (fx.chainReaction()) MotifEffects.chainReaction(ctx, target, stacksBefore);
            com.jams.relicforge.effect.Wounds.killed(ctx, target, dealt - healthBefore); // spillover: the overkill leaps on
            com.jams.relicforge.rite.RiteRuntime.onKill(ctx, target); // a signature rite set off by kills (rf58)
            MotifRuntime.afterHit(ctx, target, true);
            return dealt;
        }
        if (!target.isAlive()) return dealt;

        // --- afflictions -----------------------------------------------------------------
        if (fx.stacking()) {
            // Beams, auras and lingering zones build stacks by continued exposure; single hits add one.
            if (ctx.sustained() && ctx.pulseTicks() > 0) AfflictionService.expose(ctx, target, ctx.pulseTicks());
            else AfflictionService.addStacks(ctx, target, ctx.effects().stacksPerHit());
        }
        AfflictionService.applyDot(ctx, target);
        // --- the relic's signature (rf50): its affliction on the target, and the caster's "strike" blessings
        SignatureService.onRelicHit(ctx, target);
        com.jams.relicforge.rite.RiteRuntime.onHit(ctx, target); // a signature rite set off by hits (rf63)
        SignatureService.gainBlessing(caster, "strike");

        // --- control and drains (a successful stat check shrugs these off) ----------------
        if (resisted) {
            Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.RESIST, target.getEyePosition(), target.getEyePosition(), target.getBbWidth(), 0);
        } else {
            controls(ctx, target, payloads);
        }

        // --- composed payloads (written as data) -----------------------------------------
        if (!resisted) EffectPrimitives.applyToTarget(ctx, EffectPrimitives.payloadEffects(ctx.genome()), target);
        if (!resisted) Verdant.entangle(ctx, target); // rf96: verdant hits root in vines
        if (!resisted) ElementHits.onHit(ctx, target); // rf255: a data element's own hit (wind lifts, metal strips armour...)
        if (!resisted) com.jams.relicforge.evolve.Knots.onHit(ctx, target); // a Knotted relic's partner rides along
        MotifRuntime.afterHit(ctx, target, !target.isAlive());

        // --- per-hit motifs --------------------------------------------------------------
        if (fx.delayedDetonation() && ctx.depth() == 0) MotifEffects.fuse(ctx, target);
        String delivery = ctx.genome().delivery();
        if (fx.shatter() && ctx.depth() == 0 && (delivery.equals("orbiting_constructs") || delivery.equals("thrown_spear"))) {
            // Conjured blades and spears burst on impact.
            MotifEffects.shatter(ctx, target.getBoundingBox().getCenter(), 2.0, target);
        }
        return dealt;
    }

    /** The control and drain payloads on one target (the cast's own, or a Knotted partner's riding along). */
    public static void controls(CastContext ctx, LivingEntity target, List<String> payloads) {
        LivingEntity caster = ctx.caster();
        int duration = ctx.sustained() ? 30 : 80;
        for (String p : payloads) {
            switch (p) {
                case "ignite" -> target.setSecondsOnFire(4);
                case "slow" -> effect(target, MobEffects.MOVEMENT_SLOWDOWN, duration, 1);
                case "freeze" -> {
                    effect(target, MobEffects.MOVEMENT_SLOWDOWN, duration, 4);
                    target.setTicksFrozen(Math.max(target.getTicksFrozen(), 150));
                }
                case "blind" -> effect(target, MobEffects.BLINDNESS, duration, 0);
                case "knockback" -> target.knockback(0.8 * Math.min(1, ctx.intensity()) + 0.2,
                        caster.getX() - target.getX(), caster.getZ() - target.getZ());
                case "pull" -> {
                    Vec3 dir = caster.position().subtract(target.position()).normalize().scale(0.7 * Math.min(1, ctx.intensity()) + 0.2);
                    target.setDeltaMovement(target.getDeltaMovement().add(dir.x, 0.25, dir.z));
                    target.hurtMarked = true;
                }
                case "drain_mana" -> drain(ctx, target, ResourceKind.MANA);
                case "drain_stamina" -> drain(ctx, target, ResourceKind.STAMINA);
                case "usurp" -> com.jams.relicforge.rank.Usurp.hit(ctx, target); // rf124: borrow the relic it bears
                case "read" -> com.jams.relicforge.rite.MimicryService.read(ctx, target); // rf443: copy its moves faster
                default -> {}
            }
        }
    }

    /**
     * touch_stat_check: a creature tougher than the caster may resist. Toughness is the variant
     * pool (max health x variant density, which Vitality raises): the bigger theirs is next to
     * yours, the likelier it resists; a player's status resistance adds to that.
     */
    private static boolean resists(CastContext ctx, LivingEntity target) {
        double theirs = VariantHealth.max(target);
        double mine = VariantHealth.max(ctx.caster());
        double chance = theirs <= mine ? 0 : Math.min(0.75, (theirs - mine) / theirs);
        if (target instanceof net.minecraft.world.entity.player.Player p) {
            chance = 1 - (1 - chance) * (1 - com.jams.relicforge.stats.StatValues.effective(p, com.jams.relicforge.core.stats.Stats.STATUS_RESIST));
        }
        return chance > 0 && ctx.level().random.nextDouble() < chance;
    }

    /** Drains players' Spatial Cores and relic-bearing mobs; ordinary mobs have nothing to drain. */
    private static void drain(CastContext ctx, LivingEntity target, ResourceKind kind) {
        Casters.drain(target, kind, ctx.profile().damage() * 0.3 * ctx.intensity());
    }

    private static void effect(LivingEntity target, MobEffect effect, int ticks, int amplifier) {
        if (!effect.isBeneficial()) ticks = com.jams.relicforge.stats.StatEffects.statusTicks(target, effect, ticks);
        target.addEffect(new MobEffectInstance(effect, ticks, amplifier, false, true));
    }
}
