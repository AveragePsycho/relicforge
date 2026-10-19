package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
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

/**
 * A Lancer (a killer T cell, I4A): tall and lean with a lance of chitin forward. It hunts the Marked from right across
 * a district ({@link #noticeRange}) and closes the last stretch in a lunge: a dash straight at them that runs its lance
 * through whatever it reaches.
 */
public class Lancer extends Cell {
    private static final EntityDataAccessor<Boolean> DASHING = SynchedEntityData.defineId(Lancer.class, EntityDataSerializers.BOOLEAN);

    /** The lunge: how far it starts from, how fast, how long, and the wait between. */
    static final double DASH_FROM = 4, DASH_TO = 16, DASH_SPEED = 1.25;
    static final int DASH_TICKS = 12, DASH_EVERY = 70;

    private int dash, cooldown = 40;
    private Vec3 dashDir = Vec3.ZERO;

    public Lancer(EntityType<? extends Lancer> type, Level level) {
        super(type, level);
        xpReward = 6;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 30)
                .add(Attributes.ARMOR, 3)
                .add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.ATTACK_DAMAGE, 6)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.4)
                .add(Attributes.FOLLOW_RANGE, 72);
    }

    @Override
    public CellMix.Kind kind() {
        return CellMix.Kind.LANCER;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DASHING, false);
    }

    public boolean dashing() {
        return entityData.get(DASHING);
    }

    @Override
    protected boolean posing() {
        return dashing();
    }

    @Override
    protected float poseRate() {
        return 0.6f;
    }

    /** The Marked it sees from right across a district; anyone else only near. */
    @Override
    protected double noticeRange(LivingEntity e) {
        return marked(e) ? 64 : 14;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15, true));
        goalSelector.addGoal(5, new WellGoal(this, 0.9));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new FoeGoal(this));
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        LivingEntity t = getTarget();
        if (dash > 0) {
            dash--;
            setDeltaMovement(dashDir.x * DASH_SPEED, getDeltaMovement().y, dashDir.z * DASH_SPEED);
            if (t != null && getBoundingBox().inflate(0.6).intersects(t.getBoundingBox())) {
                swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                if (t.hurt(damageSources().mobAttack(this), (float) getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.5f)) {
                    doEnchantDamageEffects(this, t);
                    setLastHurtMob(t);
                    t.push(dashDir.x * 0.8, 0.3, dashDir.z * 0.8);
                    t.hurtMarked = true;
                    level().playSound(null, blockPosition(), SoundEvents.TRIDENT_HIT, SoundSource.HOSTILE, 1.2f, 0.7f);
                }
                dash = 0;
            }
            if (dash == 0 || horizontalCollision) {
                dash = 0;
                entityData.set(DASHING, false);
                setDeltaMovement(getDeltaMovement().multiply(0.2, 1, 0.2));
            }
            return;
        }
        if (cooldown > 0) cooldown--;
        if (t == null || cooldown > 0 || !onGround()) return;
        double d = distanceTo(t);
        if (d < DASH_FROM || d > DASH_TO || !hasLineOfSight(t)) return;
        // the lunge
        Vec3 to = t.position().subtract(position()).multiply(1, 0, 1);
        if (to.lengthSqr() < 1e-4) return;
        dashDir = to.normalize();
        dash = DASH_TICKS;
        cooldown = DASH_EVERY;
        entityData.set(DASHING, true);
        getNavigation().stop();
        float yaw = (float) (Mth.atan2(dashDir.z, dashDir.x) * Mth.RAD_TO_DEG) - 90f;
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        setDeltaMovement(dashDir.x * DASH_SPEED, 0.12, dashDir.z * DASH_SPEED);
        if (level() instanceof ServerLevel level) level.playSound(null, blockPosition(), SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.HOSTILE, 1.0f, 1.3f);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Cooldown", cooldown);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        cooldown = t.getInt("Cooldown");
    }
}
