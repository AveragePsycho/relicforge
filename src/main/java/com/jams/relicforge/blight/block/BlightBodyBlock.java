package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Plating with a body in it (rf219; the Works design section 6 "Bodies in the machinery"): one of the creatures the
 * Hive ate, fused into the face of the wall, plated over, breathing on the beat. What it is and which way it faces are
 * in its block entity (the same as a specimen case's), set by the Hive (HiveWorks).
 */
public class BlightBodyBlock extends BlightLitBlock implements EntityBlock {
    public BlightBodyBlock(Properties properties) {
        super(properties);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BlightSpecimenBlockEntity(pos, state);
    }
}
