package com.jams.relicforge.block.living;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Plan 01 (living blocks): the block entity of a block whose parts move. It holds nothing, saves nothing and never
 * ticks; it exists so client.living.LivingRenderer can draw the moving parts. The motion itself lives on the client
 * (client.living.ClientLiving), driven by the station moments everyone near already receives.
 */
public class LivingBlockEntity extends BlockEntity {
    public LivingBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.LIVING.get(), pos, state);
    }
}
