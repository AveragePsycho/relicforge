package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.event.TickEvent;
import net.minecraft.server.level.ServerPlayer;
import com.jams.relicforge.cast.Casters;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.UUID;

/**
 * Behaviour behind the marker status effects (registry.ModEffects): extra damage taken,
 * reflection, rooting, fear, confusion and puppets. Who cast the effect is remembered on the
 * creature (fear runs from them, a puppet won't attack them).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ControlEffects {
    private ControlEffects() {}

    private static final String OWNER = "RelicforgeControlOwner";
    private static final String FROM = "RelicforgeControlFrom";

    public static final double VULNERABLE_PER_LEVEL = 0.25;
    public static final double MARK_MULTIPLIER = 1.5;

    /** Remembers who cast a control effect on this creature, and from where. */
    public static void remember(LivingEntity target, LivingEntity caster) {
        CompoundTag tag = target.getPersistentData();
        tag.putUUID(OWNER, caster.getUUID());
        tag.putDouble(FROM + "X", caster.getX());
        tag.putDouble(FROM + "Y", caster.getY());
        tag.putDouble(FROM + "Z", caster.getZ());
    }

    @Nullable
    private static UUID owner(LivingEntity e) {
        CompoundTag tag = e.getPersistentData();
        return tag.hasUUID(OWNER) ? tag.getUUID(OWNER) : null;
    }

    // --- damage taken -----------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        float amount = event.getAmount();
        var vulnerable = victim.getEffect(ModEffects.VULNERABLE.get());
        if (vulnerable != null) amount *= (float) (1 + VULNERABLE_PER_LEVEL * (vulnerable.getAmplifier() + 1));
        // The mark is spent on a real blow (something struck it), not on burning or a fall.
        DamageSource src = event.getSource();
        if (victim.hasEffect(ModEffects.MARKED.get()) && src.getEntity() != null && !src.is(DamageTypeTags.IS_FIRE)
                && !src.is(DamageTypeTags.IS_FALL)) {
            amount *= (float) MARK_MULTIPLIER;
            victim.removeEffect(ModEffects.MARKED.get());
            if (victim.level() instanceof ServerLevel level) {
                RelicSounds.play(level, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1f, 1.4f);
            }
        }
        event.setAmount(amount);
    }

    // --- stunned ----------------------------------------------------------------------------

    /** A stunned creature's own blows don't land (its projectiles already in the air still do). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onStunnedSwing(LivingAttackEvent event) {
        DamageSource src = event.getSource();
        // Only real swings: relic damage (DoTs, marks, boons) also has the caster as its direct entity.
        if (src.getEntity() instanceof LivingEntity attacker && src.getDirectEntity() == attacker
                && (src.is(DamageTypes.MOB_ATTACK) || src.is(DamageTypes.MOB_ATTACK_NO_AGGRO) || src.is(DamageTypes.PLAYER_ATTACK))
                && attacker.hasEffect(ModEffects.STUNNED.get())) {
            event.setCanceled(true);
        }
    }

    /** A stunned player can't swing at anything. */
    @SubscribeEvent
    public static void onStunnedPlayerAttack(net.minecraftforge.event.entity.player.AttackEntityEvent event) {
        if (event.getEntity().hasEffect(ModEffects.STUNNED.get()) && !event.getEntity().isCreative()) event.setCanceled(true);
    }

    /** The colour stun stars are drawn in. */
    private static final int STAR = 0xFFD860;

    /** Fresh stun: a clang and a jolt of sparks off the head. */
    @SubscribeEvent
    public static void onStunned(MobEffectEvent.Added event) {
        if (event.getEffectInstance().getEffect() != ModEffects.STUNNED.get() || event.getOldEffectInstance() != null) return;
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level)) return;
        com.jams.relicforge.cast.Visuals.tinted(level, STAR, com.jams.relicforge.core.visual.PowerCue.STUNNED, e.getEyePosition(), e.getEyePosition(), e.getBbWidth(), 0);
        RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35f, 1.8f);
        e.setDeltaMovement(e.getDeltaMovement().multiply(0.2, 1, 0.2));
        e.hurtMarked = true;
        // A relic being wound up gutters out, as if it had been struck.
        if (e instanceof Mob mob) {
            com.jams.relicforge.bearer.RelicBearer.get(mob).filter(b -> b.windingUp() || b.pressing())
                    .ifPresent(b -> com.jams.relicforge.bearer.BearerService.interrupt(mob, b));
        }
    }

    // --- reflection -------------------------------------------------------------------------

    private static boolean reflecting;

    /** Mirrored: projectiles bounce back to their shooter's side; melee rebounds on the attacker. */
    @SubscribeEvent
    public static void onAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (reflecting || !victim.hasEffect(ModEffects.MIRRORED.get()) || victim.level().isClientSide()) return;
        DamageSource source = event.getSource();
        Entity direct = source.getDirectEntity();
        if (direct instanceof Projectile projectile && !(direct instanceof com.jams.relicforge.entity.RelicProjectile)) {
            // An arrow whose hit fails turns itself round at a tenth of its speed (AbstractArrow.onHitEntity),
            // so it's sped up eightfold first: it flies back at 80%. Other projectiles are simply reversed.
            projectile.setDeltaMovement(projectile.getDeltaMovement().scale(projectile instanceof AbstractArrow ? 8 : -1));
            projectile.setOwner(victim);
            projectile.hurtMarked = true;
            event.setCanceled(true);
            chime(victim);
        } else if (source.getEntity() instanceof LivingEntity attacker && attacker != victim && direct == attacker
                && (source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO) || source.is(DamageTypes.PLAYER_ATTACK))
                && attacker.distanceToSqr(victim) < 49) {
            reflecting = true;
            try {
                attacker.hurt(victim.damageSources().thorns(victim), event.getAmount());
            } finally {
                reflecting = false;
            }
            event.setCanceled(true);
            chime(victim);
        }
    }

    private static void chime(LivingEntity victim) {
        RelicSounds.play(victim.level(), victim.getX(), victim.getY(), victim.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE,
                SoundSource.PLAYERS, 1f, 1.8f);
    }

    // --- behaviour ----------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide()) return;
        if (!(e instanceof Mob mob)) return;
        if (mob.hasEffect(ModEffects.STUNNED.get())) {
            // Reeling: it stops where it stands and forgets what it was fighting.
            mob.getNavigation().stop();
            if (mob.getTarget() != null) mob.setTarget(null);
            if (e.tickCount % 10 == 0 && e.level() instanceof ServerLevel level) {
                Vec3 head = e.position().add(0, e.getBbHeight(), 0);
                com.jams.relicforge.cast.Visuals.tinted(level, STAR, com.jams.relicforge.core.visual.PowerCue.DAZED, head, head, e.getBbWidth(), 0);
            }
            return;
        }
        if (e.tickCount % 5 != 0) return;
        if (mob.hasEffect(ModEffects.FEARED.get())) flee(mob);
        else if (mob.hasEffect(ModEffects.PUPPETED.get())) puppet(mob);
        else if (mob.hasEffect(ModEffects.CONFUSED.get())) confuse(mob);
    }

    /** Rooted: no jumping out of it (fires on both sides, so the player's own client agrees). */
    @SubscribeEvent
    public static void onJump(LivingEvent.LivingJumpEvent event) {
        LivingEntity e = event.getEntity();
        if (e.hasEffect(ModEffects.ROOTED.get()) || e.hasEffect(ModEffects.STUNNED.get())) {
            Vec3 v = e.getDeltaMovement();
            e.setDeltaMovement(v.x * 0.2, Math.min(0, v.y), v.z * 0.2);
            e.hurtMarked = true;
        }
    }

    /** Whoever applies fear, confusion or a puppet (by a relic, /effect or a datapack) becomes its owner. */
    @SubscribeEvent
    public static void onAdded(MobEffectEvent.Added event) {
        var effect = event.getEffectInstance().getEffect();
        if (effect != ModEffects.FEARED.get() && effect != ModEffects.CONFUSED.get() && effect != ModEffects.PUPPETED.get()) return;
        if (event.getEffectSource() instanceof LivingEntity source && source != event.getEntity()) remember(event.getEntity(), source);
    }

    private static void flee(Mob mob) {
        CompoundTag tag = mob.getPersistentData();
        Vec3 from = new Vec3(tag.getDouble(FROM + "X"), tag.getDouble(FROM + "Y"), tag.getDouble(FROM + "Z"));
        LivingEntity caster = ownerEntity(mob);
        if (caster != null && caster.distanceToSqr(mob) < 32 * 32) from = caster.position();
        mob.setTarget(null);
        if (mob instanceof PathfinderMob pm) {
            Vec3 away = DefaultRandomPos.getPosAway(pm, 12, 6, from);
            if (away != null) pm.getNavigation().moveTo(away.x, away.y, away.z, 1.35);
        } else {
            Vec3 push = mob.position().subtract(from).multiply(1, 0, 1);
            if (push.lengthSqr() > 1e-4) mob.setDeltaMovement(mob.getDeltaMovement().add(push.normalize().scale(0.15)));
        }
    }

    private static void confuse(Mob mob) {
        if (mob.getTarget() != null && mob.getTarget().isAlive() && mob.getRandom().nextFloat() < 0.7f) return;
        UUID owner = owner(mob);
        LivingEntity nearest = mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(10),
                        o -> o != mob && o.isAlive() && !o.isSpectator() && !o.isInvulnerable() && !(o instanceof ArmorStand)
                                && !(o instanceof Player p && (p.isCreative() || p.getUUID().equals(owner))))
                .stream().min(Comparator.comparingDouble(o -> o.distanceToSqr(mob))).orElse(null);
        if (nearest != null) mob.setTarget(nearest);
    }

    private static void puppet(Mob mob) {
        UUID owner = owner(mob);
        LivingEntity master = ownerEntity(mob);
        // A player's puppet fights monsters; a monster's puppet fights whoever its master's powers would hit.
        java.util.function.Predicate<LivingEntity> foeOf = master == null || master instanceof Player
                ? o -> o instanceof Enemy
                : o -> o != master && !Casters.spares(master, o) && !(o instanceof Player p && (p.isCreative() || p.isSpectator()));
        LivingEntity current = mob.getTarget();
        if (current != null && current.isAlive() && current != mob && foeOf.test(current)) return;
        LivingEntity foe = mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(16),
                        o -> o != mob && o.isAlive() && foeOf.test(o) && !o.isInvulnerable()
                                && !(o.hasEffect(ModEffects.PUPPETED.get()) && owner != null && owner.equals(owner(o))))
                .stream().min(Comparator.comparingDouble(o -> o.distanceToSqr(mob))).orElse(null);
        mob.setTarget(foe);
    }

    /** Whoever cast the control effect, if they're still in this level. */
    @Nullable
    private static LivingEntity ownerEntity(LivingEntity e) {
        UUID owner = owner(e);
        if (owner == null || !(e.level() instanceof ServerLevel level)) return null;
        return level.getEntity(owner) instanceof LivingEntity l && l.isAlive() ? l : null;
    }

    /** Puppets won't turn on their puppeteer or the puppeteer's allies; the terrified won't turn on anyone. */
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity e = event.getEntity();
        LivingEntity next = event.getNewTarget();
        if (next == null) return;
        if (e.hasEffect(ModEffects.FEARED.get()) || e.hasEffect(ModEffects.STUNNED.get())) {
            event.setCanceled(true);
            return;
        }
        if (e.hasEffect(ModEffects.PUPPETED.get()) || e.hasEffect(ModEffects.CONFUSED.get())) {
            // A confused creature's own targeting would snap straight back to its caster; a puppet's never may.
            UUID owner = owner(e);
            if (owner == null) return;
            LivingEntity puppeteer = ownerEntity(e);
            boolean friend = puppeteer != null && (puppeteer instanceof Player ? puppeteer.isAlliedTo(next) : Casters.spares(puppeteer, next));
            if (next.getUUID().equals(owner) || friend) event.setCanceled(true);
        }
    }

    // --- players ----------------------------------------------------------------------------------

    /**
     * Players get control effects in a player-safe form (durations are short; see
     * EffectPrimitives): fear shoves them back from whoever frightened them, a puppet tugs them
     * towards its master. The client side (ClientControlFx) takes away the matching inputs,
     * reverses strafing while confused and shakes the view while afraid.
     */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 4 != 0) return;
        boolean feared = p.hasEffect(ModEffects.FEARED.get()), puppeted = p.hasEffect(ModEffects.PUPPETED.get());
        if (!feared && !puppeted) return;
        if (p.isCreative() || p.isSpectator()) return;
        CompoundTag tag = p.getPersistentData();
        Vec3 from = new Vec3(tag.getDouble(FROM + "X"), tag.getDouble(FROM + "Y"), tag.getDouble(FROM + "Z"));
        LivingEntity source = ownerEntity(p);
        if (source != null && source.distanceToSqr(p) < 32 * 32) from = source.position();
        Vec3 flat = p.position().subtract(from).multiply(1, 0, 1);
        if (flat.lengthSqr() < 1e-4) return;
        Vec3 away = flat.normalize();
        if (feared && p.onGround()) p.setDeltaMovement(p.getDeltaMovement().add(away.scale(0.22)).add(0, 0.05, 0));
        else if (puppeted && flat.lengthSqr() > 2.5 * 2.5) p.setDeltaMovement(p.getDeltaMovement().add(away.scale(-0.16)));
        else return;
        p.hurtMarked = true;
    }

    /** When a puppet or confusion wears off, the creature forgets who it was fighting. */
    @SubscribeEvent
    public static void onExpire(MobEffectEvent.Expired event) {
        if (event.getEffectInstance() == null || !(event.getEntity() instanceof Mob mob)) return;
        var effect = event.getEffectInstance().getEffect();
        if (effect == ModEffects.PUPPETED.get() || effect == ModEffects.CONFUSED.get()) mob.setTarget(null);
    }
}
