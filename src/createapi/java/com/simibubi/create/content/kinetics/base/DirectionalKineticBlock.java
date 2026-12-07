package com.simibubi.create.content.kinetics.base;

import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

/** Stand-in for the offline compile check only (see README.md). */
public abstract class DirectionalKineticBlock extends KineticBlock {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;

    public DirectionalKineticBlock(Properties properties) {
        super(properties);
    }
}
