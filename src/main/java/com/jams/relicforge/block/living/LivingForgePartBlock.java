package com.jams.relicforge.block.living;

import com.jams.relicforge.block.forge.ForgePartBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Plan 01 phase B: a forge body block with a moving piece (the Anvil Bed's face, which drops under a blow). */
public class LivingForgePartBlock extends ForgePartBlock implements EntityBlock, LivingBlock {
    public LivingForgePartBlock(Properties properties, double[][] boxes) {
        super(properties, boxes);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LivingBlockEntity(pos, state);
    }
}
