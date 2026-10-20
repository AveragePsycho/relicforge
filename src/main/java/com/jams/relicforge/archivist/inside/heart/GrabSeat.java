package com.jams.relicforge.archivist.inside.heart;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * An unseen seat in the Fallen's huge hand (H4 again: it grabs whoever it catches): the grabbed player rides it, and on
 * both sides it sits at the Heart's grip point every tick ({@link TheHeart#grip}), so the held player is drawn in its
 * hand. Sneaking won't get them out ({@link HeartEvents}): each fresh sneak is a press toward breaking free. Gone the
 * moment its Heart lets go, or it has no rider.
 */
public class GrabSeat extends Entity {
    private static final EntityDataAccessor<Integer> HOLDER = SynchedEntityData.defineId(GrabSeat.class, EntityDataSerializers.INT);

    /** Being let go: its rider may get off. */
    boolean releasing;

    public GrabSeat(EntityType<? extends GrabSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvisible(true);
    }

    GrabSeat on(TheHeart heart) {
        entityData.set(HOLDER, heart.getId());
        Vec3 g = heart.grip();
        moveTo(g.x, g.y, g.z, heart.getYRot(), 0);
        return this;
    }

    /** The Heart holding it, if it's still here. */
    @Nullable
    public TheHeart holder() {
        return level().getEntity(entityData.get(HOLDER)) instanceof TheHeart h ? h : null;
    }

    @Override
    public void tick() {
        super.tick();
        TheHeart h = holder();
        if (h != null) {
            Vec3 g = h.grip();
            setPos(g.x, g.y, g.z);
            setDeltaMovement(Vec3.ZERO);
        }
        if (level().isClientSide) return;
        if (h == null || !h.isAlive() || h.heldSeat() != this || (tickCount > 5 && getPassengers().isEmpty())) {
            releasing = true;
            ejectPassengers();
            discard();
        }
    }

    /** On the client it goes by the Heart's hand, not the server's updates (which come a tick late). */
    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        if (holder() != null) return;
        super.lerpTo(x, y, z, yaw, pitch, steps, teleport);
    }

    @Override
    protected boolean canAddPassenger(Entity e) {
        return getPassengers().isEmpty() && e instanceof Player;
    }

    /** The rider's middle at the grip: a player's feet ride 0.35 under the seat's offset, their middle 0.9 over their feet. */
    @Override
    public double getPassengersRidingOffset() {
        return -0.55;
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
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(HOLDER, -1);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {}
}
