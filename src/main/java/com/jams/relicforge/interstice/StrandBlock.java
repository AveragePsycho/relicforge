package com.jams.relicforge.interstice;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * A Strand's blocks (Nether/End expansion 4.1): the bundle, room-coloured fibre with a stepped twist, and the binding
 * wrapped round it every few blocks. They keep no state (rev 3: nothing to tend); the Strand's look of being alive
 * is the client's (sway, thrum, ripples: client.interstice.IntersticeClient). Cut with a pickaxe, they give strand fibre.
 */
public class StrandBlock extends Block {

    // Plan 07 (block feel): turns with a structure or schematic (block.Turn).
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState rotate(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return com.jams.relicforge.block.Turn.rotate(state, rotation);
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState mirror(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return com.jams.relicforge.block.Turn.mirror(state, mirror);
    }
    public static final EnumProperty<Direction.Axis> AXIS = EnumProperty.create("axis", Direction.Axis.class, Direction.Axis.X, Direction.Axis.Z);
    public static final IntegerProperty TWIST = IntegerProperty.create("twist", 0, 3);

    public StrandBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(RoomKind.PROPERTY, RoomKind.LOBBY).setValue(AXIS, Direction.Axis.X));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(RoomKind.PROPERTY, AXIS);
    }

    /** The bundle: its twist steps along it. */
    public static class Bundle extends StrandBlock {
        public Bundle(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(TWIST, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(TWIST);
        }
    }
}
