package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.core.archivist.inside.InsideClient;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * An unseen seat on ground the Archivist is taking (I1A: ride the ground it takes): a boarder stood there when its arm
 * closed, and rides up with the core through the tear. On the server it rises along the lifted ground's climb, straight
 * up; on the client it follows the core's own mesh where that is drawn ({@link #follow}), turning and tipping with it,
 * so the rider sees themselves carried on it. Gone once its rider is taken inside ({@link Boarding}).
 */
public class BoardingSeat extends Entity {
    /** The lifted ground's climb, as its mesh draws it ({@code client.archivist.fight.LiftedGround}): blocks risen at age t ticks. */
    public static final float RISE = 560, HEIGHT = 640;

    private static final EntityDataAccessor<Integer> CORE = SynchedEntityData.defineId(BoardingSeat.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> X0 = SynchedEntityData.defineId(BoardingSeat.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> Y0 = SynchedEntityData.defineId(BoardingSeat.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> Z0 = SynchedEntityData.defineId(BoardingSeat.class, EntityDataSerializers.FLOAT);

    /** Where a seat on core {@code core}, which stood at (x, y, z) when the arm closed, is now on the client's lifted mesh; null if it isn't drawn. */
    @FunctionalInterface
    public interface Follow {
        @Nullable
        Vec3 at(int core, double x, double y, double z, float partial);
    }

    /** Set by the client's setup (the lifted ground's mesh lives there). */
    @Nullable
    public static volatile Follow follow;

    /** Let go: the rider may get off (they're being taken inside). */
    boolean releasing;
    /** On the client: where the lifted mesh last carried it, once it has (it never falls back to the server's climb). */
    @Nullable
    private Vec3 carried;

    public BoardingSeat(EntityType<? extends BoardingSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvisible(true);
    }

    BoardingSeat on(int core, double x, double y, double z) {
        entityData.set(CORE, core);
        entityData.set(X0, (float) x);
        entityData.set(Y0, (float) y);
        entityData.set(Z0, (float) z);
        moveTo(x, y, z, 0, 0);
        return this;
    }

    public int core() {
        return entityData.get(CORE);
    }

    /** Where it stood when the arm closed. */
    public Vec3 start() {
        return new Vec3(entityData.get(X0), entityData.get(Y0), entityData.get(Z0));
    }

    /** Blocks risen {@code age} ticks after the arm closed. */
    public static double risen(double age) {
        return HEIGHT * Math.pow(Math.max(0, age) / RISE, 2.4);
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 s = start();
        if (level().isClientSide) {
            Follow f = follow;
            // a tick ahead: the rider is drawn between last tick's place and this one's, so this keeps them on the
            // ground as the mesh draws it now instead of a tick behind it
            Vec3 at = f == null ? null : f.at(core(), s.x, s.y, s.z, 1);
            if (at != null) {
                carried = at;
                setPos(at.x, at.y, at.z);
            } else if (carried != null) {
                // the ground has gone out through the tear: hold here in the white until the server takes them in
                setPos(carried.x, carried.y, carried.z);
                if (InsideClient.white() <= 0) InsideClient.white(180);
            }
            return;
        }
        if (tickCount > 5 && getPassengers().isEmpty()) {
            discard();
            return;
        }
        if (tickCount > com.jams.relicforge.core.archivist.inside.InsideRules.RIDE + 200) {
            releasing = true;
            ejectPassengers();
            discard();
            return;
        }
        setPos(s.x, s.y + risen(tickCount), s.z);
    }

    /** On the client, where the mesh is drawn, the seat goes by it rather than the server's straight climb. */
    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        if (carried != null) return;
        super.lerpTo(x, y, z, yaw, pitch, steps, teleport);
    }

    @Override
    protected boolean canAddPassenger(Entity e) {
        return getPassengers().isEmpty();
    }

    @Override
    public double getPassengersRidingOffset() {
        return 0;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return false;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(CORE, -1);
        entityData.define(X0, 0f);
        entityData.define(Y0, 0f);
        entityData.define(Z0, 0f);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {}
}
