package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Skyborn (New Leaf, a new Path with its Illumination; depth pass step 5e). The rule: no fall hurts you, and falling
 * you glide (crouch to drop like a stone); everything you deal in the air lands harder, on the ground softer. Branches:
 * Gale (Updraft, Gust; Tailwind: gliding never slows), Stoop (Talons, Plunge; Meteor: a crouched drop from high up
 * lands like one), Kite (Spotter, Kite String; Lift: crewmates near you glide too). Trials: a hundred-block fall lived,
 * fifty kills in the air, a thousand blocks glided, a boss's last blow struck in the air.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendSky {
    private AscendSky() {}

    static final int SKY = 0x9CC8F0;
    /** Gliding: slow falling given a little at a time while falling, uncrouched. */
    static final int GLIDE_TICKS = 10;
    /** Tailwind: the push along your look every half second while gliding. */
    static final double TAILWIND = 0.18, TAILWIND_MAX = 0.9;
    /** Plunge and Meteor: a crouched drop of at least this far lands on what's round you. */
    static final float DIVE_FROM = 6;
    static final float PLUNGE = 4, METEOR_PER_BLOCK = 1.5f, METEOR_MAX = 30;
    static final double PLUNGE_RANGE = 3, METEOR_RANGE = 4.5;
    /** Spotter: what you strike from the air glows (ticks). Lift and Kite String: how near a crewmate must be. */
    static final int SPOTTER_TICKS = 100;
    static final double LIFT_RANGE = 8, STRING_RANGE = 16;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static final class Live {
        Vec3 glideFrom;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.SKYBORN, id);
    }

    static boolean airborne(LivingEntity e) {
        return !e.onGround() && !e.isInWater() && !e.onClimbable() && !e.isPassenger();
    }

    static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (target == p || !airborne(p) || !Allies.foe(p, target)) return 1;
        if (has(p, "spotter")) target.addEffect(new MobEffectInstance(MobEffects.GLOWING, SPOTTER_TICKS, 0, false, false));
        if (has(p, "gust") && !AscendKit.boss(target)) target.knockback(0.8, p.getX() - target.getX(), p.getZ() - target.getZ());
        return 1;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !(event.getSource().getEntity() instanceof ServerPlayer p) || p == victim) return;
        if (!AscendKit.walks(p, Path.SKYBORN)) return;
        event.setAmount(event.getAmount() * (float) (airborne(p) ? PathRules.SKY_AIR : PathRules.SKY_GROUND));
    }

    /** No fall hurts a Skyborn (nor a crewmate near one with Kite String); a crouched drop lands on what's round you. */
    @SubscribeEvent
    public static void fell(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        if (!AscendKit.walks(p, Path.SKYBORN)) {
            for (ServerPlayer o : com.jams.relicforge.party.Crews.mates(p))
                if (o != p && o.level() == p.level() && o.distanceTo(p) <= STRING_RANGE && has(o, "kite_string")) {
                    event.setDamageMultiplier(0);
                    return;
                }
            return;
        }
        float d = event.getDistance();
        event.setDamageMultiplier(0);
        if (d >= 100) AscendService.advance(p, "sky_fall", 1);
        if (!p.isCrouching() || d < DIVE_FROM || !(p.level() instanceof ServerLevel level)) return;
        boolean meteor = has(p, "meteor");
        if (!meteor && !has(p, "plunge")) return;
        float dmg = meteor ? Math.min(METEOR_MAX, METEOR_PER_BLOCK * d) : PLUNGE;
        double r = meteor ? METEOR_RANGE : PLUNGE_RANGE;
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(r))) {
            if (!Allies.foe(p, m)) continue;
            m.hurt(p.damageSources().playerAttack(p), dmg);
            m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, meteor ? 2 : 0));
            if (meteor) m.knockback(1.0, p.getX() - m.getX(), p.getZ() - m.getZ());
        }
        level.sendParticles(meteor ? ParticleTypes.EXPLOSION : ParticleTypes.CLOUD, p.getX(), p.getY() + 0.2, p.getZ(), meteor ? 6 : 14, r * 0.4, 0.2, r * 0.4, 0.02);
        level.playSound(null, p.blockPosition(), meteor ? SoundEvents.GENERIC_EXPLODE : SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, meteor ? 0.8f : 0.6f, 0.7f);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k == null || !AscendKit.walks(k, Path.SKYBORN) || !airborne(k)) return;
        AscendService.advance(k, "sky_kills", 1);
        if (AscendKit.boss(dead)) AscendService.advance(k, "sky_boss", 1);
    }

    private static boolean gliding(ServerPlayer p) {
        return airborne(p) && p.getDeltaMovement().y < -0.08 && !p.isCrouching() && !p.isFallFlying() && !p.getAbilities().flying;
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !p.isAlive()) return;
        boolean sky = AscendKit.walks(p, Path.SKYBORN);
        if (!sky) return;
        Live l = LIVE.of(p);
        boolean glide = gliding(p);
        if (glide) {
            MobEffectInstance slow = p.getEffect(MobEffects.SLOW_FALLING);
            if (slow == null || slow.getDuration() < 4) p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, GLIDE_TICKS, 0, false, false));
            if (l.glideFrom == null) l.glideFrom = p.position();
            // Tailwind: a push along your look.
            if (has(p, "tailwind") && p.tickCount % 10 == 0) {
                Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize().scale(TAILWIND);
                Vec3 v = p.getDeltaMovement().add(look);
                double h = Math.hypot(v.x, v.z);
                if (h > TAILWIND_MAX) v = new Vec3(v.x / h * TAILWIND_MAX, v.y, v.z / h * TAILWIND_MAX);
                p.setDeltaMovement(v);
                p.hurtMarked = true;
            }
        } else if (l.glideFrom != null) {
            int blocks = (int) Math.hypot(p.getX() - l.glideFrom.x, p.getZ() - l.glideFrom.z);
            if (blocks > 0) AscendService.advance(p, "sky_glide", blocks);
            l.glideFrom = null;
        }
        if (p.tickCount % 20 != 0) return;
        if (has(p, "updraft")) {
            MobEffectInstance jump = p.getEffect(MobEffects.JUMP);
            if (jump == null || jump.getDuration() < 30) p.addEffect(new MobEffectInstance(MobEffects.JUMP, 60, 0, false, false));
        }
        // Lift: crewmates near you glide too.
        if (has(p, "lift")) for (ServerPlayer o : com.jams.relicforge.party.Crews.mates(p)) {
            if (o == p || o.level() != p.level() || o.distanceTo(p) > LIFT_RANGE || AscendKit.walks(o, Path.SKYBORN)) continue;
            if (airborne(o) && o.getDeltaMovement().y < -0.08 && !o.isCrouching())
                o.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 30, 0, false, false));
        }
    }
}
