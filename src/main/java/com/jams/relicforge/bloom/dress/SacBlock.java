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
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A spore sac, hanging from a ceiling or sitting on a hospital floor. Touch it, hit it or shoot it and it bursts: a spore
 * cloud that hangs a few seconds and gives Bloom to whoever breathes it, and a wet pop the Bloom hears 24 blocks off
 * (G2 A).
 */
public class SacBlock extends GrowthBlock {
    public static final BooleanProperty HANGING = BooleanProperty.create("hanging");
    static final double CLOUD_RADIUS = 3.0;
    static final int CLOUD_SECONDS = 6;
    private static final VoxelShape HUNG = Block.box(1, 1, 1, 15, 16, 15), SAT = Block.box(1, 0, 1, 15, 12, 15);

    public SacBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ASHEN, false).setValue(HANGING, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HANGING);
    }

    @Override
    protected Direction support(BlockState state) {
        return state.getValue(HANGING) ? Direction.UP : Direction.DOWN;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(HANGING) ? HUNG : SAT;
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity e) {
        if (!(level instanceof ServerLevel sl) || !disturbs(e)) return;
        if (!getShape(state, level, pos, CollisionContext.empty()).bounds().move(pos).inflate(0.08).intersects(e.getBoundingBox())) return;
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

    /** Bursts the sac at {@code pos}: gone, a cloud, a pop. */
    public static void burst(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(level.getBlockState(pos).getBlock() instanceof SacBlock)) return;
        level.removeBlock(pos, false);
        cloud(level, pos, state);
    }

    static void cloud(ServerLevel level, BlockPos pos, BlockState state) {
        boolean ashen = state.getValue(ASHEN);
        level.playSound(null, pos, BloomSounds.SAC_BURST.get(), SoundSource.BLOCKS, 1.0f, 0.9f + level.random.nextFloat() * 0.2f);
        SporeClouds.add(level, Vec3.atCenterOf(pos), CLOUD_RADIUS, 0.8f, CLOUD_SECONDS, ashen);
        BloomNoise.make(level, pos, 24, 0.5f);
    }
}
