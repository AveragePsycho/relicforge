package com.jams.relicforge.block.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** rf750: the Casting Forge's level 2 fixture. It draws the kiln (fewer flares) and smokes when a lit Hearth is near. */
public class ChimneyBlock extends ForgePartBlock {
    public ChimneyBlock(Properties properties, double[][] boxes) {
        super(properties, boxes);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!level.getBlockState(pos.above()).isAir()) return;
        if (random.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.3, pos.getY() + 1.05,
                    pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.3, 0, 0.04, 0);
        }
    }
}
