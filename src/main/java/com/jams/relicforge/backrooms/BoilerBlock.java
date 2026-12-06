package com.jams.relicforge.backrooms;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.backrooms.Tile;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A boiler in a boiler hall (rf150), built three by three of these: a riveted shell, a band of rivets, the
 * firebox (its door on the {@link #FACING} side, glowing and crackling), and the flue rising out of the top
 * to the ceiling. {@link #PART} is a {@link Tile#BOILER_SHELL boiler part}.
 */
public class BoilerBlock extends HorizontalDirectionalBlock {
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 3);
    private static final VoxelShape FLUE = Block.box(3, 0, 3, 13, 16, 13);

    public BoilerBlock(Properties properties) {
        super(properties.lightLevel(s -> s.getValue(PART) == Tile.BOILER_FIREBOX ? 9 : 0));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(PART) == Tile.BOILER_FLUE ? FLUE : Shapes.block();
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(PART) != Tile.BOILER_FIREBOX) return;
        Direction d = state.getValue(FACING);
        double x = pos.getX() + 0.5 + d.getStepX() * 0.52, z = pos.getZ() + 0.5 + d.getStepZ() * 0.52;
        double across = (random.nextDouble() - 0.5) * 0.5;
        x += d.getStepZ() * across;
        z += d.getStepX() * across;
        if (random.nextInt(8) == 0) com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.SPARKS, SceneLook.BOILER_STEAM, new Vec3(x, pos.getY() + 0.3 + random.nextDouble() * 0.3, z), new Vec3(x, pos.getY() + 0.3 + random.nextDouble() * 0.3, z).add((0) * 12, (0) * 12, (0) * 12), 0.3f, 1); // was SMALL_FLAME
        if (random.nextInt(8) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.FURNACE_FIRE_CRACKLE,
                    SoundSource.BLOCKS, 0.6f, 0.7f + random.nextFloat() * 0.2f, false);
        }
        if (random.nextInt(60) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.FIRE_AMBIENT,
                    SoundSource.BLOCKS, 0.8f, 0.5f, false);
        }
    }
}
