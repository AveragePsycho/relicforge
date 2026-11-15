package com.jams.relicforge.block;

import com.jams.relicforge.core.workshop.DryBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Plan 07 (block feel): the vanilla waterlogging pattern shared by the workshop's part, station and lab blocks, so they
 * sit in water without an air pocket. Blocks that hold fire or their own liquid ({@link DryBlocks}) never take water.
 */
public final class Waterlog {
    private Waterlog() {}

    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    /** True for a block that refuses water (DryBlocks, by id). */
    public static boolean dry(Block block) {
        var id = ForgeRegistries.BLOCKS.getKey(block);
        return id != null && DryBlocks.has(id.getPath());
    }

    /** A placed state, waterlogged if it goes into a water source and may take water. */
    public static BlockState placed(BlockState state, BlockPlaceContext context) {
        if (state == null || !state.hasProperty(WATERLOGGED)) return state;
        boolean water = context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER && !dry(state.getBlock());
        return state.setValue(WATERLOGGED, water);
    }

    public static FluidState fluid(BlockState state) {
        return state.hasProperty(WATERLOGGED) && state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : Fluids.EMPTY.defaultFluidState();
    }

    /** From updateShape: keeps the water flowing round a waterlogged block. */
    public static void tick(BlockState state, LevelAccessor level, BlockPos pos) {
        if (state.hasProperty(WATERLOGGED) && state.getValue(WATERLOGGED))
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
    }
}
