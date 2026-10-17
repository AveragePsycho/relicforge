package com.jams.relicforge.archivist.fight;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * A field station's heart and its nodes (Act 1). The heart can't be broken while it is {@link #SEALED}, which it stays
 * until all four nodes on the station's legs are broken ({@link FieldStations}); a node breaks like hard stone.
 * Nothing drops from either; the station's death pays out.
 */
public class StationBlock extends Block {
    public static final BooleanProperty SEALED = BooleanProperty.create("sealed");
    private final boolean heart;

    public StationBlock(Properties properties, boolean heart) {
        super(properties);
        this.heart = heart;
        registerDefaultState(stateDefinition.any().setValue(SEALED, heart));
    }

    public boolean heart() {
        return heart;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SEALED);
    }

    @Override
    @SuppressWarnings("deprecation")
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (state.getValue(SEALED)) return 0;
        return super.getDestroyProgress(state, player, level, pos);
    }
}
