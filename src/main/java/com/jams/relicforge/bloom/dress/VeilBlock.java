package com.jams.relicforge.bloom.dress;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A hanging veil (thread G v3): a lace of threads two blocks long from a doorway's or corridor's ceiling. Like the strand
 * curtain, pushing through slows you and it rustles (noise 12); the Bloom's own pass quietly.
 */
public class VeilBlock extends StackedGrowthBlock {
    private static final String LAST = "relicforge_curtain_rustle";

    public VeilBlock(Properties properties) {
        super(properties, true, false, Block.box(0, 0, 4, 16, 16, 12), Block.box(0, 0, 4, 16, 16, 12), Block.box(0, 2, 4, 16, 16, 12));
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity e) {
        if (!disturbs(e)) return;
        e.makeStuckInBlock(state, CurtainBlock.DRAG);
        if (!(level instanceof ServerLevel sl)) return;
        if (e.getDeltaMovement().horizontalDistanceSqr() < 1.0e-4 && !(e instanceof ServerPlayer)) return;
        long now = level.getGameTime();
        if (now - e.getPersistentData().getLong(LAST) < CurtainBlock.RUSTLE_EVERY) return;
        e.getPersistentData().putLong(LAST, now);
        level.playSound(null, pos, BloomSounds.CURTAIN_RUSTLE.get(), SoundSource.BLOCKS, 0.8f, 0.75f + level.random.nextFloat() * 0.2f);
        BloomNoise.make(sl, pos, 12, 0.25f);
    }
}
