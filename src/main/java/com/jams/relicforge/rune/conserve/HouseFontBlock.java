package com.jams.relicforge.rune.conserve;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A House Font (Vault dungeons step 2): Mana without end, found only where the House built. It feeds every House
 * Conservator joined to it by House Conduits; break it, or a conduit on the way, and those orders fall. It can't be
 * crafted, and breaking it gives nothing.
 */
public class HouseFontBlock extends Block {
    public HouseFontBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(2) != 0) return;
        level.addParticle(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 1.6, pos.getZ() + 0.5,
                (random.nextDouble() - 0.5) * 1.6, -1.0, (random.nextDouble() - 0.5) * 1.6);
    }
}
