package com.jams.relicforge.block.forge;

import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * Workshop look pass (Jams 2026-11-07, "automatic corners on kiln ducting"): Kiln Ducts join into runs, and each one
 * shows a bore on every side its run goes: toward another duct, and at a run's end toward the open hollow it serves (the
 * side across from the duct it joins, else any open side). A lone duct is bored through along the way it was placed.
 * workshop.Stations.attached follows a run of ducts from one kiln to the hollow at its other end.
 */
public class KilnDuctBlock extends KilnPartBlock {
    public KilnDuctBlock(Properties properties, double[][] boxes) {
        super(properties, boxes, Role.DUCT);
        BlockState s = defaultBlockState();
        for (BooleanProperty p : PipeBlock.PROPERTY_BY_DIRECTION.values()) s = s.setValue(p, false);
        registerDefaultState(s.setValue(PipeBlock.NORTH, true).setValue(PipeBlock.SOUTH, true).setValue(KilnWall.WALL, KilnWall.SEARED));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PipeBlock.NORTH, PipeBlock.EAST, PipeBlock.SOUTH, PipeBlock.WEST, PipeBlock.UP, PipeBlock.DOWN, KilnWall.WALL);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return joined(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos());
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        return joined(state, level, pos);
    }

    private static boolean isDuct(BlockState s) {
        return s.is(ModBlocks.KILN_DUCT.get());
    }

    /** The state with a bore on each side its run goes. */
    public static BlockState joined(BlockState state, BlockGetter level, BlockPos pos) {
        boolean[] open = new boolean[6];
        int ducts = 0;
        Direction only = null;
        for (Direction d : Direction.values()) {
            if (isDuct(level.getBlockState(pos.relative(d)))) {
                open[d.ordinal()] = true;
                ducts++;
                only = d;
            }
        }
        if (ducts == 0) {
            Direction f = state.getValue(FACING);
            open[f.ordinal()] = open[f.getOpposite().ordinal()] = true;
        } else if (ducts == 1) {
            // The run's end: bored toward the hollow, straight on if that's open, else the first open side.
            Direction end = null;
            if (level.getBlockState(pos.relative(only.getOpposite())).isAir()) end = only.getOpposite();
            else for (Direction d : Direction.values()) {
                if (d != only && level.getBlockState(pos.relative(d)).isAir()) {
                    end = d;
                    break;
                }
            }
            if (end != null) open[end.ordinal()] = true;
        }
        for (Direction d : Direction.values()) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), open[d.ordinal()]);
        // Workshop review (2026-11-13): its brick takes the look of the wall stone round it.
        return state.setValue(KilnWall.WALL, KilnWall.around(level, pos));
    }
}
