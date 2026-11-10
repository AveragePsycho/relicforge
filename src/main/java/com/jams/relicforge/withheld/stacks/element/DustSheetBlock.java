package com.jams.relicforge.withheld.stacks.element;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A dust sheet hung over a gap in a wall (rf797): what a wing's secret joins are hidden behind. It looks like a panel
 * of the wall gone grey; anything walks through it, with a rustle.
 */
public class DustSheetBlock extends Block {
    public DustSheetBlock(Properties p) {
        super(p);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !(entity instanceof LivingEntity) || entity.tickCount % 8 != 0) return;
        if (entity.getDeltaMovement().horizontalDistanceSqr() < 1.0e-4 && entity.xOld == entity.getX() && entity.zOld == entity.getZ()) return;
        level.playSound(null, pos, SoundEvents.WOOL_STEP, SoundSource.BLOCKS, 0.5f, 0.6f);
    }
}
