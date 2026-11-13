package com.jams.relicforge.block.forge;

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
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * rf771 (liquids step 3, L2 A): the Kiln Tank, a fuel store in the kiln's wall. Each one lets the kiln hold more fuel, and
 * only a kiln with one takes lava. Its window shows its share of the kiln's fuel ({@link #FILL}, 0 to 4) and whether it's
 * lava ({@link #LAVA}); workshop.Kilns sets them as the fire burns. Since 2026-11-08 tanks that share a face join
 * (PipeBlock's six booleans): the frame between them goes (tools/gen_kiln_look.py, multipart) and the contents are drawn as
 * one column across the group.
 */
public class KilnTankBlock extends KilnPartBlock implements net.minecraft.world.level.block.EntityBlock {
    public static final IntegerProperty FILL = IntegerProperty.create("fill", 0, 4);
    public static final BooleanProperty LAVA = BooleanProperty.create("lava");

    public KilnTankBlock(Properties properties, double[][] boxes) {
        super(properties, boxes, Role.TANK);
        BlockState s = defaultBlockState().setValue(FILL, 0).setValue(LAVA, false);
        for (BooleanProperty p : PipeBlock.PROPERTY_BY_DIRECTION.values()) s = s.setValue(p, false);
        registerDefaultState(s);
    }

    /** rf779d: its fuel is drawn by client.workshop.KilnTankRenderer, one column across joined tanks. */
    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(net.minecraft.core.BlockPos pos, BlockState state) {
        return new KilnTankBlockEntity(pos, state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FILL, LAVA, PipeBlock.NORTH, PipeBlock.EAST, PipeBlock.SOUTH, PipeBlock.WEST, PipeBlock.UP, PipeBlock.DOWN);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return joined(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos());
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        return state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(dir), other.getBlock() instanceof KilnTankBlock);
    }

    /** The state joined to every Kiln Tank beside it. */
    public static BlockState joined(BlockState state, BlockGetter level, BlockPos pos) {
        for (Direction d : Direction.values())
            state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), level.getBlockState(pos.relative(d)).getBlock() instanceof KilnTankBlock);
        return state;
    }

    /** Redstone: a comparator reads the kiln's fuel off a tank's gauge (0, 4, 8, 11, 15). */
    @Override
    @SuppressWarnings("deprecation")
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getAnalogOutputSignal(BlockState state, net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        return Math.round(state.getValue(FILL) * 15 / 4f);
    }
}
