package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.archivist.inside.InsideCues;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * An Engulfer (a macrophage, I4A): a big slow mass that swallows a player whole. Held inside it, they're slowed to a
 * crawl and digested ({@link InsideRules#DIGEST} a second). Anyone hitting it from outside frees them after
 * {@link InsideRules#FREED_BY}, or they cut their own way out after {@link InsideRules#CUT_OUT_BY} of their own hits.
 * The held player rides it (sneaking won't let them out: {@link CellEvents}). A gold one only fights blighted cells.
 */
public class Engulfer extends Cell {
    /** Its hold, on the shared struggle (core.struggle). */
    static final String STRUGGLE = "engulfer";
    private static final EntityDataAccessor<Boolean> HOLDING = SynchedEntityData.defineId(Engulfer.class, EntityDataSerializers.BOOLEAN);

    /** Damage taken from outside and from the held player since it swallowed them. */
    private float freed, cut;
    /** Ticks until it can swallow again; whether it's letting its passenger go (so the dismount goes through). */
    private int hungry;
    boolean releasing;

    public Engulfer(EntityType<? extends Engulfer> type, Level level) {
        super(type, level);
        xpReward = 12;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 80)
                .add(Attributes.ARMOR, 4)
                .add(Attributes.MOVEMENT_SPEED, 0.17)
                .add(Attributes.ATTACK_DAMAGE, 5)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override
    public CellMix.Kind kind() {
        return CellMix.Kind.ENGULFER;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(HOLDING, false);
    }

    public boolean holding() {
        return entityData.get(HOLDING);
    }

    @Override
    protected boolean posing() {
        return holding();
    }

    @Nullable
    public ServerPlayer held() {
        return getFirstPassenger() instanceof ServerPlayer p ? p : null;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true) {
            @Override
            public boolean canUse() {
                return !isVehicle() && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return !isVehicle() && super.canContinueToUse();
            }

            /** It has to reach its prey with its body, not from a whole width off (vanilla's reach for big mobs). */
            @Override
            protected double getAttackReachSqr(LivingEntity target) {
                double r = getBbWidth() * 0.5 + 1.4 + target.getBbWidth() * 0.5;
                return r * r;
            }
        });
        goalSelector.addGoal(5, new WellGoal(this, 0.8));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.6));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new FoeGoal(this));
    }

    /** Its reach on a player is a swallow (while it's empty and blighted); otherwise a heavy blow. */
    @Override
    public boolean doHurtTarget(Entity target) {
        if (!gold() && hungry <= 0 && !isVehicle() && target instanceof ServerPlayer p && !p.isPassenger() && !p.isCreative()
                && !p.isSpectator() && p.isAlive()) {
            swallow(p);
            return true;
        }
        return super.doHurtTarget(target);
    }

    private void swallow(ServerPlayer p) {
        releasing = false;
        freed = 0;
        cut = 0;
        if (!p.startRiding(this, true)) return;
        entityData.set(HOLDING, true);
        // mash the struggle key to get out (core.struggle); cutting from inside fills the same ring
        com.jams.relicforge.struggle.Struggles.start(p, STRUGGLE, com.jams.relicforge.core.struggle.StruggleRules.ENGULFER, () -> {
            if (held() == p) release();
        });
        setTarget(null);
        getNavigation().stop();
        level().playSound(null, blockPosition(), SoundEvents.SLIME_BLOCK_FALL, SoundSource.HOSTILE, 2.0f, 0.4f);
        level().playSound(null, blockPosition(), ArchivistSounds.STRIKE, SoundSource.HOSTILE, 1.0f, 0.5f);
    }

    /** Lets whoever it holds go, out of its side. */
    void release() {
        ServerPlayer p = held();
        if (p != null) com.jams.relicforge.struggle.Struggles.end(p, STRUGGLE);
        releasing = true;
        ejectPassengers();
        releasing = false;
        entityData.set(HOLDING, false);
        hungry = 100;
        if (p != null) {
            Vec3 away = p.position().subtract(position()).multiply(1, 0, 1);
            if (away.lengthSqr() < 1e-4) away = Vec3.directionFromRotation(0, getYRot());
            away = away.normalize();
            p.teleportTo(getX() + away.x * (getBbWidth() * 0.5 + 0.8), getY() + 0.2, getZ() + away.z * (getBbWidth() * 0.5 + 0.8));
            p.push(away.x * 0.6, 0.35, away.z * 0.6);
            p.hurtMarked = true;
            p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            level().playSound(null, blockPosition(), SoundEvents.SLIME_BLOCK_BREAK, SoundSource.HOSTILE, 2.0f, 0.5f);
        }
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (hungry > 0) hungry--;
        ServerPlayer p = held();
        if (holding() && p == null) {
            entityData.set(HOLDING, false);
            hungry = 60;
        }
        if (p == null) return;
        if (gold() || !p.isAlive() || p.isCreative() || p.isSpectator()) {
            release();
            return;
        }
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 15, 6, false, false, true));
        p.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 15, 1, false, false, true));
        if (tickCount % 20 == 0) {
            p.hurt(damageSources().mobAttack(this), InsideRules.DIGEST);
            if (level() instanceof ServerLevel level)
                InsideCues.engulf(level, p);
        }
    }

    /** Hits from outside free whoever it holds; the held player's own hits cut them out, slower. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hit = super.hurt(source, amount);
        ServerPlayer p = held();
        if (hit && p != null && isAlive()) {
            Entity by = source.getEntity();
            if (by == p) {
                cut += amount;
                com.jams.relicforge.struggle.Struggles.add(p, STRUGGLE,
                        com.jams.relicforge.core.struggle.StruggleRules.ENGULFER * amount / InsideRules.CUT_OUT_BY);
            }
            else if (by instanceof Player || (by instanceof Cell c && c.gold())) freed += amount;
            if (held() == p && (cut >= InsideRules.CUT_OUT_BY || freed >= InsideRules.FREED_BY)) release();
        }
        return hit;
    }

    @Override
    public void die(DamageSource source) {
        if (held() != null) release();
        super.die(source);
    }

    /** Whoever it holds sits low inside the mass. */
    @Override
    public double getPassengersRidingOffset() {
        return 1.0;
    }

    @Override
    protected boolean canAddPassenger(Entity e) {
        return getPassengers().isEmpty() && e instanceof Player;
    }

    /** Its passenger is held, not steering. */
    @Override
    @Nullable
    public LivingEntity getControllingPassenger() {
        return null;
    }

    /** The one inside can hit it from in there (to cut their way out). */
    @Override
    public boolean canRiderInteract() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected float getSoundVolume() {
        return 1.6f;
    }

    @Override
    public float getVoicePitch() {
        return 0.5f;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return ArchivistSounds.INK;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SLIME_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SLIME_DEATH;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Hungry", hungry);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        hungry = t.getInt("Hungry");
    }
}
