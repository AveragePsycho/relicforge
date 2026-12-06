package com.jams.relicforge.plenum;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The control room's dead console (design 3.3): a desk of dials and switches nobody has read in a long time. Now and
 * then a spark jumps in it. It does nothing; the master wheel on the far wall does.
 */
public class DeadConsoleBlock extends HorizontalDirectionalBlock {
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 14, 16);

    public DeadConsoleBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource rng) {
        if (rng.nextInt(40) != 0) return;
        Direction f = state.getValue(FACING);
        com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.FLICKER, SceneLook.TUBE_LIGHT, new Vec3(pos.getX() + 0.5 + f.getStepX() * 0.4 + (rng.nextDouble() - 0.5) * 0.6, pos.getY() + 0.9, pos.getZ() + 0.5 + f.getStepZ() * 0.4 + (rng.nextDouble() - 0.5) * 0.6), new Vec3(pos.getX() + 0.5 + f.getStepX() * 0.4 + (rng.nextDouble() - 0.5) * 0.6, pos.getY() + 0.9, pos.getZ() + 0.5 + f.getStepZ() * 0.4 + (rng.nextDouble() - 0.5) * 0.6).add((0) * 12, (0.05) * 12, (0) * 12), 0.3f, 1); // was ELECTRIC_SPARK
        level.playLocalSound(pos, com.jams.relicforge.secret.BuildingSounds.BURNOUT, SoundSource.BLOCKS, 0.15f, 1.8f, false);
    }
}
