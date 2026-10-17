package com.jams.relicforge.archivist.fight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A piece of the broken dome falling burning onto the Grounds (Act 1): a shard of screen or a lump of the concrete
 * band, tumbling, trailing fire and smoke, cratering where it lands ({@link Debris#impact}). Drawn by
 * {@code client.archivist.fight.ShardRenderer}. Not saved: a shard in flight at a restart is just gone.
 */
public class FallingShard extends Entity {
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(FallingShard.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(FallingShard.class, EntityDataSerializers.FLOAT);
    public static final int SCREEN = 0, CONCRETE = 1;

    public FallingShard(EntityType<? extends FallingShard> type, Level level) {
        super(type, level);
    }

    public void setup(int kind, float size, Vec3 motion) {
        entityData.set(KIND, kind);
        entityData.set(SIZE, size);
        setDeltaMovement(motion);
    }

    public int kind() {
        return entityData.get(KIND);
    }

    public float size() {
        return entityData.get(SIZE);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(KIND, SCREEN);
        entityData.define(SIZE, 1.5f);
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 v = getDeltaMovement();
        setDeltaMovement(v.x * 0.995, Math.max(-3.2, v.y - 0.06), v.z * 0.995);
        if (level().isClientSide) {
            for (int i = 0; i < 3; i++) {
                level().addParticle(i == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.FLAME,
                        getX() + (random.nextDouble() - 0.5) * size(), getY() + (random.nextDouble() - 0.5) * size(),
                        getZ() + (random.nextDouble() - 0.5) * size(), 0, 0.02, 0);
            }
            move(MoverType.SELF, getDeltaMovement());
            return;
        }
        move(MoverType.SELF, getDeltaMovement());
        if (onGround() || horizontalCollision || verticalCollision || isInWater()) {
            Debris.impact((ServerLevel) level(), BlockPos.containing(position()), Math.max(2, Math.round(size() * 1.6f)), kind());
            discard();
            return;
        }
        if (getY() < level().getMinBuildHeight() - 32 || tickCount > 1200) discard();
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 512 * 512;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
