package com.jams.relicforge.backrooms;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * A step of one of the Mall's dead escalators (the polish pass): stairs with grooved treads, a steel skirt and a glass
 * balustrade with its black handrail along one side. {@link #FAR}: the balustrade is on the step's right, seen going up
 * (else its left); the layout puts each lane's on the flight's outside.
 */
public class EscalatorBlock extends StairBlock {
    public static final BooleanProperty FAR = BooleanProperty.create("far");

    public EscalatorBlock(java.util.function.Supplier<BlockState> base, Properties properties) {
        super(base, properties);
        registerDefaultState(defaultBlockState().setValue(FAR, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FAR);
    }
}
