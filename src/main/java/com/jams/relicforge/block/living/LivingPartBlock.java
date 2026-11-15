package com.jams.relicforge.block.living;

import com.jams.relicforge.block.forge.StationPartBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Plan 01 (living blocks): a station part with a moving piece (the Kiln Bellows' board, the Grinding Wheel, the Water
 * Wheel). Written by tools/gen_station_parts.py for parts it marks as moving; the block model leaves the piece out and
 * {@link LivingBlockEntity}'s renderer draws it.
 */
public class LivingPartBlock extends StationPartBlock implements EntityBlock, LivingBlock {
    public LivingPartBlock(Properties properties, double[][] boxes, String part) {
        super(properties, boxes, part);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LivingBlockEntity(pos, state);
    }
}
