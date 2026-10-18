package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * A seat on a giant's shoulder (the Return reworked, Jams R5A: the carry): unseen, it follows its Ascended player every
 * tick at the left or right shoulder, and a player at their own size rides it ({@link Carry}). Gone the moment its
 * rider gets off, or its giant comes down.
 */
public class ShoulderSeat extends Entity {
    @Nullable
    UUID giant;
    int side;

    public ShoulderSeat(EntityType<? extends ShoulderSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvisible(true);
    }

    ShoulderSeat on(ServerPlayer g, int side) {
        this.giant = g.getUUID();
        this.side = side;
        Vec3 at = at(g, side);
        moveTo(at.x, at.y, at.z, g.getYRot(), 0);
        return this;
    }

    /** Where the seat on {@code side} (0 left, 1 right) of giant {@code g} is. */
    static Vec3 at(ServerPlayer g, int side) {
        double yaw = Math.toRadians(g.yBodyRot);
        double across = side == 0 ? -2.6 : 2.6;
        // across the shoulders, square to the way the body faces
        double x = g.getX() + Math.cos(yaw) * across, z = g.getZ() + Math.sin(yaw) * across;
        return new Vec3(x, g.getY() + ReturnRules.EYE - 7, z);
    }

    @Nullable
    ServerPlayer giant() {
        return giant == null || level().getServer() == null ? null : level().getServer().getPlayerList().getPlayer(giant);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        ServerPlayer g = giant();
        if (g == null || !Ascension.ascended(g) || g.level() != level() || (tickCount > 5 && getPassengers().isEmpty())) {
            ejectPassengers();
            discard();
            return;
        }
        Vec3 at = at(g, side);
        if (at.distanceToSqr(position()) > 64) teleportTo(at.x, at.y, at.z);
        else moveTo(at.x, at.y, at.z, g.getYRot(), 0);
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
    protected void defineSynchedData() {}

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {}
}
