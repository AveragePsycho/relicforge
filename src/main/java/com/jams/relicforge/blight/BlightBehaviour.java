package com.jams.relicforge.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.Behaviour;
import com.jams.relicforge.core.blight.Mutation;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.entity.BlightResin;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.BlightStrikePacket;
import com.jams.relicforge.network.ModNetwork;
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
import net.minecraftforge.network.PacketDistributor;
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
        /** Attacks under way: the limb in flight, the core charging (and where it locked), the threads reeling. */
        LivingEntity reachAt, coreAt, tetherAt;
        long reachLands, coreFires, tetherEnds;
        Vec3 coreAim;
    }

    private static final Map<Mob, Mind> MINDS = new WeakHashMap<>();

    private static Mind mind(Mob m, Blight.State s) {
        Mind mind = MINDS.computeIfAbsent(m, k -> new Mind());
        if (s != null && (mind.seed != s.seed() || mind.strain != s.strain())) {
            mind.seed = s.seed();
            mind.strain = s.strain();
            List<Mutation> list = s.mutations();
            mind.mutations = list.isEmpty() ? EnumSet.noneOf(Mutation.class) : EnumSet.copyOf(list);
            // A Hive Lord has every attack the Blight has, and always knows where you are.
            if (BlightForms.lord(m)) mind.mutations.addAll(EnumSet.of(Mutation.CORE, Mutation.REACH, Mutation.TETHER, Mutation.RESIN, Mutation.CROWN));
        }
        return mind;
    }

    /** A blighted creature's mutations (empty when it isn't blighted). */
    public static Set<Mutation> mutations(Mob m) {
        Blight.State s = Blight.get(m);
        return s == null || s.stage() < Strain.BLIGHTED ? EnumSet.noneOf(Mutation.class) : mind(m, s).mutations;
    }

    private static Blight.State blighted(Entity e) {
        if (!(e instanceof Mob m) || e instanceof com.jams.relicforge.entity.BlightSovereign || e instanceof com.jams.relicforge.entity.BlightHegemon) return null; // its own brain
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
        // rf546: one stuck where it can't get at anyone gives up, then sinks back into its Hive.
        if ((level.getGameTime() + mob.getId()) % BlightCrowd.CHECK == 0 && Blight.get(mob) != null && BlightCrowd.watch(level, mob, level.getGameTime())) return;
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
            else if (mind.prey != null && mind.prey.isAlive() && mind.prey.level() == level && !BlightCrowd.lulled(mob)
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
        attacks(level, mob, s, mind, now);
        BlightForms.tick(level, mob, s, target, now);
        if (target == null || BlightForms.busy(mob)) return;

        double d = mob.distanceTo(target);
        boolean sees = mob.hasLineOfSight(target);
        int colour = s.colour();
        if (mind.mutations.contains(Mutation.RESIN) && ready(mind, Mutation.RESIN, now) && sees && mind.coreAt == null
                && d >= Behaviour.RESIN_MIN && d <= Behaviour.RESIN_MAX) {
            // A glob you can see coming and step out of: thrown where you'll be, arcing.
            mind.ready[Mutation.RESIN.ordinal()] = now + Behaviour.RESIN_COOLDOWN;
            BlightResin glob = new BlightResin(level, mob, (float) Behaviour.resinDamage(s.strain()), Behaviour.resinSlow(s.strain()), colour);
            Vec3 from = mob.getEyePosition().add(mob.getLookAngle().scale(mob.getBbWidth() * 0.5));
            glob.setPos(from.x, from.y - 0.1, from.z);
            Vec3 aim = target.position().add(0, target.getBbHeight() * 0.5, 0).add(target.getDeltaMovement().multiply(1, 0, 1).scale(d / Behaviour.RESIN_SPEED * 0.6));
            Vec3 to = aim.subtract(glob.position());
            glob.shoot(to.x, to.y + Behaviour.resinLift(Math.sqrt(to.x * to.x + to.z * to.z)), to.z, Behaviour.RESIN_SPEED, 2f);
            level.addFreshEntity(glob);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.LLAMA_SPIT, SoundSource.HOSTILE, 1, 0.5f);
            level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.HOSTILE, 0.8f, 0.6f);
        }
        if (mind.mutations.contains(Mutation.REACH) && ready(mind, Mutation.REACH, now) && sees && mind.reachAt == null
                && d > reachOf(mob) && d <= Behaviour.reach(s.strain())) {
            // The hovering limb shoots out along its threads, lands its blow when it gets there, and is drawn back.
            mind.ready[Mutation.REACH.ordinal()] = now + Behaviour.REACH_COOLDOWN;
            mind.reachAt = target;
            mind.reachLands = now + Behaviour.REACH_OUT;
            send(mob, BlightStrikePacket.SPEAR, target, target.position(), colour, Behaviour.REACH_OUT + 1 + Behaviour.REACH_BACK);
            mob.swing(InteractionHand.MAIN_HAND);
        }
        if (mind.mutations.contains(Mutation.CORE) && ready(mind, Mutation.CORE, now) && sees && mind.coreAt == null && d <= Behaviour.CORE_RANGE) {
            // The tell: the core swells for a moment before it fires.
            mind.ready[Mutation.CORE.ordinal()] = now + Behaviour.CORE_COOLDOWN;
            mind.coreAt = target;
            mind.coreFires = now + Behaviour.CORE_CHARGE;
            mind.coreAim = null;
            send(mob, BlightStrikePacket.CHARGE, target, new Vec3(Double.NaN, 0, 0), colour, Behaviour.CORE_CHARGE - Behaviour.CORE_LOCK);
        }
        if (mind.mutations.contains(Mutation.TETHER) && ready(mind, Mutation.TETHER, now) && sees && mind.tetherAt == null
                && d > reachOf(mob) + 1 && d <= Behaviour.TETHER_RANGE && BlightShoves.mayReel(target, now)) {
            mind.ready[Mutation.TETHER.ordinal()] = now + Behaviour.TETHER_COOLDOWN;
            mind.tetherAt = target;
            mind.tetherEnds = now + Behaviour.TETHER_SHOT + Behaviour.TETHER_HOLD;
            BlightShoves.reeling(target, mind.tetherEnds);
            send(mob, BlightStrikePacket.TETHER, target, target.position(), colour, Behaviour.TETHER_SHOT + Behaviour.TETHER_HOLD);
        }
    }

    /** Attacks under way: the limb landing, the core charging and firing, the threads reeling you in. */
    private static void attacks(ServerLevel level, Mob mob, Blight.State s, Mind mind, long now) {
        if (mind.reachAt != null && now >= mind.reachLands) {
            LivingEntity t = mind.reachAt;
            mind.reachAt = null;
            if (t.isAlive() && t.level() == level && mob.distanceTo(t) <= Behaviour.reach(s.strain()) + 1.5) {
                // The limb pokes from afar; batting you further away from it would only juggle you.
                BlightShoves.without(() -> strike(mob, s, t));
                level.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.HOSTILE, 0.8f, 0.7f);
            }
        }
        if (mind.coreAt != null) {
            LivingEntity t = mind.coreAt;
            Vec3 core = mob.position().add(0, mob.getBbHeight() * 0.55, 0);
            if (!t.isAlive() || t.level() != level) {
                mind.coreAt = null;
            } else {
                // It holds still and stares while it charges.
                mob.getNavigation().stop();
                mob.getLookControl().setLookAt(t, 30, 30);
                if (mind.coreAim == null && now >= mind.coreFires - Behaviour.CORE_LOCK) {
                    mind.coreAim = t.position().add(0, t.getBbHeight() * 0.5, 0);
                    send(mob, BlightStrikePacket.CHARGE, t, mind.coreAim, s.colour(), Behaviour.CORE_LOCK);
                    level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 0.9f, 1.8f);
                }
                if (now >= mind.coreFires) {
                    mind.coreAt = null;
                    Vec3 aim = mind.coreAim != null ? mind.coreAim : t.position().add(0, t.getBbHeight() * 0.5, 0);
                    Vec3 dir = aim.subtract(core).normalize();
                    Vec3 far = core.add(dir.scale(Behaviour.CORE_BEAM_RANGE));
                    var block = level.clip(new net.minecraft.world.level.ClipContext(core, far, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                            net.minecraft.world.level.ClipContext.Fluid.NONE, mob));
                    Vec3 end = block.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? far : block.getLocation();
                    // Whatever stands in the beam is hit, not just its prey (but never the Blight).
                    for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(core, end).inflate(1),
                            v -> v != mob && v.isAlive() && !HiveMind.kin(v))) {
                        var hit = v.getBoundingBox().inflate(Behaviour.CORE_BEAM_WIDTH).clip(core, end);
                        if (hit.isPresent()) v.hurt(mob.damageSources().indirectMagic(mob, mob), (float) Behaviour.corePulse(s.strain()));
                    }
                    send(mob, BlightStrikePacket.BEAM, t, end, s.colour(), Behaviour.CORE_BEAM);
                }
            }
        }
        if (mind.tetherAt != null) {
            LivingEntity t = mind.tetherAt;
            long latched = mind.tetherEnds - Behaviour.TETHER_HOLD;
            boolean gone = !t.isAlive() || t.level() != level;
            if (gone || now >= mind.tetherEnds) {
                mind.tetherAt = null;
            } else if (mob.distanceTo(t) > Behaviour.TETHER_SNAP || (now > latched && !mob.hasLineOfSight(t))) {
                mind.tetherAt = null;
                send(mob, BlightStrikePacket.SNAP, t, t.position(), s.colour(), 1);
            } else if (now >= latched && mob.distanceTo(t) > reachOf(mob) + 0.5) {
                if (now == latched) level.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.HOSTILE, 1, 0.5f);
                // A steady drag along the ground, never a lift: set, not added, so a long reel can't build into a fling.
                Vec3 pull = mob.position().subtract(t.position()).multiply(1, 0, 1).normalize().scale(Behaviour.tetherSpeed(s.strain()) * BlightBrewEffects.pull(t));
                t.setDeltaMovement(pull.x, Math.min(0, t.getDeltaMovement().y), pull.z);
                t.hurtMarked = true;
                BlightShoves.shoved(t, now);
            }
        }
    }

    private static void send(Mob mob, int kind, LivingEntity target, Vec3 at, int colour, int ticks) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                new BlightStrikePacket(kind, mob.getId(), target == null ? -1 : target.getId(), at.x, at.y, at.z, colour, ticks));
    }

    /** Lets go of the prey it would otherwise keep hunting (a Hive Lord turning back to its Heart). */
    static void forgetPrey(Mob mob) {
        Mind mind = MINDS.get(mob);
        if (mind != null) mind.prey = null;
    }

    /** Whether it is charging its core (it starts nothing else meanwhile). */
    static boolean busy(Mob mob) {
        Mind mind = MINDS.get(mob);
        return mind != null && mind.coreAt != null;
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
        // Tone-down T11: only hostile creatures catch it from a wound (animals and villagers only near a Heart).
        if (by != null && victim instanceof Mob prey && prey instanceof net.minecraft.world.entity.monster.Enemy
                && Blight.get(prey) == null && Blight.canTake(prey)
                && level.getGameRules().getBoolean(Blight.SPREAD) && prey.getRandom().nextDouble() < Behaviour.INFECT_CHANCE
                && !com.jams.relicforge.rune.Wards.sealed(level, prey.blockPosition()) // rf408: a Ward's Seal turns it aside
                && !BlightCrowd.crowded(level, prey.blockPosition())) { // rf546: nor where the Blight has enough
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
        if (BlightCrowd.crowded(level, parent.blockPosition())) return; // rf546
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
