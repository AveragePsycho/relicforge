package com.jams.relicforge.secret;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A release valve's cell, and how far it has been turned (not saved: it springs back if let go). */
public class ContainmentValveBlockEntity extends BlockEntity {
    int cell = -1;
    int turns;
    long lastTurn;

    public ContainmentValveBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CONTAINMENT_VALVE.get(), pos, state);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("Cell", cell);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        cell = tag.contains("Cell") ? tag.getInt("Cell") : -1;
    }
}
