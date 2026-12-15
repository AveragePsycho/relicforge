package com.jams.relicforge.bloom.dress;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Vent stalks in industrial buildings: a two-block chimney of fibre. When someone comes near ({@link StalkVents}) its rim
 * flares and hisses, and a moment later it breathes out a column of spores. Solid: you walk round it.
 */
public class StalkBlock extends GrowthBlock {
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    /** Ticks from the flare to the vent. */
    static final int WARNING = 30;
    private static final VoxelShape LOWER = Block.box(3, 0, 3, 13, 16, 13), UPPER = Block.box(2, 0, 2, 14, 15, 14);

    public StalkBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ASHEN, false).setValue(HALF, DoubleBlockHalf.LOWER));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HALF);
    }

    @Override
    protected Direction support(BlockState state) {
        return Direction.DOWN;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            BlockState below = level.getBlockState(pos.below());
            return below.is(this) && below.getValue(HALF) == DoubleBlockHalf.LOWER;
        }
        return super.canSurvive(state, level, pos);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        boolean lower = state.getValue(HALF) == DoubleBlockHalf.LOWER;
        if (lower && dir == Direction.UP && !(other.is(this) && other.getValue(HALF) == DoubleBlockHalf.UPPER))
            return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, dir, other, level, pos, otherPos);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? LOWER : UPPER;
    }

    /** The rim flares (upper half at {@code top}): a hiss now, the vent {@link #WARNING} ticks on. */
    static void flare(ServerLevel level, BlockPos top, BlockState state) {
        level.blockEvent(top, state.getBlock(), 1, 0);
        level.playSound(null, top, BloomSounds.STALK_FLARE.get(), SoundSource.BLOCKS, 0.9f, 0.95f + level.random.nextFloat() * 0.1f);
        level.scheduleTick(top, state.getBlock(), WARNING);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(HALF) != DoubleBlockHalf.UPPER) return;
        level.blockEvent(pos, this, 2, 0);
        level.playSound(null, pos, BloomSounds.STALK_VENT.get(), SoundSource.BLOCKS, 1.1f, 0.9f + random.nextFloat() * 0.15f);
        SporeClouds.add(level, Vec3.atCenterOf(pos).add(0, 1.2, 0), 3.0, 0.6f, 5, state.getValue(ASHEN));
        BloomNoise.make(level, pos, 12, 0.2f);
    }

    /** Client: 1 = the rim flares (embers or pale motes), 2 = the vent's first puff (the cloud carries on server-side). */
    @Override
    public boolean triggerEvent(BlockState state, Level level, BlockPos pos, int id, int param) {
        if (!level.isClientSide) return true;
        RandomSource r = level.random;
        double x = pos.getX() + 0.5, y = pos.getY() + 0.95, z = pos.getZ() + 0.5;
        if (id == 1) {
            for (int i = 0; i < 10; i++) {
                double a = r.nextDouble() * Math.PI * 2;
                level.addParticle(state.getValue(ASHEN) ? ParticleTypes.SMALL_FLAME : ParticleTypes.SPORE_BLOSSOM_AIR,
                        x + Math.cos(a) * 0.35, y, z + Math.sin(a) * 0.35, 0, 0.02, 0);
            }
        } else if (id == 2) {
            for (int i = 0; i < 24; i++) {
                level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, x + r.nextGaussian() * 0.12, y, z + r.nextGaussian() * 0.12,
                        r.nextGaussian() * 0.01, 0.06 + r.nextDouble() * 0.05, r.nextGaussian() * 0.01);
            }
        }
        return true;
    }
}
