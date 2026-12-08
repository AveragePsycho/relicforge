package com.simibubi.create.content.kinetics.base;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Stand-in for the offline compile check only (see README.md): the parts of Create's KineticBlockEntity Relicforge uses. */
public class KineticBlockEntity extends BlockEntity implements com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation {
    protected float speed, capacity, stress, lastStressApplied, lastCapacityProvided;

    public KineticBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public void initialize() {}

    public void sendData() {}

    @Override
    public boolean addToGoggleTooltip(java.util.List<net.minecraft.network.chat.Component> tooltip, boolean isPlayerSneaking) {
        return false;
    }

    public void tick() {}

    protected void write(CompoundTag compound, boolean clientPacket) {}

    protected void read(CompoundTag compound, boolean clientPacket) {}

    public float calculateStressApplied() {
        return 0;
    }

    public float calculateAddedStressCapacity() {
        return 0;
    }

    public float getGeneratedSpeed() {
        return 0;
    }

    public float getSpeed() {
        return speed;
    }

    public float getTheoreticalSpeed() {
        return speed;
    }

    public boolean hasSource() {
        return false;
    }

    public boolean isOverStressed() {
        return false;
    }

    public static float convertToDirection(float axisSpeed, Direction d) {
        return d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? axisSpeed : -axisSpeed;
    }
}
