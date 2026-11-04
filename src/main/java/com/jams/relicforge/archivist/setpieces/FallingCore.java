package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.archivist.fight.Debris;
import com.jams.relicforge.archivist.fight.Ground;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * A piece of taken ground coming back down (the Falling Sky): a lump of earth and stone with its grass still on, falling
 * slowly out of the ring round the Archivist. Someone Ascended can catch it ({@link #catchBy}), carry it, and throw it
 * ({@link #throwFrom}) into a pinned blighted limb; left alone it craters where it lands, the damage written down for
 * the Godbox ({@link Debris#impact}). Drawn by {@code client.archivist.setpieces.FallingCoreRenderer}. Not saved: a
 * piece in the air at a restart is just gone, and another falls.
 */
public class FallingCore extends Entity {
    private static final EntityDataAccessor<Integer> SEED = SynchedEntityData.defineId(FallingCore.class, EntityDataSerializers.INT);
    /** The entity id of whoever is carrying it, or -1. */
    private static final EntityDataAccessor<Integer> HOLDER = SynchedEntityData.defineId(FallingCore.class, EntityDataSerializers.INT);
    @Nullable
    private UUID thrower;
    private int thrownAt = -1;

    public FallingCore(EntityType<? extends FallingCore> type, Level level) {
        super(type, level);
        noPhysics = false;
    }

    public FallingCore setup(int seed) {
        entityData.set(SEED, seed);
        setDeltaMovement(0, -ReturnRules.METEOR_FALL, 0);
        return this;
    }

    public int seed() {
        return entityData.get(SEED);
    }

    public int holder() {
        return entityData.get(HOLDER);
    }

    public boolean thrown() {
        return thrownAt >= 0;
    }

    /** {@code p} catches it out of the air. */
    public void catchBy(ServerPlayer p) {
        entityData.set(HOLDER, p.getId());
        thrownAt = -1;
        level().playSound(null, getX(), getY(), getZ(), ArchivistSounds.PRESS, SoundSource.PLAYERS, 2f, 0.4f);
    }

    /** {@code p} throws it along their look. */
    public void throwFrom(ServerPlayer p) {
        entityData.set(HOLDER, -1);
        thrower = p.getUUID();
        thrownAt = tickCount;
        setDeltaMovement(p.getLookAngle().scale(3.2));
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 3f, 0.4f);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(SEED, 0);
        entityData.define(HOLDER, -1);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (holder() < 0) {
                for (int i = 0; i < 2; i++) level().addParticle(i == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.ASH, getX() + (random.nextDouble() - 0.5) * 3, getY() + random.nextDouble() * 3,
                        getZ() + (random.nextDouble() - 0.5) * 3, 0, 0.05, 0);
            }
            return;
        }
        ServerLevel level = (ServerLevel) level();
        int h = holder();
        if (h >= 0) {
            Entity holder = level.getEntity(h);
            if (!(holder instanceof ServerPlayer p) || !p.isAlive() || !Ascension.ascended(p) || p.level() != level) {
                entityData.set(HOLDER, -1);
                setDeltaMovement(0, -ReturnRules.METEOR_FALL, 0);
                return;
            }
            Vec3 at = p.getEyePosition().add(p.getLookAngle().scale(12)).add(0, -2, 0);
            setPos(at.x, at.y, at.z);
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        Vec3 v = getDeltaMovement();
        if (thrown()) {
            // a straight flight for a couple of seconds, then it drops
            if (tickCount - thrownAt > 40) v = new Vec3(v.x * 0.98, Math.max(-3, v.y - 0.08), v.z * 0.98);
            for (ArchivistPart limb : level.getEntitiesOfClass(ArchivistPart.class, getBoundingBox().inflate(4).expandTowards(v),
                    pt -> pt.kind() == ArchivistPart.LIMB && pt.isAlive())) {
                ServerPlayer by = thrower == null ? null : level.getServer().getPlayerList().getPlayer(thrower);
                FallingSky.limbHit(level, limb, by, position());
                discard();
                return;
            }
        } else {
            v = new Vec3(0, -ReturnRules.METEOR_FALL, 0);
        }
        setDeltaMovement(v);
        move(net.minecraft.world.entity.MoverType.SELF, v);
        if (onGround() || horizontalCollision || verticalCollision || isInWater()) {
            BlockPos at = BlockPos.containing(position());
            int r = ReturnRules.METEOR_CRATER + 8;
            // it bursts to dust over anyone's home or base instead of cratering it
            if (Ground.spare(level, new int[] {at.getX() - r, at.getZ() - r, at.getX() + r, at.getZ() + r}, Ground.homes(level))) {
                Debris.impact(level, at, ReturnRules.METEOR_CRATER, 1);
            } else {
                level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1, getZ(), 2, 1, 1, 1, 0);
            }
            level.playSound(null, getX(), getY(), getZ(), ArchivistSounds.BURST, SoundSource.HOSTILE, 4f, 0.5f);
            discard();
            return;
        }
        if (getY() < level.getMinBuildHeight() - 16 || tickCount > 2400) discard();
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(3);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 768 * 768;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
