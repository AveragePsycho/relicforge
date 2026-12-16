package com.jams.relicforge.cast.martial;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.martial.ArtMotion;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.cast.Casters;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The Bloom's two martial arts (zombie outbreak thread E): Lurch, the Bloomed's lunge that ends in a grab and a bite, and
 * Shoulder Shove, the Bulwark's dropped shoulder. Their relic versions carry the strain origins (core.axis.BloomEntries).
 */
final class BloomArts {
    private BloomArts() {}

    /** How far a Lurch carries you, and how fast. */
    static final double LURCH_REACH = 5, LURCH_SPEED = 1.1;
    /** How long what a Lurch catches is held (slowed hard), ticks. */
    static final int LURCH_HOLD = 20;
    /** How hard a Shoulder Shove throws, and how long it stuns. */
    static final double SHOVE_SPEED = 1.3, SHOVE_LIFT = 0.25;
    static final int SHOVE_STUN = 12;

    /** A sudden lunge along your look; the first creature it reaches is grabbed a moment and bitten. */
    static void lurch(Martial.Swing s) {
        CastContext ctx = s.ctx;
        LivingEntity c = s.caster;
        Vec3 dir = Martial.flatLook(ctx);
        s.pose(ArtMotion.Phase.STRIKE);
        c.setDeltaMovement(dir.scale(LURCH_SPEED).add(0, 0.15, 0));
        c.hurtMarked = true;
        Strikes.sound(c, SoundEvents.ZOMBIE_AMBIENT, 0.7f);
        boolean[] caught = {false};
        for (int k = 2; k <= 6; k += 2) {
            final boolean last = k == 6;
            RelicScheduler.later(k, () -> {
                if (Casters.gone(c) || caught[0]) return;
                List<LivingEntity> front = Martial.inFront(ctx, Math.max(2.2, s.reach()), com.jams.relicforge.core.martial.MartialRules.FRONT_DOT);
                LivingEntity t = front.isEmpty() ? null : front.get(0);
                if (t == null) {
                    if (last) c.setDeltaMovement(c.getDeltaMovement().multiply(0.3, 1, 0.3));
                    return;
                }
                if (caught[0]) return;
                caught[0] = true;
                c.setDeltaMovement(c.getDeltaMovement().multiply(0.1, 1, 0.1));
                c.hurtMarked = true;
                s.hit(t, s.art.weapon, s.art.relic, t.position());
                Visuals.strike(ctx, t, ctx.eye());
                Strikes.sound(t, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, 0.5f);
                if (t.isAlive() && !EffectPrimitives.boss(t)) {
                    t.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, LURCH_HOLD, 3, false, true), c);
                }
            });
        }
    }

    /** A shoulder driven into what's in front: it's thrown back and stunned a moment. */
    static void shoulderShove(Martial.Swing s) {
        CastContext ctx = s.ctx;
        s.pose(ArtMotion.Phase.STRIKE);
        Vec3 dir = Martial.flatLook(ctx);
        s.caster.setDeltaMovement(s.caster.getDeltaMovement().add(dir.scale(0.4)));
        s.caster.hurtMarked = true;
        RelicScheduler.later(3, () -> {
            if (Casters.gone(s.caster)) return;
            LivingEntity t = Martial.aimed(ctx, s.reach() + 0.5);
            if (t == null) {
                List<LivingEntity> front = Martial.inFront(ctx, s.reach() + 0.5, com.jams.relicforge.core.martial.MartialRules.FRONT_DOT);
                t = front.isEmpty() ? null : front.get(0);
            }
            Strikes.sound(s.caster, SoundEvents.SHIELD_BLOCK, 0.8f);
            if (t == null) return;
            s.hit(t, s.art.weapon, s.art.relic, t.position());
            Visuals.strike(ctx, t, ctx.eye());
            if (!t.isAlive() || EffectPrimitives.boss(t)) return;
            double resist = t.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null ? t.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) : 0;
            double k = Math.max(0.15, 1 - resist);
            t.setDeltaMovement(dir.scale(SHOVE_SPEED * k * s.affinity).add(0, SHOVE_LIFT, 0));
            t.hurtMarked = true;
            t.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), SHOVE_STUN, 0, false, true), s.caster);
        });
    }
}
