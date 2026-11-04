package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.Reach;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * An eye of the Witness (Act 2): one of the Archivist's eyes, drifted loose of its wheels to find players out in the dark
 * for it. It hangs off from whoever it watches, swinging in and out, and stares; a stare held to the end
 * ({@link Reach#STARE_TICKS}) marks them, and the Archivist's spikes come down on whoever is marked ({@link Beyond#seen}).
 * Breaking its line of sight or hurting it breaks the stare off. It goes back into the dark after marking twice.
 */
public class WitnessEye extends Monster {
    private static final EntityDataAccessor<Integer> STARE = SynchedEntityData.defineId(WitnessEye.class, EntityDataSerializers.INT);

    private int marks, idle, rest;

    public WitnessEye(EntityType<? extends WitnessEye> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
        xpReward = 8;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 16)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 40);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(STARE, 0);
    }

    /** How far through its stare it is, 0 to 1. */
    public double stare() {
        return entityData.get(STARE) / (double) Reach.STARE_TICKS;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && getY() < BeyondMap.FALL_Y) discard();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level)) return;
        Player t = level.getNearestPlayer(getX(), getY(), getZ(), Reach.EYE_SIGHT + 12, p -> !p.isSpectator() && !((Player) p).isCreative());
        int stare = entityData.get(STARE);
        if (t == null) {
            setDeltaMovement(getDeltaMovement().scale(0.9).add(0, 0.005, 0));
            entityData.set(STARE, Math.max(0, stare - Reach.STARE_DRAIN));
            if (++idle > 600) vanish(level);
            return;
        }
        idle = 0;
        // hang off from them, swinging in and out and drifting round
        Vec3 eye = t.getEyePosition();
        Vec3 away = position().subtract(eye).multiply(1, 0, 1);
        if (away.lengthSqr() < 1e-4) away = new Vec3(1, 0, 0);
        away = away.normalize();
        double c = Math.cos(0.012), s = Math.sin(0.012);
        away = new Vec3(away.x * c - away.z * s, 0, away.x * s + away.z * c);
        double dist = Reach.eyeDistance(tickCount, getId()) + (rest > 0 ? 8 : 0);
        Vec3 want = eye.add(away.scale(dist)).add(0, 2.5 + Math.sin(tickCount * 0.05) * 1.2, 0);
        Vec3 go = want.subtract(position()).scale(0.06);
        if (go.length() > 0.35) go = go.normalize().scale(0.35);
        setDeltaMovement(go);
        // always looking at them
        Vec3 look = eye.subtract(getEyePosition());
        float yaw = (float) (Mth.atan2(look.z, look.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(look.y, look.horizontalDistance()) * Mth.RAD_TO_DEG);
        setYRot(yaw);
        yHeadRot = yaw;
        yBodyRot = yaw;
        setXRot(pitch);
        if (rest > 0) {
            rest--;
            entityData.set(STARE, Math.max(0, stare - Reach.STARE_DRAIN));
            return;
        }
        boolean sees = look.length() < Reach.EYE_SIGHT && hasLineOfSight(t);
        if (!sees) {
            entityData.set(STARE, Math.max(0, stare - Reach.STARE_DRAIN));
            return;
        }
        stare++;
        entityData.set(STARE, stare);
        if (stare == 1) level.playSound(null, getX(), getY(), getZ(), SoundEvents.ELDER_GUARDIAN_AMBIENT, SoundSource.HOSTILE, 1.4f, 0.6f);
        if (stare % 20 == 0) level.playSound(null, getX(), getY(), getZ(), SoundEvents.SCULK_CLICKING, SoundSource.HOSTILE, 1.6f, 0.6f + 0.8f * stare / Reach.STARE_TICKS);
        if (stare >= Reach.STARE_TICKS && t instanceof ServerPlayer p) {
            entityData.set(STARE, 0);
            rest = 160;
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 2.5f, 0.7f);
            Beyond.seen(p, this);
            if (++marks >= 2) vanish(level);
        }
    }

    /** Back into the dark, in a blink. */
    void vanish(ServerLevel level) {
        level.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY() + 0.5, getZ(), 12, 0.4, 0.4, 0.4, 0.04);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1f, 0.5f);
        discard();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        // struck, it flinches shut and loses its hold
        if (hurt && !level().isClientSide) entityData.set(STARE, Math.max(0, entityData.get(STARE) - 40));
        return hurt;
    }

    @Override
    public boolean causeFallDamage(float distance, float mul, DamageSource source) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return ArchivistSounds.INK;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ELDER_GUARDIAN_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return 1.6f;
    }

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Marks", marks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        marks = tag.getInt("Marks");
    }
}
