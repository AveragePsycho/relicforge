package com.jams.relicforge.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.GaitPick;
import com.jams.relicforge.core.gore.LimbState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * How the wounded behave (gore impact pass step 6; Jams V9/V10 A). Hurt animals limp away and keep their distance
 * from players. The undead never flee: legless they crawl on, armless they bite (close in, and the bite bleeds for a
 * few seconds). A crawler grabs the ankle of a player standing over it: slowed a second, at most every 3 seconds. An
 * archer whose draw arm is broken stops shooting, backs off and shoves with its bow. A villager hurt sets the village
 * near it panicking, an illager hurt sets its band on whoever did it. Only wounded creatures are kept, in a weak map
 * walked every few ticks.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class GoreBehaviour {
    private GoreBehaviour() {}

    static final int EVERY = 5;
    /** Ankle grab: how close a player must stand over a crawler, how long it's slowed, how often it can happen. */
    static final double GRAB_REACH = 1.3;
    static final int GRAB_SLOW = 20, GRAB_EVERY = 60;
    /** An armless biter reaches this far at most (blocks between them). */
    static final double BITE_REACH = 1.6;
    /** A bite bleeds this much this many times, a second apart. */
    static final float BLEED = 0.5f;
    static final int BLEEDS = 3;
    /** How near a hurt animal lets a player come, and how near a wounded villager's panic spreads. */
    static final double SHY = 10, PANIC = 12;

    /** Wounded creatures: their next ankle grab and shove (game time). */
    private static final Map<Mob, long[]> WOUNDED = Collections.synchronizedMap(new WeakHashMap<>());
    /** Bitten: ticks of bleeding left (next bleed every 20). */
    private static final Map<LivingEntity, int[]> BITTEN = Collections.synchronizedMap(new WeakHashMap<>());

    /** After its limbs changed or it was loaded. */
    static void update(LivingEntity e) {
        if (!(e instanceof Mob m) || e.level().isClientSide()) return;
        Limbs l = Limbs.get(m);
        if (l != null && !l.boss && l.plan != null && LimbState.worst(l.state) >= LimbState.HURT) WOUNDED.computeIfAbsent(m, k -> new long[2]);
        else WOUNDED.remove(m);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        bleed();
        if (WOUNDED.isEmpty() || event.getServer().getTickCount() % EVERY != 0) return;
        Mob[] all;
        synchronized (WOUNDED) {
            all = WOUNDED.keySet().toArray(new Mob[0]);
        }
        for (Mob m : all) {
            if (m == null) continue;
            if (!m.isAlive() || m.isRemoved()) {
                WOUNDED.remove(m);
                continue;
            }
            if (!(m.level() instanceof ServerLevel sl)) continue;
            Limbs l = Limbs.get(m);
            long[] t = WOUNDED.get(m);
            if (l == null || l.plan == null || t == null) continue;
            if (m instanceof Animal a && !(a instanceof TamableAnimal tame && tame.isTame()) && !a.isLeashed() && !a.isVehicle()) shy(a);
            GaitPick gait = GaitPick.of(l.plan, l.state);
            if (m instanceof Enemy && (gait == GaitPick.CRAWL || gait == GaitPick.FALLEN)) grab(sl, m, t);
            if (m instanceof RangedAttackMob && drawArmBroken(m, l)) archer(sl, m, t);
        }
    }

    /** A hurt animal limps away from any player near it. */
    private static void shy(Animal a) {
        Player p = a.level().getNearestPlayer(a, SHY);
        if (p == null || p.isSpectator() || p.isCreative()) return;
        if (a.getNavigation().isInProgress() && a.getNavigation().getTargetPos() != null
                && a.getNavigation().getTargetPos().distSqr(p.blockPosition()) > SHY * SHY) return;
        Vec3 away = DefaultRandomPos.getPosAway(a, 16, 7, p.position());
        if (away != null) a.getNavigation().moveTo(away.x, away.y, away.z, 1.3);
    }

    /** A crawler grabs the ankle of a player standing over it. */
    private static void grab(ServerLevel sl, Mob m, long[] t) {
        long now = sl.getGameTime();
        if (now < t[0]) return;
        for (Player p : sl.getEntitiesOfClass(Player.class, m.getBoundingBox().inflate(GRAB_REACH, 0.5, GRAB_REACH))) {
            if (p.isSpectator() || p.isCreative() || !m.hasLineOfSight(p)) continue;
            double dx = p.getX() - m.getX(), dz = p.getZ() - m.getZ();
            if (dx * dx + dz * dz > GRAB_REACH * GRAB_REACH) continue;
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, GRAB_SLOW, 3, false, false, true));
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 0.35f, 1.6f);
            m.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            t[0] = now + GRAB_EVERY;
            return;
        }
    }

    /** Whether the arm that draws its bow (its main hand's) is broken or gone, with a bow in hand. */
    static boolean drawArmBroken(Mob m, Limbs l) {
        if (!(m.getMainHandItem().getItem() instanceof ProjectileWeaponItem)) return false;
        for (int i : l.plan.of(BodyPlan.Role.ARM)) {
            boolean right = l.plan.limb(i).side() > 0;
            if (right == !m.isLeftHanded() && LimbState.stage(l.state, i) >= LimbState.BROKEN) return true;
        }
        return false;
    }

    /** An archer that can't draw: it backs off from its target and shoves with the bow when it's close. */
    private static void archer(ServerLevel sl, Mob m, long[] t) {
        LivingEntity target = m.getTarget();
        if (target == null || !target.isAlive()) return;
        double d = m.distanceTo(target);
        long now = sl.getGameTime();
        if (d < 2.2 && now >= t[1]) {
            m.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            target.hurt(m.damageSources().mobAttack(m), 1);
            target.knockback(0.6, m.getX() - target.getX(), m.getZ() - target.getZ());
            t[1] = now + 30;
        } else if (d < 7 && m instanceof PathfinderMob pm) {
            Vec3 away = DefaultRandomPos.getPosAway(pm, 8, 4, target.position());
            if (away != null) m.getNavigation().moveTo(away.x, away.y, away.z, 1.1);
        }
    }

    /** An archer that can't draw shoots nothing. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void shot(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Projectile p) || WOUNDED.isEmpty()) return;
        if (!(p.getOwner() instanceof Mob m) || !WOUNDED.containsKey(m) || p.tickCount > 0) return;
        Limbs l = Limbs.get(m);
        if (l != null && l.plan != null && drawArmBroken(m, l)) event.setCanceled(true);
    }

    /** No working arms: the undead bite. Close in only, and the bite bleeds. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void bite(LivingAttackEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide()) return;
        Entity by = event.getSource().getEntity();
        if (!(by instanceof Mob m) || event.getSource().getDirectEntity() != m || !WOUNDED.containsKey(m) || m.getMobType() != MobType.UNDEAD) return;
        Limbs l = Limbs.get(m);
        if (l == null || l.plan == null || !armless(l)) return;
        if (m.distanceTo(target) - target.getBbWidth() / 2 - m.getBbWidth() / 2 > BITE_REACH - 1) {
            event.setCanceled(true);
            return;
        }
        BITTEN.put(target, new int[]{BLEEDS * 20});
        target.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ZOMBIE_INFECT, SoundSource.HOSTILE, 0.6f, 1.3f);
    }

    static boolean armless(Limbs l) {
        int[] arms = l.plan.of(BodyPlan.Role.ARM);
        if (arms.length == 0) return false;
        for (int i : arms) if (LimbState.stage(l.state, i) < LimbState.BROKEN) return false;
        return true;
    }

    private static void bleed() {
        if (BITTEN.isEmpty()) return;
        LivingEntity[] all;
        synchronized (BITTEN) {
            all = BITTEN.keySet().toArray(new LivingEntity[0]);
        }
        for (LivingEntity e : all) {
            int[] left = BITTEN.get(e);
            if (e == null || left == null) continue;
            if (!e.isAlive() || --left[0] <= 0) {
                BITTEN.remove(e);
                continue;
            }
            if (left[0] % 20 == 0) e.hurt(e.damageSources().generic(), BLEED);
        }
    }

    /** A villager's wound sets the village near it panicking; an illager's sets its band on whoever did it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hurt(LivingDamageEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide() || event.getAmount() <= 0) return;
        Entity by = event.getSource().getEntity();
        if (!(by instanceof LivingEntity attacker)) return;
        if (e instanceof Villager) {
            Limbs l = Limbs.get(e);
            if (l == null || LimbState.worst(l.state) < LimbState.HURT) return;
            AABB box = e.getBoundingBox().inflate(PANIC);
            for (Villager v : e.level().getEntitiesOfClass(Villager.class, box)) {
                if (v == e) continue;
                v.getBrain().setMemory(MemoryModuleType.HURT_BY, event.getSource());
                v.getBrain().setMemory(MemoryModuleType.HURT_BY_ENTITY, attacker);
            }
        } else if (e instanceof Raider) {
            for (Raider r : e.level().getEntitiesOfClass(Raider.class, e.getBoundingBox().inflate(PANIC))) {
                if (r != e && r.getTarget() == null && !(attacker instanceof Raider)) r.setTarget(attacker);
            }
        }
    }
}
