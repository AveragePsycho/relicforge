package com.jams.relicforge.entity;

import com.jams.relicforge.blight.Tenders;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * A construct (rf211; part 4 step 3; project file blight/blight-works-design.md section 8, Jams's answer 47A): six or
 * more Lancets folded together round an intruder into one Warden-sized body. It is as strong as what went into it, and
 * broken it comes apart into Tenders again (half of them, Lancets, still after whoever broke it).
 */
public class BlightConstruct extends Monster {
    private static final EntityDataAccessor<Byte> PARTS = SynchedEntityData.defineId(BlightConstruct.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> ARMS = SynchedEntityData.defineId(BlightConstruct.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> COLOUR = SynchedEntityData.defineId(BlightConstruct.class, EntityDataSerializers.INT);

    /** Its Hive. */
    public long hive;

    public BlightConstruct(EntityType<? extends BlightConstruct> type, Level level) {
        super(type, level);
        xpReward = 10;
        setPersistenceRequired();
        setMaxUpStep(1.1f);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 48)
                .add(Attributes.MOVEMENT_SPEED, 0.27)
                .add(Attributes.ATTACK_DAMAGE, 6)
                .add(Attributes.ATTACK_KNOCKBACK, 1)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8)
                .add(Attributes.FOLLOW_RANGE, 40);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(PARTS, (byte) 6);
        entityData.define(ARMS, (byte) 6);
        entityData.define(COLOUR, 0x46F0C8);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    /** Sets it up as {@code parts} Tenders of a Hive folded together. */
    public void setup(int parts, int arms, int colour, long hive, int strain) {
        entityData.set(PARTS, (byte) Math.min(48, parts));
        entityData.set(ARMS, (byte) Math.max(3, Math.min(7, arms)));
        entityData.set(COLOUR, colour);
        this.hive = hive;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(8 * parts);
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(4 + parts * 0.5 + strain / 20.0);
        setHealth(getMaxHealth());
    }

    public int parts() {
        return entityData.get(PARTS);
    }

    public int arms() {
        return entityData.get(ARMS);
    }

    public int colour() {
        return entityData.get(COLOUR);
    }

    @Override
    public void die(DamageSource source) {
        if (level() instanceof ServerLevel sl && !isRemoved()) {
            Tenders.shatter(sl, this, source.getEntity() instanceof LivingEntity l ? l : getTarget());
        }
        super.die(source);
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return false;
    }

    @Override
    public boolean causeFallDamage(float distance, float mult, DamageSource source) {
        return false;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.CHAIN_STEP;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.NETHERITE_BLOCK_HIT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.CHAIN_BREAK;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte("Parts", entityData.get(PARTS));
        tag.putByte("Arms", entityData.get(ARMS));
        tag.putInt("Colour", colour());
        tag.putLong("Hive", hive);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(PARTS, tag.contains("Parts") ? tag.getByte("Parts") : 6);
        entityData.set(ARMS, tag.contains("Arms") ? tag.getByte("Arms") : 6);
        entityData.set(COLOUR, tag.getInt("Colour"));
        hive = tag.getLong("Hive");
    }
}
