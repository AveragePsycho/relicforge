package com.jams.relicforge.block;

import com.jams.relicforge.dome.WallFace;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * The dome's wall (rf333): unbreakable building, one block with a part for each piece of its face's pattern
 * ({@link WallFace}). Worldgen places it; there is no item.
 */
public class PremisesWallBlock extends Block {
    public static final EnumProperty<WallFace.Part> PART = EnumProperty.create("part", WallFace.Part.class);

    public PremisesWallBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PART, WallFace.Part.CONCRETE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART);
    }

    public BlockState part(WallFace.Part part) {
        return defaultBlockState().setValue(PART, part);
    }
}
