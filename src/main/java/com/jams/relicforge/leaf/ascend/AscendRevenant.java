package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.core.leaf.ascend.AscendBook;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Revenant (New Leaf, a new Path with its Illumination; depth pass step 5e). The rule: once every five minutes, a
 * blow that would kill you leaves you rising where you fell with a third of your health, in a pall of soul fire; every
 * heal you receive is halved. Branches: Grave (Chill Touch, Shallow Grave; Cold Hands: rising chills the creatures round
 * you), Wraith (Haunt, Restless; Unseen Rise: you rise unseen), Lich (Bone Ward, Grave Bargain; Phylactery: crouch and
 * use the ground with an empty hand to set it, and rise there instead). Trials: risen five times in a run, an elite
 * killed just after rising, a boss beaten after rising in its fight, a minute lived below a fifth of your health.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendRevenant {
    private AscendRevenant() {}

    static final int PALE = 0x6A8A7A;
    /** Shallow Grave: how often death can be refused instead. Restless: the health risen with instead. */
    static final int SHALLOW_GRAVE = 20 * 60 * 4;
    static final double RESTLESS = 0.45;
    /** Cold Hands: how far, how hard, how long. Chill Touch: how long a slowed foe stays slow. */
    static final double COLD_RANGE = 6;
    static final float COLD_HANDS = 4;
    static final int COLD_TICKS = 80, CHILL_TICKS = 40;
    /** Unseen Rise (ticks). Bone Ward (health points of ward). Haunt: kills this soon after rising heal this share. */
    static final int UNSEEN_TICKS = 80, HAUNT_TICKS = 200, FRESH_TICKS = 200;
    static final float BONE_WARD = 8;
    static final double HAUNT = 0.10;
    /** A boss fight's rising counts this long (ticks). */
    static final int FIGHT_TICKS = 20 * 60 * 3;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static final class Live {
        long rose = Long.MIN_VALUE / 2;
        BlockPos phylactery;
        ResourceKey<Level> phylacteryDim;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.REVENANT, id);
    }

    private static AscendBook book(ServerPlayer p) {
        return SpatialCore.get(p).map(c -> c.stats().leaf().ascend()).orElse(null);
    }

    /** When the walker last rose (seconds of the overworld's clock, kept with the run's book so a logout can't reset it). */
    private static long roseAt(ServerPlayer p) {
        AscendBook b = book(p);
        return b == null || b.counter("rev_rose") == 0 ? Long.MIN_VALUE / 2 : b.counter("rev_rose") * 20L;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void dying(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.REVENANT)) return;
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY) || p.isCreative() || p.isSpectator()) return;
        long now = p.server.overworld().getGameTime();
        int every = has(p, "shallow_grave") ? SHALLOW_GRAVE : PathRules.REVENANT_EVERY;
        if (now - roseAt(p) < every) return;
        AscendBook b = book(p);
        if (b == null) return;
        event.setCanceled(true);
        b.count("rev_rose", (int) (now / 20) - b.counter("rev_rose"));
        SpatialCore.get(p).ifPresent(c -> c.stats().markDirty());
        Live l = LIVE.of(p);
        l.rose = p.level().getGameTime();
        p.setHealth((float) (p.getMaxHealth() * (has(p, "restless") ? RESTLESS : PathRules.REVENANT_RISE)));
        p.clearFire();
        p.invulnerableTime = 40;
        // Phylactery: rise there instead (in the same world).
        if (l.phylactery != null && has(p, "phylactery") && p.level().dimension().equals(l.phylacteryDim))
            p.teleportTo(l.phylactery.getX() + 0.5, l.phylactery.getY() + 1, l.phylactery.getZ() + 0.5);
        if (p.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.getX(), p.getY() + 0.5, p.getZ(), 40, 0.4, 0.8, 0.4, 0.04);
            level.sendParticles(ParticleTypes.SOUL, p.getX(), p.getY() + 1, p.getZ(), 12, 0.4, 0.6, 0.4, 0.02);
        }
        p.level().playSound(null, p.blockPosition(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.4f, 0.6f);
        p.level().playSound(null, p.blockPosition(), SoundEvents.WITHER_SKELETON_AMBIENT, SoundSource.PLAYERS, 0.6f, 0.6f);
        AscendService.advance(p, "rev_rise", 1);
        if (has(p, "unseen_rise")) p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, UNSEEN_TICKS, 0, false, false));
        if (has(p, "bone_ward")) p.setAbsorptionAmount(Math.max(p.getAbsorptionAmount(), BONE_WARD));
        if (has(p, "cold_hands")) for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(COLD_RANGE))) {
            if (!Allies.foe(p, m)) continue;
            m.hurt(p.damageSources().freeze(), COLD_HANDS);
            m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, COLD_TICKS, 3));
            m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, COLD_TICKS, 0));
            m.setTicksFrozen(Math.max(m.getTicksFrozen(), 160));
        }
        if (has(p, "unseen_rise")) for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(24)))
            if (m.getTarget() == p && !AscendKit.boss(m)) m.setTarget(null);
    }

    /** Every heal halved (Grave Bargain: not below half your health). */
    @SubscribeEvent
    public static void heal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.REVENANT)) return;
        if (has(p, "grave_bargain") && p.getHealth() < p.getMaxHealth() / 2) return;
        event.setAmount(event.getAmount() * (float) PathRules.REVENANT_HEAL);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !(event.getSource().getEntity() instanceof ServerPlayer p) || p == victim) return;
        if (has(p, "chill_touch") && p.getHealth() < p.getMaxHealth() / 2)
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, CHILL_TICKS, 1));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        if (AscendKit.boss(dead)) for (ServerPlayer p : AscendKit.walkersNear(dead, Path.REVENANT)) {
            Live l = LIVE.peek(p);
            if (l != null && p.level().getGameTime() - l.rose <= FIGHT_TICKS) AscendService.advance(p, "rev_boss", 1);
        }
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k == null || !AscendKit.walks(k, Path.REVENANT)) return;
        Live l = LIVE.peek(k);
        long since = l == null ? Long.MAX_VALUE : k.level().getGameTime() - l.rose;
        if (since <= FRESH_TICKS && AscendKit.elite(dead)) AscendService.advance(k, "rev_rise_kill", 1);
        if (since <= HAUNT_TICKS && has(k, "haunt")) {
            k.heal((float) (k.getMaxHealth() * HAUNT));
            AscendKit.motes(k, PALE, 8, 0.9f);
        }
    }

    /** Phylactery: crouch and use the ground with an empty hand, out of a fight, to set it there. */
    @SubscribeEvent
    public static void use(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getHand() != InteractionHand.MAIN_HAND || !p.isCrouching()) return;
        if (!p.getMainHandItem().isEmpty() || !has(p, "phylactery")) return;
        boolean calm = SpatialCore.get(p).map(c -> c.stats().outOfCombat(p.level().getGameTime())).orElse(false);
        if (!calm) return;
        Live l = LIVE.of(p);
        l.phylactery = event.getPos().immutable();
        l.phylacteryDim = p.level().dimension();
        if (p.level() instanceof ServerLevel level)
            level.sendParticles(ParticleTypes.SOUL, l.phylactery.getX() + 0.5, l.phylactery.getY() + 1.2, l.phylactery.getZ() + 0.5, 16, 0.3, 0.4, 0.3, 0.02);
        p.level().playSound(null, l.phylactery, SoundEvents.SOUL_SAND_PLACE, SoundSource.PLAYERS, 1f, 0.6f);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 11) return;
        if (!AscendKit.walks(p, Path.REVENANT) || !p.isAlive()) return;
        if (p.getHealth() < p.getMaxHealth() / 5) AscendService.advance(p, "rev_low", 1);
        // A faint pall shows the phylactery to its maker (and anyone near it).
        Live l = LIVE.peek(p);
        if (l != null && l.phylactery != null && p.level().dimension().equals(l.phylacteryDim) && p.level() instanceof ServerLevel level
                && p.tickCount % 60 == 11)
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, l.phylactery.getX() + 0.5, l.phylactery.getY() + 1.1, l.phylactery.getZ() + 0.5, 2, 0.1, 0.2, 0.1, 0);
    }
}
