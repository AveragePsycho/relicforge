package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * A Ward pylon's core (rf214; part 4 step 4): a lit drum in a pylon of ribbed pillars on the Apex's apron. While two
 * neighbouring cores stand, a beam runs between them (its block entity's renderer) and a shield membrane stands under
 * it; while any stands, the Heart can't be struck. Break the cores to bring the Ward down; the Hive's Menders grow them
 * back.
 */
public class BlightWardBlock extends BlightLitBlock implements EntityBlock {
    public BlightWardBlock(Properties properties) {
        super(properties);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BlightWardBlockEntity(pos, state);
    }
}
