package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.RelicLook;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MobRules;
import com.jams.relicforge.core.ui.LastingStatus;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.warden.AngerLevel;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Taunt, pacify and tame in play (rules in core.compose.MobRules). Who taunted or pacified a creature, and until
 * when, rides in its persistent data, so it outlasts a chunk unloading; the game time it ends by is checked
 * where it's read. A creature is only looked at when it's in HELD (its id and the last game time any hold on it
 * runs to), so the thousands of creatures nobody holds never get persistent data made for them; HELD is kept by
 * id, so it too outlasts a chunk unloading, and a server restart drops holds (two minutes at most). Taunted
 * creatures come for their taunter and won't be drawn off; pacified ones won't go after their pacifier or the pacifier's allies. Bosses shrug off all three.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Allegiance {
    private Allegiance() {}

    private static final String TAUNT = "RelicforgeTaunt", PACIFY = "RelicforgePacify";
    private static final Map<UUID, Long> HELD = new HashMap<>();

    /** Whether anyone may still hold this creature; clears its holds once the last one has run out. */
    private static boolean held(LivingEntity e) {
        if (HELD.isEmpty() || e.level().isClientSide()) return false;
        Long until = HELD.get(e.getUUID());
        if (until == null) return false;
        if (until > e.level().getGameTime()) return true;
        HELD.remove(e.getUUID());
        e.getPersistentData().remove(TAUNT);
        e.getPersistentData().remove(PACIFY);
        return false;
    }

    private static void hold(Mob mob, String key, LivingEntity by, long until, LastingStatus kind, int colour) {
        long now = mob.level().getGameTime();
        // rf258: over its head while it lasts; gone with the hold, however that ends (struck, out of reach, replaced).
        Statuses.end(mob, TAUNT.equals(key) ? PACIFY : TAUNT);
        Statuses.show(mob, key, kind, colour, (int) Math.max(1, until - now), kind.text(), m -> holder(m, key) != null);
        if (HELD.size() > 64) HELD.values().removeIf(t -> t <= now); // creatures that unloaded while held
        HELD.merge(mob.getUUID(), until, Math::max);
        CompoundTag tag = new CompoundTag();
        tag.putUUID("by", by.getUUID());
        tag.putLong("until", until);
        mob.getPersistentData().put(key, tag);
    }

    /** Who holds the creature under {@code key} still, or null once it's over. */
    @Nullable
    private static UUID holder(LivingEntity e, String key) {
        CompoundTag data = e.getPersistentData();
        if (!data.contains(key)) return null;
        CompoundTag tag = data.getCompound(key);
        if (!tag.hasUUID("by") || tag.getLong("until") <= e.level().getGameTime()) {
            data.remove(key);
            return null;
        }
        return tag.getUUID("by");
    }

    @Nullable
    private static LivingEntity entity(LivingEntity near, @Nullable UUID id) {
        if (id == null || !(near.level() instanceof ServerLevel level)) return null;
        return level.getEntity(id) instanceof LivingEntity l && l.isAlive() && !l.isSpectator() ? l : null;
    }

    private static boolean takes(@Nullable LivingEntity target, LivingEntity caster) {
        return target instanceof Mob && target != caster && target.isAlive() && !EffectPrimitives.boss(target);
    }

    // --- taunt -------------------------------------------------------------------------------------

    public static void taunt(CastContext ctx, EffectSpec e, @Nullable LivingEntity target, int ticks) {
        LivingEntity caster = ctx.caster();
        // rf245: never the caster's own pets, thralls or allies: a taunt would turn them on it.
        if (!takes(target, caster) || com.jams.relicforge.support.Allies.of(caster, target)) return;
        Mob mob = (Mob) target;
        mob.getPersistentData().remove(PACIFY);
        hold(mob, TAUNT, caster, ctx.level().getGameTime() + ticks, LastingStatus.TAUNTED, Statuses.colour(ctx.genome()));
        aim(mob, caster);
        Visuals.cue(ctx, PowerCue.TAUNT, mob.getEyePosition().add(0, 0.3, 0), caster.getEyePosition(), mob.getBbWidth(), 0); // rf256
        RelicSounds.play(ctx.level(), mob.getX(), mob.getY(), mob.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 0.35f, 1.6f);
    }

    /**
     * rf225: draws {@code mob} onto a decoy as a taunt would (effect.Illusions): it comes for {@code bait} and won't be
     * drawn off until {@code ticks} pass or the bait is gone. Bosses aren't fooled.
     */
    public static boolean lure(Mob mob, LivingEntity bait, int ticks) {
        if (!mob.isAlive() || EffectPrimitives.boss(mob) || mob == bait) return false;
        mob.getPersistentData().remove(PACIFY);
        hold(mob, TAUNT, bait, mob.level().getGameTime() + ticks, LastingStatus.LURED, 0xC8B8FF);
        aim(mob, bait);
        return true;
    }

    // --- pacify ------------------------------------------------------------------------------------

    public static void pacify(CastContext ctx, EffectSpec e, @Nullable LivingEntity target, int ticks) {
        LivingEntity caster = ctx.caster();
        if (!takes(target, caster)) return;
        Mob mob = (Mob) target;
        mob.getPersistentData().remove(TAUNT);
        hold(mob, PACIFY, caster, ctx.level().getGameTime() + ticks, LastingStatus.PACIFIED, Statuses.colour(ctx.genome()));
        mob.getPersistentData().getCompound(PACIFY).put("look", RelicLook.of(ctx.genome()).save()); // rf256: for its breaking
        LivingEntity hunted = target(mob);
        if (hunted != null && spared(caster, hunted)) forget(mob);
        Visuals.cue(ctx, PowerCue.PACIFY, mob.getEyePosition().add(0, 0.3, 0), mob.getEyePosition(), mob.getBbWidth(), 0); // rf256
    }

    /** Whether a pacifier's peace covers {@code who}: the pacifier, their allies, their pets. */
    private static boolean spared(LivingEntity pacifier, LivingEntity who) {
        return com.jams.relicforge.support.Allies.of(pacifier, who);
    }

    static void forget(Mob mob) {
        if (mob instanceof Warden w && target(mob) != null) w.clearAnger(target(mob)); // else its anger picks them again
        mob.setTarget(null);
        mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
        mob.setLastHurtByMob(null);
    }

    /**
     * Who {@code mob} is after. Creatures run by a brain (piglins, hoglins, zoglins, wardens) keep their quarry in
     * its ATTACK_TARGET memory, which hoglins don't report through getTarget.
     */
    @Nullable
    public static LivingEntity target(Mob mob) {
        // rf259: getMemory throws for a memory the brain never registered (every goal-run mob), so ask first.
        net.minecraft.world.entity.ai.Brain<?> brain = mob.getBrain();
        LivingEntity t = brain.checkMemory(MemoryModuleType.ATTACK_TARGET, net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)
                ? brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) : null;
        return t != null ? t : mob.getTarget();
    }

    /** Sets {@code mob} on {@code at}, in its brain too: a brain-run creature only goes by its memory. */
    static void aim(Mob mob, LivingEntity at) {
        mob.setTarget(at);
        mob.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, at); // a no-op for creatures without the memory
        mob.getBrain().eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
        if (mob instanceof Warden w) w.increaseAngerAt(at, AngerLevel.ANGRY.getMinimumAnger() + 20, false);
    }

    // --- tame --------------------------------------------------------------------------------------

    public static void tame(CastContext ctx, EffectSpec e, @Nullable LivingEntity target) {
        if (!(ctx.caster() instanceof ServerPlayer p) || target == null || !target.isAlive() || EffectPrimitives.boss(target)) return;
        boolean tameable = target instanceof TamableAnimal t && !t.isTame() || target instanceof AbstractHorse h && !h.isTamed();
        if (!tameable) return;
        ServerLevel level = ctx.level();
        if (level.random.nextDouble() >= e.num("chance", 1)) {
            level.broadcastEntityEvent(target, (byte) 6); // smoke: not this time
            return;
        }
        if (target instanceof TamableAnimal t) {
            t.tame(p);
            t.setOrderedToSit(false);
            t.setTarget(null);
            t.getNavigation().stop();
        } else if (target instanceof AbstractHorse h) {
            h.tameWithName(p);
        }
        forget((Mob) target);
        level.broadcastEntityEvent(target, (byte) 7); // hearts
        Visuals.cue(ctx, PowerCue.TAME, target.getBoundingBox().getCenter(), target.position(), target.getBbWidth(), 0); // rf256
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5f, 1.6f);
        p.displayClientMessage(Component.translatable("message.relicforge.mobs.tamed", target.getDisplayName()), true);
    }

    // --- borrow ------------------------------------------------------------------------------------

    /**
     * P7b: "borrow": you climb on the rideable it hits (a horse, camel, donkey, or a saddled pig or strider) and ride it for
     * a while, then you're set down and it goes back as it was. An unbroken horse is lent tame, and a bare one a saddle,
     * for the ride only. Someone else's tamed mount, a boss, or one with a rider already, isn't borrowed.
     */
    public static void borrow(CastContext ctx, EffectSpec e, @Nullable LivingEntity target) {
        if (!(ctx.caster() instanceof ServerPlayer p) || target == null || !target.isAlive() || EffectPrimitives.boss(target)) return;
        if (target.isVehicle() || p.isPassenger() || target == p) return;
        boolean horse = target instanceof AbstractHorse;
        if (horse) {
            AbstractHorse h = (AbstractHorse) target;
            if (h.isTamed() && h.getOwnerUUID() != null && !h.getOwnerUUID().equals(p.getUUID())) return;
        } else if (!(target instanceof Saddleable s && s.isSaddled())) {
            return;
        }
        int ticks = Math.max(20, (int) Math.round(com.jams.relicforge.core.compose.Primitives.seconds(e, 60, false) * 20));
        boolean lentTame = false, lentSaddle = false;
        if (target instanceof AbstractHorse h) {
            lentTame = !h.isTamed();
            if (lentTame) h.setTamed(true);
            lentSaddle = !h.isSaddled() && h.isSaddleable();
            if (lentSaddle) {
                h.equipSaddle(null);
                h.getPersistentData().putBoolean(LENT_SADDLE, true);
            }
        }
        if (target instanceof Mob m) forget(m);
        if (!p.startRiding(target, true)) {
            undo(target, lentTame, lentSaddle);
            return;
        }
        ServerLevel level = ctx.level();
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.8f, 1.2f);
        final boolean tame = lentTame, saddle = lentSaddle;
        UUID rider = p.getUUID();
        RelicScheduler.later(ticks, () -> {
            if (target.isAlive()) {
                for (var passenger : target.getPassengers()) if (passenger.getUUID().equals(rider)) passenger.stopRiding();
                undo(target, tame, saddle);
                RelicSounds.play((ServerLevel) target.level(), target.getX(), target.getY(), target.getZ(),
                        SoundEvents.HORSE_SADDLE, SoundSource.PLAYERS, 0.6f, 0.8f);
            }
        });
    }

    private static final String LENT_SADDLE = "relicforge_lent_saddle";

    /** A lent saddle goes with the ride: a borrowed horse that dies mid-ride doesn't drop it. */
    @SubscribeEvent
    public static void onDrops(net.minecraftforge.event.entity.living.LivingDropsEvent event) {
        if (!event.getEntity().getPersistentData().getBoolean(LENT_SADDLE)) return;
        event.getDrops().removeIf(drop -> drop.getItem().is(net.minecraft.world.item.Items.SADDLE));
    }

    private static void undo(LivingEntity target, boolean tame, boolean saddle) {
        if (!(target instanceof AbstractHorse h)) return;
        if (saddle) {
            h.getSlot(400).set(net.minecraft.world.item.ItemStack.EMPTY); // 400: the horse's saddle slot
            h.getPersistentData().remove(LENT_SADDLE);
        }
        if (tame) {
            h.setTamed(false);
            h.setOwnerUUID(null);
        }
    }

    // --- behaviour ---------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.tickCount % 5 != 0 || !held(mob)) return;
        if (!mob.getPersistentData().contains(TAUNT) && !mob.getPersistentData().contains(PACIFY)) return;
        LivingEntity taunter = entity(mob, holder(mob, TAUNT));
        if (taunter != null) {
            if (taunter.level() == mob.level() && taunter.distanceTo(mob) <= MobRules.TAUNT_RANGE) {
                if (target(mob) != taunter) aim(mob, taunter);
            } else {
                mob.getPersistentData().remove(TAUNT);
            }
        }
        LivingEntity pacifier = entity(mob, holder(mob, PACIFY));
        LivingEntity hunted = pacifier == null ? null : target(mob);
        if (hunted != null && spared(pacifier, hunted)) forget(mob);
    }

    /** Striking a pacified creature (you or an ally) ends the peace. */
    @SubscribeEvent
    public static void struck(net.minecraftforge.event.entity.living.LivingHurtEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e instanceof Mob) || !held(e) || !e.getPersistentData().contains(PACIFY) || !(event.getSource().getEntity() instanceof LivingEntity by)) return;
        LivingEntity pacifier = entity(e, holder(e, PACIFY));
        if (pacifier != null && spared(pacifier, by)) {
            CompoundTag tag = e.getPersistentData().getCompound(PACIFY);
            e.getPersistentData().remove(PACIFY);
            // rf256: the peace visibly breaks.
            if (e.level() instanceof ServerLevel level) {
                RelicLook look = tag.contains("look") ? RelicLook.load(tag.getCompound("look")) : new RelicLook(0, 0, "", java.util.List.of());
                Visuals.cue(level, look, PowerCue.PACIFY_BREAK, e.getEyePosition().add(0, 0.3, 0), e.getEyePosition(), e.getBbWidth(), 0);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void target(LivingChangeTargetEvent event) {
        LivingEntity e = event.getEntity();
        LivingEntity next = event.getNewTarget();
        if (next == null || !(e instanceof Mob) || !held(e)) return;
        if (e.getPersistentData().contains(TAUNT)) {
            LivingEntity taunter = entity(e, holder(e, TAUNT));
            if (taunter != null && next != taunter) event.setCanceled(true);
            return;
        }
        if (e.getPersistentData().contains(PACIFY)) {
            LivingEntity pacifier = entity(e, holder(e, PACIFY));
            if (pacifier != null && spared(pacifier, next)) event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        HELD.clear();
    }
}
