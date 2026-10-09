package com.jams.relicforge.blight.block;

import com.jams.relicforge.blight.BlightBrewEffects;
import com.jams.relicforge.blight.HiveMind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Burning Blight resin (part 2): a Gut's floor, and the walls you cut through to get past one. It drags at your feet
 * and burns whatever isn't the Blight (Blightward keeps it off you).
 */
public class BlightResinBlock extends Block {
    public BlightResinBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity e) {
        if (!level.isClientSide && e instanceof LivingEntity l && !HiveMind.kin(l) && BlightBrewEffects.ward(l) < 0
                && !l.fireImmune() && level.getGameTime() % 20 == 0) {
            l.hurt(level.damageSources().hotFloor(), 1.5f);
            l.setSecondsOnFire(2);
        }
        super.stepOn(level, pos, state, e);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(6) == 0 && level.getBlockState(pos.above()).isAir()) {
            level.addParticle(random.nextBoolean() ? ParticleTypes.SMOKE : ParticleTypes.SMALL_FLAME, pos.getX() + random.nextDouble(),
                    pos.getY() + 1.02, pos.getZ() + random.nextDouble(), 0, 0.02, 0);
        }
    }
}
