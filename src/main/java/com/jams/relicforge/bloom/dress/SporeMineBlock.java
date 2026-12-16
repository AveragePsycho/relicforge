package com.jams.relicforge.bloom.dress;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Trap: a spore mine (thread G v3, Jams V3 A). A low bump you could take for a mould mound; a pale pore ring on top is
 * its only tell. Step on it (sneaking or not) or hit it and it bursts: a big spore cloud (radius 4, 8 s) and a dull thump
 * the Bloom hears 16 blocks off.
 */
public class SporeMineBlock extends GrowthBlock {
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 5, 14);
    static final double CLOUD_RADIUS = 4.0;
    static final int CLOUD_SECONDS = 8;

    public SporeMineBlock(Properties properties) {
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
        if (!SHAPE.bounds().move(pos).intersects(e.getBoundingBox())) return;
        burst(sl, pos, state);
    }

    @Override
    public void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (level instanceof ServerLevel sl) burst(sl, pos, state);
    }

    @Override
    public void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (level instanceof ServerLevel sl) burst(sl, hit.getBlockPos(), state);
    }

    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
        super.onBlockExploded(state, level, pos, explosion);
        if (level instanceof ServerLevel sl) cloud(sl, pos, state);
    }

    static void burst(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(level.getBlockState(pos).getBlock() instanceof SporeMineBlock)) return;
        level.removeBlock(pos, false);
        cloud(level, pos, state);
    }

    static void cloud(ServerLevel level, BlockPos pos, BlockState state) {
        var s = BloomSounds.get("spore_mine");
        if (s != null) level.playSound(null, pos, s, SoundSource.BLOCKS, 1.2f, 0.9f + level.random.nextFloat() * 0.15f);
        SporeClouds.add(level, Vec3.atBottomCenterOf(pos).add(0, 1.0, 0), CLOUD_RADIUS, 1.0f, CLOUD_SECONDS, state.getValue(ASHEN));
        BloomNoise.make(level, pos, 16, 0.4f);
    }
}
