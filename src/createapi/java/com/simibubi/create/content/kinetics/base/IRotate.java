package com.simibubi.create.content.kinetics.base;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

/** Stand-in for the offline compile check only (see README.md): the parts of Create's IRotate Relicforge calls. */
public interface IRotate {
    boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face);

    Direction.Axis getRotationAxis(BlockState state);
}
