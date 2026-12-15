package com.jams.relicforge.bloom;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.city.CityOutbreak;
import com.jams.relicforge.city.CitySpawns;
import com.jams.relicforge.core.horde.CityField;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.horde.HordeService;
import com.jams.relicforge.network.BloomStatePacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.EnumSet;
import java.util.UUID;

/**
 * Creatures the Bloom takes (core rules, "Other creatures"; Q3 A): a vanilla animal, villager or monster inside a Bloom
 * city that is bitten, or that stays in spores, staggers for a few seconds and turns. It keeps its own model (thread A
 * grows the growths on it from {@link com.jams.relicforge.client.bloom.ClientBloom#turned}), hunts players, bites (and
 * so spreads the Bloom) and leaves Facsimiles and the Bloom's own alone. Tamed pets, mounts and ridden or leashed
 * creatures are spared, as from the Blight. Facsimiles are immune.
 *
 * <p>The spread stays inside the city: a turned creature outside one dies off within a minute. One left alone in a city,
 * with no player near for half a minute, sinks into the city's count (horde thread B), where it joins the crowd.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BloomTurning {
    private BloomTurning() {}

    static final String TURNING = "relicforge_bloom_turning", TURNED = "relicforge_bloom_turned";
    private static final String DATA = "relicforge_bloom";
    /** Ticks of stagger between the bite and the turn. */
    static final int STAGGER = 60;
    /** Spore strength a creature breathes before it turns (a full cloud: four seconds). */
    static final float SPORES_TO_TURN = 4;
    /** Ticks outside a city before a turned creature dies off (plus up to the same again, by creature). */
    static final int OUTSIDE_DIES = 600;
    /** Ticks a turned creature waits with no player within {@link #ABSORB_RANGE} before it joins the city's count. */
    static final int ABSORB_AFTER = 600;
    static final double ABSORB_RANGE = 96;
    /** How far a turned creature with no player to hunt looks for a creature to bite. */
    static final double SPREAD_RANGE = 12;

    /** Never taken (bosses and the like), on top of everything that isn't a vanilla creature. */
    public static final TagKey<EntityType<?>> IMMUNE = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("bloom_immune"));
    /** Another mod's creatures that the Bloom may take as if they were vanilla. */
    public static final TagKey<EntityType<?>> TAKES = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("bloom_takes"));

    private static final UUID SPEED = UUID.fromString("b1009e57-6c1d-4c3e-9f0a-0b10011e0011");
    private static final UUID FOLLOW = UUID.fromString("b1009e57-6c1d-4c3e-9f0a-0b10011e0012");

    public static boolean turned(Mob m) {
        return m.getTags().contains(TURNED);
    }

    public static boolean turning(Mob m) {
        return m.getTags().contains(TURNING);
    }

    /** What clients are told about it (0: nothing). */
    static byte state(Mob m) {
        return turned(m) ? BloomStatePacket.TURNED : turning(m) ? BloomStatePacket.TURNING : 0;
    }

    /** Whether the Bloom can take this creature at all, wherever it is. */
    public static boolean takeable(Mob m) {
        if (m instanceof Facsimile || turned(m) || turning(m) || !m.isAlive() || m.isNoAi()) return false;
        EntityType<?> type = m.getType();
        if (type.is(IMMUNE)) return false;
        boolean vanilla = "minecraft".equals(EntityType.getKey(type).getNamespace());
        if (!vanilla && !type.is(TAKES)) return false;
        if (!(m instanceof Animal || m instanceof AbstractVillager || m instanceof Enemy)) return false;
        if (m instanceof AbstractGolem) return false;
        if (Blight.inert(m) || Blight.get(m) != null) return false; // the Blight's, or not really a creature
        return !spared(m);
    }

    /** Pets, mounts, anything ridden or on a lead: spared, as from the Blight. */
    static boolean spared(Mob m) {
        if (m instanceof OwnableEntity o && o.getOwnerUUID() != null) return true;
        if (m instanceof AbstractHorse h && h.isTamed()) return true;
        if (m.isVehicle() || m.isLeashed()) return true;
        return m.getVehicle() instanceof Player;
    }

    /** Whether a Bloom city holds this spot now (the Bloom only takes creatures inside one). */
    static boolean inBloomCity(ServerLevel level, Mob m) {
        return CityOutbreak.present(level.getServer()) && CitySpawns.inCity(level, m.blockPosition());
    }

    /** Bitten by one of the Bloom's own. */
    public static void bitten(Mob m) {
        if (m.level() instanceof ServerLevel level && takeable(m) && inBloomCity(level, m)) startTurning(level, m);
    }

    /** Admin and tests: starts turning it wherever it is (it still dies off outside a city once turned). */
    public static void force(ServerLevel level, Mob m) {
        if (takeable(m)) startTurning(level, m);
    }

    /** A second in a spore cloud of {@code strength}. */
    static void breathed(Mob m, float strength) {
        if (!(m.level() instanceof ServerLevel level) || !takeable(m) || !inBloomCity(level, m)) return;
        var data = m.getPersistentData().getCompound(DATA);
        float had = data.getFloat("Spores") + strength;
        if (had < SPORES_TO_TURN) {
            data.putFloat("Spores", had);
            m.getPersistentData().put(DATA, data);
            return;
        }
        startTurning(level, m);
    }

    static void startTurning(ServerLevel level, Mob m) {
        var data = new net.minecraft.nbt.CompoundTag();
        data.putLong("TurnAt", level.getGameTime() + STAGGER);
        m.getPersistentData().put(DATA, data);
        m.addTag(TURNING);
        m.setTarget(null);
        m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, STAGGER + 10, 3, false, false));
        level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.SHROOMLIGHT_PLACE, m.getSoundSource(), 0.8f, 0.6f);
        sync(m);
    }

    static void turn(ServerLevel level, Mob m) {
        m.removeTag(TURNING);
        m.addTag(TURNED);
        var data = new net.minecraft.nbt.CompoundTag();
        data.putLong("Since", level.getGameTime());
        m.getPersistentData().put(DATA, data);
        m.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        m.setPersistenceRequired();
        senses(m);
        goals(m);
        level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.SCULK_CATALYST_BLOOM, m.getSoundSource(), 1f, 0.7f);
        level.sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, m.getX(), m.getY() + m.getBbHeight() * 0.7, m.getZ(), 16, 0.3, 0.3, 0.3, 0.01);
        sync(m);
    }

    /** The Bloomed's senses: it hears and finds farther, and moves a touch faster. */
    static void senses(Mob m) {
        AttributeInstance follow = m.getAttribute(Attributes.FOLLOW_RANGE);
        if (follow != null && follow.getModifier(FOLLOW) == null && follow.getBaseValue() < 32) {
            follow.addPermanentModifier(new AttributeModifier(FOLLOW, "Bloom senses", 32 - follow.getBaseValue(), AttributeModifier.Operation.ADDITION));
        }
        AttributeInstance speed = m.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(SPEED) == null) {
            speed.addPermanentModifier(new AttributeModifier(SPEED, "Bloom gait", 0.1, AttributeModifier.Operation.MULTIPLY_BASE));
        }
    }

    /** Hunting goals (goals aren't saved, so put on again whenever it joins a level). */
    static void goals(Mob m) {
        m.targetSelector.removeAllGoals(g -> g instanceof Hunt);
        m.goalSelector.removeAllGoals(g -> g instanceof Bite);
        m.targetSelector.addGoal(1, new Hunt(m));
        boolean fights = m.getAttribute(Attributes.ATTACK_DAMAGE) != null
                && m.goalSelector.getAvailableGoals().stream().anyMatch(w -> w.getGoal() instanceof MeleeAttackGoal);
        if (!fights && !(m instanceof net.minecraft.world.entity.monster.RangedAttackMob)) m.goalSelector.addGoal(0, new Bite(m));
    }

    static void sync(Mob m) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> m), new BloomStatePacket(m.getId(), state(m)));
    }

    // ------------------------------------------------------------------------------------------ events

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob m)) return;
        if (turned(m)) goals(m);
    }

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob m) || !(m.level() instanceof ServerLevel level)) return;
        boolean turning = turning(m), turned = !turning && turned(m);
        if (!turning && !turned) return;
        long now = level.getGameTime();
        var data = m.getPersistentData().getCompound(DATA);
        if (turning) {
            if (now % 5 == 0) {
                // The stagger: it shakes and sheds.
                m.setYRot(m.getYRot() + (m.getRandom().nextFloat() - 0.5f) * 40);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MUSHROOM_STEM.defaultBlockState()),
                        m.getX(), m.getY() + m.getBbHeight() * 0.6, m.getZ(), 3, m.getBbWidth() * 0.3, 0.2, m.getBbWidth() * 0.3, 0.05);
            }
            if (now >= data.getLong("TurnAt")) turn(level, m);
            return;
        }
        if ((now + m.getId()) % 20 != 0) return;
        if (m.getTarget() != null && m.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
            m.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, m.getTarget());
        }
        // Outside a city it dies off within a minute.
        if (!CitySpawns.inCity(level, m.blockPosition())) {
            long out = data.contains("Out") ? data.getLong("Out") : now;
            if (!data.contains("Out")) {
                data.putLong("Out", now);
                m.getPersistentData().put(DATA, data);
            }
            if (now - out >= OUTSIDE_DIES + Math.floorMod(m.getUUID().getLeastSignificantBits(), OUTSIDE_DIES)) {
                level.sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, m.getX(), m.getY() + m.getBbHeight() * 0.5, m.getZ(), 20, 0.3, 0.3, 0.3, 0.01);
                m.kill();
            }
            return;
        }
        if (data.contains("Out")) {
            data.remove("Out");
            m.getPersistentData().put(DATA, data);
        }
        absorb(level, m, data, now);
    }

    /** Left alone in a city: it sinks into the city's count (the horde draws it back out as one of the crowd). */
    static void absorb(ServerLevel level, Mob m, net.minecraft.nbt.CompoundTag data, long now) {
        HordeService.Instance horde = HordeService.get(level);
        if (horde == null || !CityOutbreak.active(level.getServer())) return;
        long key = CityField.keyAt(m.getX(), m.getZ());
        if (!horde.city().isCity(key)) return;
        boolean near = level.getNearestPlayer(m.getX(), m.getY(), m.getZ(), ABSORB_RANGE, false) != null;
        if (near) {
            if (data.contains("Alone")) {
                data.remove("Alone");
                m.getPersistentData().put(DATA, data);
            }
            return;
        }
        if (!data.contains("Alone")) {
            data.putLong("Alone", now);
            m.getPersistentData().put(DATA, data);
            return;
        }
        if (now - data.getLong("Alone") < ABSORB_AFTER) return;
        horde.city().add(key, 1);
        m.discard();
    }

    /** The Bloom's own never turn on each other, nor on Facsimiles. */
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity next = event.getNewTarget();
        if (next == null || event.getEntity().level().isClientSide()) return;
        if (!BloomKin.kin(event.getEntity()) && !(event.getEntity() instanceof Mob m && turning(m))) return;
        if (BloomKin.spares(next)) event.setCanceled(true);
    }

    // ------------------------------------------------------------------------------------------ goals

    /** Finds the nearest player it can sense (not in creative or spectator); with none, a creature it can still turn. */
    static final class Hunt extends TargetGoal {
        private LivingEntity found;

        Hunt(Mob mob) {
            super(mob, false);
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (mob.getTarget() != null || mob.getRandom().nextInt(reducedTickDelay(10)) != 0) return false;
            found = mob.level().getNearestPlayer(TargetingConditions.forCombat().range(getFollowDistance()), mob);
            if (found == null && mob.level() instanceof ServerLevel level && mob.getRandom().nextInt(4) == 0 && inBloomCity(level, mob)) {
                // No one to hunt: it goes for a creature the Bloom can still take, and so the Bloom spreads.
                found = level.getNearestEntity(level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(SPREAD_RANGE, 4, SPREAD_RANGE),
                        m -> m != mob && takeable(m)), TargetingConditions.forCombat().range(SPREAD_RANGE), mob, mob.getX(), mob.getEyeY(), mob.getZ());
            }
            return found != null;
        }

        @Override
        public void start() {
            mob.setTarget(found);
            targetMob = mob.getTarget();
            super.start();
        }
    }

    /** A creature with no attack of its own goes at its prey and bites. */
    static final class Bite extends Goal {
        private final Mob mob;
        private int cooldown, repath;

        Bite(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = mob.getTarget();
            return t != null && t.isAlive();
        }

        @Override
        public void start() {
            repath = 0;
        }

        @Override
        public void stop() {
            mob.getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity t = mob.getTarget();
            if (t == null) return;
            mob.getLookControl().setLookAt(t, 30, 30);
            if (--repath <= 0) {
                repath = 4 + mob.getRandom().nextInt(6);
                mob.getNavigation().moveTo(t, 1.3);
            }
            if (cooldown > 0) cooldown--;
            double reach = mob.getBbWidth() * 2 * mob.getBbWidth() * 2 + t.getBbWidth();
            if (cooldown <= 0 && mob.distanceToSqr(t) <= Math.max(reach, 2.5) && mob.hasLineOfSight(t)) {
                cooldown = adjustedTickDelay(20);
                mob.swing(InteractionHand.MAIN_HAND);
                float dmg = mob.getAttribute(Attributes.ATTACK_DAMAGE) != null
                        ? (float) mob.getAttributeValue(Attributes.ATTACK_DAMAGE)
                        : 2 + mob.getBbWidth() * 2;
                t.hurt(mob.damageSources().mobAttack(mob), dmg);
            }
        }
    }
}
