package com.jams.relicforge.bloom.dress;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Strand curtains hanging from a ceiling (doorways; metro and sewer ceilings). Pushing through slows you a little and the
 * strands rustle: a sound, and a noise the Bloom hears 12 blocks off (G1 A). The Bloom's own pass through quietly.
 */
public class CurtainBlock extends GrowthBlock {
    /** How much of its speed a body keeps each tick it pushes through. */
    static final Vec3 DRAG = new Vec3(0.7, 0.85, 0.7);
    static final int RUSTLE_EVERY = 16;
    private static final String LAST = "relicforge_curtain_rustle";

    public CurtainBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ASHEN, false).setValue(TIER, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(TIER);
    }

    @Override
    protected Direction support(BlockState state) {
        return Direction.UP;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Block.box(0, 2, 4, 16, 16, 12);
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity e) {
        if (!disturbs(e)) return;
        e.makeStuckInBlock(state, DRAG);
        if (!(level instanceof ServerLevel sl)) return;
        if (e.getDeltaMovement().horizontalDistanceSqr() < 1.0e-4 && !(e instanceof ServerPlayer)) return;
        long now = level.getGameTime();
        long last = e.getPersistentData().getLong(LAST);
        if (now - last < RUSTLE_EVERY) return;
        e.getPersistentData().putLong(LAST, now);
        level.playSound(null, pos, BloomSounds.CURTAIN_RUSTLE.get(), SoundSource.BLOCKS, 0.8f, 0.9f + level.random.nextFloat() * 0.2f);
        BloomNoise.make(sl, pos, 12, 0.25f);
    }
}
