package com.jams.relicforge.bloom.dress;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Puffballs on a military floor. Step on one and it pops: a small puff of spores and a dry crack the Bloom hears 12 blocks
 * off (G2 A). A player creeping (sneaking) past steps round them.
 */
public class PuffballBlock extends GrowthBlock {
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 9, 15);

    public PuffballBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ASHEN, false));
    }

    @Override
    protected Direction support(BlockState state) {
        return Direction.DOWN;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity e) {
        if (!(level instanceof ServerLevel sl) || !disturbs(e)) return;
        if (e.isSteppingCarefully()) return;
        if (e.getY() > pos.getY() + 0.6) return;
        pop(sl, pos, state);
    }

    @Override
    public void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (level instanceof ServerLevel sl) pop(sl, pos, state);
    }

    @Override
    public void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (level instanceof ServerLevel sl) pop(sl, hit.getBlockPos(), state);
    }

    public static void pop(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(level.getBlockState(pos).getBlock() instanceof PuffballBlock)) return;
        level.removeBlock(pos, false);
        level.playSound(null, pos, BloomSounds.PUFFBALL_POP.get(), SoundSource.BLOCKS, 0.9f, 0.9f + level.random.nextFloat() * 0.25f);
        SporeClouds.add(level, Vec3.atBottomCenterOf(pos).add(0, 0.6, 0), 1.8, 0.5f, 3, state.getValue(ASHEN));
        BloomNoise.make(level, pos, 12, 0.3f);
    }
}
