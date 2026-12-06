package com.simibubi.create.content.processing.basin;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fluids.FluidStack;

import java.util.List;

/** Stand-in for the offline compile check only (see README.md): the parts of Create's basin Relicforge calls. */
public abstract class BasinBlockEntity extends BlockEntity {
    protected BasinBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public static BlazeBurnerBlock.HeatLevel getHeatLevelOf(BlockState state) {
        return BlazeBurnerBlock.HeatLevel.NONE;
    }

    public abstract boolean acceptOutputs(List<ItemStack> outputItems, List<FluidStack> outputFluids, boolean simulate);
}
