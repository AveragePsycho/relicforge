package com.jams.relicforge.backrooms;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A green banker's lamp standing on a library reading table (rf158), or a fringed lamp on a hotel nightstand (rf161, sunk
 * to the nightstand's top in rf165). Flickers like the rest; you reach past it.
 */
public class TableLampBlock extends FluorescentPanelBlock {
    private final VoxelShape shape;

    public TableLampBlock(Properties properties) {
        this(properties, 0);
    }

    /** @param sink how far (pixels) the lamp stands down into the block below (a nightstand lower than a full block). */
    public TableLampBlock(Properties properties, double sink) {
        super(properties, 11);
        shape = Block.box(4, -sink, 4, 12, 12 - sink, 12);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }
}
