package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Doppelganger;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.rite.RiteHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Possession in play (rf127, core.rite.PossessionRite). Cast at a creature: your body drops where you stand (a
 * lying {@link Doppelganger} husk in your skin and armour) and you ride the creature, unseen. Its own will is
 * switched off (its goals lose their move, look, jump and target controls) and it goes where your movement keys
 * say, the way you face; jump makes it jump (it climbs a step on its own), and a cast press makes it strike what
 * you look at, with the relic's payloads. A blow meant for you lands on it; a blow on your body lands on you and
 * wakes you. It ends when its time is up, when you sneak out, or when it or your body falls: you wake in your body.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Possession {
    private Possession() {}

    /** Ticks between strikes; how far past its own reach it can strike what you look at. */
    static final int STRIKE_EVERY = 10;
    static final double STRIKE_REACH = 2.5;

    static final class Ride {
        final CastContext ctx;
        final ServerPlayer player;
        final Mob mob;
        final Doppelganger husk;
        final long until;
        long nextStrike;
        boolean ending;

        Ride(CastContext ctx, ServerPlayer player, Mob mob, Doppelganger husk, long until) {
            this.ctx = ctx;
            this.player = player;
            this.mob = mob;
            this.husk = husk;
            this.until = until;
        }
    }

    private static final Map<UUID, Ride> RIDES = new HashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0 || !(ctx.caster() instanceof ServerPlayer p)) return Targeting.Hit.none();
            if (RIDES.containsKey(p.getUUID())) return Targeting.Hit.none();
            take(ctx, p, rite);
            return Targeting.Hit.none();
        }
    };

    private static void take(CastContext ctx, ServerPlayer p, Rite rite) {
        ServerLevel level = p.serverLevel();
        Entity looked = looked(p, rite.num("range", 16));
        if (!(looked instanceof Mob mob) || !mob.isAlive() || mob.isVehicle() || mob.isPassenger()) {
            CalamityService.bar(p, Component.translatable("message.relicforge.possession.none"), ChatFormatting.GRAY);
            return;
        }
        if (EffectPrimitives.boss(mob) || mob.getMaxHealth() > rite.num("max_health", 40)
                || mob instanceof com.jams.relicforge.entity.MutantFacsimile || mob instanceof Doppelganger) {
            CalamityService.bar(p, Component.translatable("message.relicforge.possession.too_big"), ChatFormatting.GRAY);
            return;
        }
        Doppelganger husk = ModEntities.DOPPELGANGER.get().create(level);
        if (husk == null) return;
        int ticks = rite.integer("seconds", 15) * 20;
        husk.moveTo(p.getX(), p.getY(), p.getZ(), p.getYRot(), 0);
        husk.bind(p, ticks + 200, 0);
        for (EquipmentSlot s : EquipmentSlot.values()) husk.setItemSlot(s, p.getItemBySlot(s).copy());
        var hp = husk.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(Math.max(1, p.getMaxHealth()));
        husk.setHealth(husk.getMaxHealth());
        husk.setCustomName(p.getDisplayName());
        husk.makeHusk();
        level.addFreshEntity(husk);
        Vec3 from = p.getEyePosition();
        Visuals.send(level, VfxPacket.Kind.POSSESSION, ctx.genome(), from, mob.getBoundingBox().getCenter(), mob.getBbHeight(), 1);
        p.stopRiding();
        if (!p.startRiding(mob, true)) {
            husk.discard();
            return;
        }
        quell(mob, true);
        p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, ticks + 20, 0, false, false));
        RIDES.put(p.getUUID(), new Ride(ctx.withIntensity(1.0), p, mob, husk, level.getGameTime() + ticks));
        RelicSounds.play(level, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ENDERMAN_STARE, SoundSource.PLAYERS, 0.7f, 1.4f);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.6f, 0.8f);
    }

    /** The creature the player's eyes meet within {@code range}, or null (blocks in the way count). */
    static Entity looked(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        Vec3 end = eye.add(look.scale(range));
        var block = p.level().clip(new net.minecraft.world.level.ClipContext(eye, end, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, p));
        end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, end,
                new AABB(eye, end).inflate(1.0), e -> com.jams.relicforge.cast.Targeting.body(e) instanceof LivingEntity le
                        && le.isAlive() && !le.isSpectator() && le != p.getVehicle());
        return hit == null ? null : com.jams.relicforge.cast.Targeting.body(hit.getEntity());
    }

    /** Its own will off (or back on): its goals can't move, look, jump or pick targets. */
    private static void quell(Mob mob, boolean off) {
        for (Goal.Flag f : List.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP)) {
            if (off) mob.goalSelector.disableControlFlag(f);
            else mob.goalSelector.enableControlFlag(f);
        }
        if (off) {
            mob.targetSelector.disableControlFlag(Goal.Flag.TARGET);
            mob.setTarget(null);
            mob.getNavigation().stop();
        } else {
            mob.targetSelector.enableControlFlag(Goal.Flag.TARGET);
        }
    }

    /** A cast press while possessing: it strikes what you look at. True if the press was this. */
    public static boolean press(ServerPlayer p) {
        Ride r = RIDES.get(p.getUUID());
        if (r == null) return false;
        long now = p.level().getGameTime();
        if (now < r.nextStrike) return true;
        r.nextStrike = now + STRIKE_EVERY;
        Mob mob = r.mob;
        mob.swing(InteractionHand.MAIN_HAND);
        double reach = mob.getBbWidth() / 2 + STRIKE_REACH;
        Entity e = looked(p, reach + 3);
        if (!(e instanceof LivingEntity v) || v == mob || v == r.husk || v.distanceTo(mob) > reach + v.getBbWidth() / 2) {
            RelicSounds.play(p.level(), mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7f, 0.8f);
            return true;
        }
        if (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) mob.doHurtTarget(v);
        else v.hurt(mob.damageSources().mobAttack(mob), 2);
        if (Targeting.isValidTarget(r.ctx, v)) PayloadApplier.applyTo(r.ctx.withIntensity(0.6), v);
        RelicSounds.play(p.level(), v.getX(), v.getY(), v.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.9f, 0.8f);
        return true;
    }

    /** The jump key while possessing. True if it was this. */
    public static boolean jump(ServerPlayer p) {
        Ride r = RIDES.get(p.getUUID());
        if (r == null) return false;
        if (r.mob.onGround() || r.mob.isInWater()) r.mob.getJumpControl().jump();
        return true;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || RIDES.isEmpty()) return;
        for (Ride r : List.copyOf(RIDES.values())) {
            ServerPlayer p = r.player;
            Mob mob = r.mob;
            boolean over = p.level().getGameTime() >= r.until || p.isRemoved() || !p.isAlive() || !mob.isAlive()
                    || r.husk.isRemoved() || !r.husk.isAlive() || p.getVehicle() != mob;
            if (over) {
                wake(r);
                continue;
            }
            steer(p, mob);
        }
    }

    /** It goes where the rider's keys say, the way they face. */
    private static void steer(ServerPlayer p, Mob mob) {
        mob.setTarget(null);
        float yaw = p.getYRot();
        mob.setYRot(yaw);
        mob.yBodyRot = yaw;
        mob.yHeadRot = yaw;
        mob.setXRot(p.getXRot() * 0.5f);
        double fwd = p.zza, side = p.xxa;
        boolean flies = mob.getMoveControl() instanceof FlyingMoveControl || mob.isNoGravity();
        Vec3 look = p.getLookAngle();
        if (Math.abs(fwd) + Math.abs(side) < 0.05) {
            mob.getNavigation().stop();
            mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), 0);
            mob.setZza(0);
            mob.setXxa(0);
            return;
        }
        Vec3 forward = Vec3.directionFromRotation(0, yaw);
        Vec3 left = forward.yRot((float) (Math.PI / 2));
        Vec3 dir = forward.scale(fwd).add(left.scale(side)).normalize();
        double up = flies || mob.isInWater() ? look.y * 3 * Math.signum(fwd) : 0;
        mob.getMoveControl().setWantedPosition(mob.getX() + dir.x * 3, mob.getY() + up, mob.getZ() + dir.z * 3, fwd < 0 ? 0.6 : 1.0);
        // It takes a step up on its own, as a walker would.
        if (mob.horizontalCollision && mob.onGround()) mob.getJumpControl().jump();
    }

    /** You wake in your body. */
    private static void wake(Ride r) {
        if (r.ending) return;
        r.ending = true;
        RIDES.remove(r.player.getUUID());
        ServerPlayer p = r.player;
        Mob mob = r.mob;
        if (mob.isAlive()) quell(mob, false);
        if (p.getVehicle() == mob) p.stopRiding();
        p.removeEffect(MobEffects.INVISIBILITY);
        Doppelganger husk = r.husk;
        if (!p.isRemoved() && p.isAlive()) {
            Vec3 body = husk.isRemoved() ? p.position() : husk.position();
            if (husk.level() == p.level()) p.teleportTo(body.x, body.y, body.z);
            p.setDeltaMovement(Vec3.ZERO);
            p.hurtMarked = true;
            p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0, false, false));
            Visuals.send(p.serverLevel(), VfxPacket.Kind.POSSESSION, r.ctx.genome(), mob.getBoundingBox().getCenter(), body.add(0, 0.3, 0),
                    mob.getBbHeight(), 0);
            RelicSounds.play(p.level(), body.x, body.y, body.z, SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 1.0f, 0.8f);
        }
        if (!husk.isRemoved()) husk.discard();
    }

    /** What was meant for the rider lands on what they ride; what lands on their body lands on them and wakes them. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(LivingAttackEvent event) {
        if (RIDES.isEmpty() || event.getEntity().level().isClientSide()) return;
        LivingEntity e = event.getEntity();
        if (e instanceof ServerPlayer p) {
            Ride r = RIDES.get(p.getUUID());
            if (r == null || event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
            event.setCanceled(true);
            if (event.getSource().getEntity() != r.mob) r.mob.hurt(event.getSource(), event.getAmount());
            return;
        }
        if (e instanceof Doppelganger d && d.husk()) {
            for (Ride r : RIDES.values()) {
                if (r.husk != d) continue;
                event.setCanceled(true);
                float amount = event.getAmount();
                var source = event.getSource();
                wake(r);
                r.player.hurt(source, amount);
                return;
            }
        }
    }

    /** Whoever leaves mid-possession wakes first (so nobody logs back in on top of a zombie). */
    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Ride r = RIDES.get(event.getEntity().getUUID());
        if (r != null) wake(r);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Ride r : List.copyOf(RIDES.values())) wake(r);
        RIDES.clear();
    }

    /** Whether this player is out of their body. */
    public static boolean possessing(ServerPlayer p) {
        return RIDES.containsKey(p.getUUID());
    }
}
