package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * A specimen case (rf217; the Works design section 6): the lower block of a membrane case in the Index's court, with
 * one of everything the Hive has eaten turning slowly inside it, Salvaged and labelled (its block entity), or a
 * player who died in its territory.
 */
public class BlightSpecimenBlock extends BlightMembraneBlock implements EntityBlock {
    public BlightSpecimenBlock(Properties properties) {
        super(properties);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BlightSpecimenBlockEntity(pos, state);
    }
}
