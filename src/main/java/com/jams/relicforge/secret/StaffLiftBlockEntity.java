package com.jams.relicforge.secret;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Nothing but a marker: the Backrooms' rebuilds and in-sight shifts leave blocks with block entities alone. */
public class StaffLiftBlockEntity extends BlockEntity {
    public StaffLiftBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.STAFF_LIFT.get(), pos, state);
    }
}
