package com.jams.relicforge.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.Behaviour;
import com.jams.relicforge.core.blight.Mutation;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.entity.Facsimile;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * What blighted creatures do (step 3 of project files blight/blight-design.md): they hunt everything that isn't
 * their Hive (a cow gets an attack), each mutation does what its growth shows, the Hive is alerted when one of them
 * finds you ({@link HiveMind}), their wounds spread the Blight, and budding creatures fall apart into buds.
 * Hives and territory (step 4) aren't here yet.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BlightBehaviour {
    private BlightBehaviour() {}

    /** In persistent data: a bud (never buds, drops nothing), a creature that has split once, its comb's cells. */
    static final String BUD = "relicforge_blight_bud", SPLIT = "relicforge_blight_split", CELLS = "relicforge_blight_cells";

    /** Per creature: when each mutation can act next, when it was last hit, when it last struck, and its last prey. */
    private static final class Mind {
        final long[] ready = new long[Mutation.values().length];
        long hit = Long.MIN_VALUE / 2, struck = Long.MIN_VALUE / 2;
        LivingEntity prey;
        long seed = Long.MIN_VALUE;
        int strain = -1;
        Set<Mutation> mutations = EnumSet.noneOf(Mutation.class);
    }

    private static final Map<Mob, Mind> MINDS = new WeakHashMap<>();

    private static Mind mind(Mob m, Blight.State s) {
        Mind mind = MINDS.computeIfAbsent(m, k -> new Mind());
        if (s != null && (mind.seed != s.seed() || mind.strain != s.strain())) {
            mind.seed = s.seed();
            mind.strain = s.strain();
            List<Mutation> list = s.mutations();
            mind.mutations = list.isEmpty() ? EnumSet.noneOf(Mutation.class) : EnumSet.copyOf(list);
        }
        return mind;
    }

    /** A blighted creature's mutations (empty when it isn't blighted). */
    public static Set<Mutation> mutations(Mob m) {
        Blight.State s = Blight.get(m);
        return s == null || s.stage() < Strain.BLIGHTED ? EnumSet.noneOf(Mutation.class) : mind(m, s).mutations;
    }

    private static Blight.State blighted(Entity e) {
        if (!(e instanceof Mob m)) return null;
        Blight.State s = Blight.get(m);
        return s != null && s.stage() >= Strain.BLIGHTED ? s : null;
    }

    // --- turning and joining ----------------------------------------------------------------------------

    /** A creature that has just turned: its hunting goals, its comb. */
    static void turned(Mob mob, Blight.State s) {
        goals(mob, true);
        if (mind(mob, s).mutations.contains(Mutation.COMB) && !mob.getPersistentData().contains(CELLS)) {
            mob.getPersistentData().putInt(CELLS, Behaviour.combCells(s.strain()));
        }
    }

    /** Puts the hunting goals on (or takes them off). Facsimiles keep their own way of fighting. */
    static void goals(Mob mob, boolean on) {
        mob.targetSelector.removeAllGoals(g -> g instanceof BlightGoals.Hunt);
        mob.goalSelector.removeAllGoals(g -> g instanceof BlightGoals.Strike);
        if (!on || mob instanceof Facsimile) return;
        mob.targetSelector.addGoal(1, new BlightGoals.Hunt(mob));
        boolean fights = mob instanceof Enemy || mob.goalSelector.getAvailableGoals().stream().anyMatch(w -> w.getGoal() instanceof MeleeAttackGoal);
        if (!fights) mob.goalSelector.addGoal(0, new BlightGoals.Strike(mob));
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob mob)) return;
        if (blighted(mob) != null) goals(mob, true); // goals aren't saved
    }

    // --- every tick -------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) return;
        if (level.getGameTime() % 10 == mob.getId() % 10 && Blight.get(mob) != null) forgive(mob);
        Blight.State s = blighted(mob);
        if (s == null) return;
        if (HiveMind.tick(mob)) return;
        Mind mind = mind(mob, s);
        long now = level.getGameTime();
        LivingEntity target = mob.getTarget();
        if (target != null && !target.isAlive()) target = null;

        if (mind.mutations.contains(Mutation.CROWN)) {
            // It knows where you are: a lost target within its senses is found again.
            if (target != null) mind.prey = target;
            else if (mind.prey != null && mind.prey.isAlive() && mind.prey.level() == level
                    && mind.prey.distanceTo(mob) <= Behaviour.senseRange(s.strain()) && !(mind.prey instanceof Player p && (p.isCreative() || p.isSpectator()))) {
                mob.setTarget(mind.prey);
                target = mob.getTarget();
            }
        }
        if (target != null && now % 10 == 0) shimBrain(mob, target);

        if (mind.mutations.contains(Mutation.COMB) && now % Behaviour.COMB_EVERY == 0 && now - mind.hit >= Behaviour.COMB_QUIET
                && mob.getHealth() < mob.getMaxHealth()) {
            int cells = mob.getPersistentData().getInt(CELLS);
            if (cells > 0) mob.heal((float) Behaviour.combHeal(cells, s.strain()));
        }
        if (target == null) return;

        double d = mob.distanceTo(target);
        boolean sees = mob.hasLineOfSight(target);
        Vector3f colour = colour(s);
        if (mind.mutations.contains(Mutation.RESIN) && ready(mind, Mutation.RESIN, now) && sees
                && d >= Behaviour.RESIN_MIN && d <= Behaviour.RESIN_MAX) {
            mind.ready[Mutation.RESIN.ordinal()] = now + Behaviour.RESIN_COOLDOWN;
            line(level, mob.getEyePosition(), target.getEyePosition(), new Vector3f(0.75f, 0.45f, 0.1f), 1.4f);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.LLAMA_SPIT, SoundSource.HOSTILE, 1, 0.6f);
            if (target.hurt(mob.damageSources().mobAttack(mob), (float) Behaviour.resinDamage(s.strain()))) {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, Behaviour.RESIN_SLOW_TICKS, Behaviour.resinSlow(s.strain())), mob);
                target.setSecondsOnFire(Behaviour.RESIN_BURN_SECONDS);
            }
        }
        if (mind.mutations.contains(Mutation.REACH) && ready(mind, Mutation.REACH, now) && sees
                && d > reachOf(mob) && d <= Behaviour.reach(s.strain())) {
            // The hovering limb shoots out along its threads and back.
            mind.ready[Mutation.REACH.ordinal()] = now + Behaviour.REACH_COOLDOWN;
            line(level, mob.position().add(0, mob.getBbHeight() * 0.5, 0), target.position().add(0, target.getBbHeight() * 0.5, 0), colour, 0.8f);
            mob.swing(InteractionHand.MAIN_HAND);
            strike(mob, s, target);
        }
        if (mind.mutations.contains(Mutation.CORE) && ready(mind, Mutation.CORE, now) && sees && d <= Behaviour.CORE_RANGE) {
            mind.ready[Mutation.CORE.ordinal()] = now + Behaviour.CORE_COOLDOWN;
            line(level, mob.position().add(0, mob.getBbHeight() * 0.55, 0), target.getEyePosition(), colour, 1.8f);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 0.8f, 1.6f);
            target.hurt(mob.damageSources().indirectMagic(mob, mob), (float) Behaviour.corePulse(s.strain()));
        }
        if (mind.mutations.contains(Mutation.TETHER) && ready(mind, Mutation.TETHER, now) && sees
                && d > reachOf(mob) + 1 && d <= Behaviour.TETHER_RANGE) {
            mind.ready[Mutation.TETHER.ordinal()] = now + Behaviour.TETHER_COOLDOWN;
            line(level, mob.position().add(0, mob.getBbHeight() * 0.5, 0), target.position().add(0, target.getBbHeight() * 0.5, 0), colour, 0.6f);
            level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.HOSTILE, 1, 0.5f);
            Vec3 pull = mob.position().subtract(target.position()).normalize().scale(Behaviour.tetherPull(s.strain()));
            target.setDeltaMovement(target.getDeltaMovement().add(pull.x, 0.25, pull.z));
            target.hurtMarked = true;
        }
    }

    private static boolean ready(Mind mind, Mutation m, long now) {
        return now >= mind.ready[m.ordinal()];
    }

    /** About how far the creature's own melee reaches. */
    static double reachOf(Mob mob) {
        return mob.getBbWidth() + 1.5;
    }

    /**
     * Drops any grudge against the Blight that slipped past the target event (a brain's memory, another mod setting a
     * target directly): nothing with the Blight hunts anything else with it.
     */
    private static void forgive(Mob mob) {
        if (HiveMind.kin(mob.getTarget())) mob.setTarget(null);
        var brain = mob.getBrain();
        if (brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)
                && HiveMind.kin(brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null))) {
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
        }
        if (!(mob.level() instanceof ServerLevel sl)) return;
        if (brain.checkMemory(MemoryModuleType.ANGRY_AT, MemoryStatus.REGISTERED)
                && brain.getMemory(MemoryModuleType.ANGRY_AT).map(id -> sl.getEntity(id) instanceof LivingEntity l && HiveMind.kin(l)).orElse(false)) {
            brain.eraseMemory(MemoryModuleType.ANGRY_AT);
        }
        if (mob instanceof net.minecraft.world.entity.NeutralMob n && n.getPersistentAngerTarget() != null
                && sl.getEntity(n.getPersistentAngerTarget()) instanceof LivingEntity l && HiveMind.kin(l)) {
            n.stopBeingAngry();
        }
    }

    /** A blow from a blighted creature: its own attack if it has one, otherwise the shim's. */
    static void strike(Mob mob, Blight.State s, LivingEntity target) {
        if (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) mob.doHurtTarget(target);
        else target.hurt(mob.damageSources().mobAttack(mob), (float) Behaviour.baseMelee(s.strain()));
    }

    /** Creatures run by a brain (piglins, hoglins, many modded ones) take their target from it. */
    static void shimBrain(Mob mob, LivingEntity target) {
        if (mob.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)
                && mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) != target) {
            mob.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, target);
        }
    }

    static Vector3f colour(Blight.State s) {
        int c = s.colour();
        return new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f);
    }

    /** A line of hive-light (or resin) motes from {@code a} to {@code b}. */
    static void line(ServerLevel level, Vec3 a, Vec3 b, Vector3f colour, float size) {
        DustParticleOptions dust = new DustParticleOptions(colour, size);
        double len = a.distanceTo(b);
        int n = Math.max(2, (int) (len * 3));
        for (int i = 0; i <= n; i++) {
            Vec3 p = a.lerp(b, i / (double) n);
            level.sendParticles(dust, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    // --- targets -----------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide || Blight.get(mob) == null) return;
        LivingEntity next = event.getNewTarget();
        if (next == null) return;
        // Turning on the Blight (its own Hive, another, or a creature still turning), or frozen for the alert: no.
        if (HiveMind.kin(next) || HiveMind.frozen(mob)) {
            event.setCanceled(true);
            return;
        }
        Blight.State s = blighted(mob);
        if (s == null) return;
        if (next instanceof Player p && !p.isCreative() && !p.isSpectator() && mob.getTarget() != next) HiveMind.alert(mob, s, p);
    }

    /** Blows between creatures of the Blight (a stray arrow, a sweep, a creeper) do nothing, so no grudge starts. */
    @SubscribeEvent
    public static void onAttack(net.minecraftforge.event.entity.living.LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !HiveMind.kin(victim)) return;
        if (event.getSource().getEntity() instanceof Mob by && by != victim && HiveMind.kin(by)) event.setCanceled(true);
    }

    // --- hits --------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        long now = victim.level().getGameTime();
        Entity by = event.getSource().getEntity();

        Blight.State attacker = blighted(by);
        if (attacker != null) mind((Mob) by, attacker).struck = now; // the bloom opens to strike

        Blight.State s = blighted(victim);
        if (s == null) return;
        Mob mob = (Mob) victim;
        Mind mind = mind(mob, s);
        float amount = event.getAmount();
        if (mind.mutations.contains(Mutation.CORE)) amount *= (float) Behaviour.CORE_WEAKNESS;
        if (mind.mutations.contains(Mutation.BLOOM) && now - mind.struck > Behaviour.BLOOM_OPEN) {
            Vec3 from = event.getSource().getSourcePosition();
            if (from != null && Behaviour.inFront(mob.yBodyRot, from.x - mob.getX(), from.z - mob.getZ())) {
                amount *= (float) Behaviour.BLOOM_THROUGH;
                mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 0.7f, 0.6f);
            }
        }
        if (mind.mutations.contains(Mutation.COMB) && amount >= Behaviour.CELL_BREAK) {
            int cells = mob.getPersistentData().getInt(CELLS);
            if (cells > 0) {
                mob.getPersistentData().putInt(CELLS, cells - 1);
                mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.HOSTILE, 1, 0.7f);
            }
        }
        mind.hit = now;
        event.setAmount(amount);
        if (by instanceof Player p && !p.isCreative() && !p.isSpectator()) HiveMind.alert(mob, s, p);
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level) || event.getAmount() <= 0) return;

        // A wound from a blighted creature can carry the Blight.
        Blight.State by = blighted(event.getSource().getDirectEntity());
        if (by != null && victim instanceof Mob prey && Blight.get(prey) == null && Blight.canTake(prey)
                && level.getGameRules().getBoolean(Blight.SPREAD) && prey.getRandom().nextDouble() < Behaviour.INFECT_CHANCE) {
            Blight.infect(prey, Behaviour.woundStrain(by.strain()), Aspect.byId(by.aspect()), by.hive());
        }

        // Budding: half its health gone, a bud falls off (once).
        Blight.State s = blighted(victim);
        if (s == null) return;
        Mob mob = (Mob) victim;
        if (mind(mob, s).mutations.contains(Mutation.BUDDING) && !mob.getPersistentData().getBoolean(BUD)
                && !mob.getPersistentData().getBoolean(SPLIT)) {
            float left = mob.getHealth() - event.getAmount();
            if (left > 0 && left <= mob.getMaxHealth() / 2) {
                mob.getPersistentData().putBoolean(SPLIT, true);
                bud(level, mob, s);
            }
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) return;
        HiveMind.forget(mob);
        Blight.State s = blighted(mob);
        if (s == null || mob.getPersistentData().getBoolean(BUD) || !mind(mob, s).mutations.contains(Mutation.BUDDING)) return;
        for (int i = Behaviour.buds(s.strain()); i > 0; i--) bud(level, mob, s);
    }

    /** A bud falls off: the same creature, small where it can be, at half the strain. */
    private static void bud(ServerLevel level, Mob parent, Blight.State s) {
        Entity e = parent.getType().create(level);
        if (!(e instanceof Mob bud)) return;
        double a = parent.getRandom().nextDouble() * Math.PI * 2;
        bud.moveTo(parent.getX() + Math.cos(a) * 0.6, parent.getY() + parent.getBbHeight() * 0.5, parent.getZ() + Math.sin(a) * 0.6,
                parent.getRandom().nextFloat() * 360, 0);
        bud.setBaby(true);
        bud.getPersistentData().putBoolean(BUD, true);
        bud.setDeltaMovement(Math.cos(a) * 0.3, 0.35, Math.sin(a) * 0.3);
        if (!level.addFreshEntity(bud)) return;
        Blight.blight(bud, Behaviour.budStrain(s.strain()), Aspect.byId(s.aspect()), s.hive());
        bud.setHealth(bud.getMaxHealth() * 0.5f);
        if (parent.getTarget() != null) bud.setTarget(parent.getTarget());
        level.playSound(null, bud.getX(), bud.getY(), bud.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1, 0.5f);
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        if (event.getEntity().getPersistentData().getBoolean(BUD)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onExperience(LivingExperienceDropEvent event) {
        if (event.getEntity().getPersistentData().getBoolean(BUD)) event.setDroppedExperience(0);
    }
}
