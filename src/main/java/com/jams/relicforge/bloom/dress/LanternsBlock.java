package com.jams.relicforge.bloom.dress;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Lantern caps (thread G v3): glowing bulbs hung on threads from a hall's ceiling, light 6. A hit or a shot pops one and
 * puts that patch of hall in the dark; the pop is quiet (noise 8).
 */
public class LanternsBlock extends FacingGrowthBlock {
    public LanternsBlock(Properties properties) {
        super(properties, Direction.UP, Block.box(1, 4, 1, 15, 16, 15), false);
    }

    @Override
    public void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (level instanceof ServerLevel sl) pop(sl, pos);
    }

    @Override
    public void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (level instanceof ServerLevel sl) pop(sl, hit.getBlockPos());
    }

    static void pop(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockState(pos).getBlock() instanceof LanternsBlock)) return;
        level.removeBlock(pos, false);
        var s = BloomSounds.get("lantern_pop");
        if (s != null) level.playSound(null, pos, s, SoundSource.BLOCKS, 0.8f, 0.9f + level.random.nextFloat() * 0.2f);
        BloomNoise.make(level, pos, 8, 0.2f);
    }
}
