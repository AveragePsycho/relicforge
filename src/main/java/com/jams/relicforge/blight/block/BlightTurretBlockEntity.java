package com.jams.relicforge.blight.block;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * A lens turret's block entity (rf214): what it is locked on to, when it started charging, where its aim is held (the
 * last moments before the beam) and where its last beam went. Defences drives it on the server; clients draw it.
 * Nothing of it is saved: a turret starts idle.
 */
public class BlightTurretBlockEntity extends BlockEntity {
    /** The entity it is locked on to (-1: none), and the tick it locked on. */
    public int target = -1;
    public long lockedAt;
    /** Where its aim is held (null while it still tracks), and its last beam: where it ended, and when. */
    public @Nullable Vec3 held, beam;
    public long firedAt = -1000;
    /** Whether it is leading this shot (a Crown sees the target, or the target is marked). */
    public boolean lead;

    public BlightTurretBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BLIGHT_TURRET.get(), pos, state);
    }

    /** The lens's middle. */
    public Vec3 eye() {
        return Vec3.atLowerCornerOf(worldPosition).add(0.5, 0.95, 0.5);
    }

    /** Tells clients what changed. */
    public void sync() {
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        t.putInt("Target", target);
        t.putLong("LockedAt", lockedAt);
        t.putLong("FiredAt", firedAt);
        t.putBoolean("Lead", lead);
        if (held != null) vec(t, "Held", held);
        if (beam != null) vec(t, "Beam", beam);
        return t;
    }

    @Override
    public void handleUpdateTag(CompoundTag t) {
        target = t.getInt("Target");
        lockedAt = t.getLong("LockedAt");
        firedAt = t.getLong("FiredAt");
        lead = t.getBoolean("Lead");
        held = t.contains("HeldX") ? vec(t, "Held") : null;
        beam = t.contains("BeamX") ? vec(t, "Beam") : null;
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection net, ClientboundBlockEntityDataPacket pkt) {
        if (pkt.getTag() != null) handleUpdateTag(pkt.getTag());
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    private static void vec(CompoundTag t, String k, Vec3 v) {
        t.putDouble(k + "X", v.x);
        t.putDouble(k + "Y", v.y);
        t.putDouble(k + "Z", v.z);
    }

    private static Vec3 vec(CompoundTag t, String k) {
        return new Vec3(t.getDouble(k + "X"), t.getDouble(k + "Y"), t.getDouble(k + "Z"));
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(com.jams.relicforge.core.blight.works.Defence.TURRET_RANGE);
    }
}
