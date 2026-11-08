package com.jams.relicforge.block.forge;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * rf771 (liquids step 3, L2 A): the Kiln Tank, a fuel store in the kiln's wall. Each one lets the kiln hold more fuel, and
 * only a kiln with one takes lava. Its window shows its share of the kiln's fuel ({@link #FILL}, 0 to 4) and whether it's
 * lava ({@link #LAVA}); workshop.Kilns sets them as the fire burns.
 */
public class KilnTankBlock extends KilnPartBlock implements net.minecraft.world.level.block.EntityBlock {
    public static final IntegerProperty FILL = IntegerProperty.create("fill", 0, 4);
    public static final BooleanProperty LAVA = BooleanProperty.create("lava");

    public KilnTankBlock(Properties properties, double[][] boxes) {
        super(properties, boxes, Role.TANK);
        registerDefaultState(defaultBlockState().setValue(FILL, 0).setValue(LAVA, false));
    }

    /** rf779d: its fuel is drawn by client.workshop.KilnTankRenderer, one column across joined tanks. */
    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(net.minecraft.core.BlockPos pos, BlockState state) {
        return new KilnTankBlockEntity(pos, state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FILL, LAVA);
    }
}
