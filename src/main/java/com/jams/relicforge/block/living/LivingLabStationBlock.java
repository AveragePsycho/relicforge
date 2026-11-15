package com.jams.relicforge.block.living;

import com.jams.relicforge.block.LabStation;
import com.jams.relicforge.block.LabStationBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Plan 01 phase B: a lab station that moves or drips on its own (the Mortar's pestle, the Alembic's drop). */
public class LivingLabStationBlock extends LabStationBlock implements EntityBlock, LivingBlock {
    public LivingLabStationBlock(LabStation station, Properties properties, double[][] boxes) {
        super(station, properties, boxes);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LivingBlockEntity(pos, state);
    }
}
