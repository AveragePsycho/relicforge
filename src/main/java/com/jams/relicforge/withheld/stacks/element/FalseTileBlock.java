package com.jams.relicforge.withheld.stacks.element;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A House tile that isn't one (rf797): it looks like the tiles round it but for a hairline crack, gives under whoever
 * steps on it a moment later, and files itself back after a few seconds. The true tiles are the way across.
 */
public class FalseTileBlock extends Block {
    public static final BooleanProperty GONE = BooleanProperty.create("gone");
    /** Ticks from the step to the drop, and from the drop to its return. */
    static final int GIVE = 5, BACK = 70;

    public FalseTileBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(GONE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(GONE);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(GONE) ? Shapes.empty() : Shapes.block();
    }

    @Override
    @SuppressWarnings("deprecation")
    public RenderShape getRenderShape(BlockState state) {
        return state.getValue(GONE) ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (level instanceof ServerLevel sl && entity instanceof LivingEntity && !entity.isSteppingCarefully()
                && !state.getValue(GONE) && !sl.getBlockTicks().hasScheduledTick(pos, this)) {
            sl.scheduleTick(pos, this, GIVE);
            sl.playSound(null, pos, SoundEvents.DEEPSLATE_TILES_HIT, SoundSource.BLOCKS, 0.8f, 0.5f);
        } else if (level instanceof ServerLevel sl && entity instanceof LivingEntity && !state.getValue(GONE)
                && !sl.getBlockTicks().hasScheduledTick(pos, this)) {
            // Stepping carefully only buys time: it creaks, and goes a little later.
            sl.scheduleTick(pos, this, GIVE * 4);
            sl.playSound(null, pos, SoundEvents.DEEPSLATE_TILES_STEP, SoundSource.BLOCKS, 0.8f, 0.4f);
        }
        super.stepOn(level, pos, state, entity);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean gone = state.getValue(GONE);
        level.setBlock(pos, state.setValue(GONE, !gone), Block.UPDATE_ALL);
        if (!gone) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 12, 0.3, 0.1, 0.3, 0);
            level.playSound(null, pos, SoundEvents.DEEPSLATE_TILES_BREAK, SoundSource.BLOCKS, 0.9f, 0.6f);
            level.scheduleTick(pos, this, BACK);
        } else {
            level.playSound(null, pos, SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.BLOCKS, 0.6f, 0.6f);
        }
    }
}
