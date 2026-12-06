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
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * A gauge set in a Main's side (design 3.1): its needle reads the Main's pressure in five steps (core.plenum.Pressure#band),
 * turned by MainsTicker when players are near. Near bursting it hisses steam. A comparator reads it.
 */
public class MainGaugeBlock extends HorizontalDirectionalBlock {
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, 4);

    public MainGaugeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LEVEL, 2));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LEVEL);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite()).setValue(LEVEL, 0);
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return state.getValue(LEVEL) * 3 + (state.getValue(LEVEL) == 4 ? 3 : 0);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource rng) {
        int band = state.getValue(LEVEL);
        if (band < 3 || rng.nextInt(band == 4 ? 4 : 30) != 0) return;
        Direction f = state.getValue(FACING);
        double x = pos.getX() + 0.5 + f.getStepX() * 0.55, y = pos.getY() + 0.8, z = pos.getZ() + 0.5 + f.getStepZ() * 0.55;
        com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(x, y, z), new Vec3(x, y, z).add((f.getStepX() * 0.05) * 12, (0.03) * 12, (f.getStepZ() * 0.05) * 12), 0.3f, 1); // was CLOUD
        if (band == 4 && rng.nextInt(12) == 0) level.playLocalSound(pos, com.jams.relicforge.secret.BuildingSounds.STEAM, SoundSource.BLOCKS, 0.2f, 1.6f, false);
    }
}
