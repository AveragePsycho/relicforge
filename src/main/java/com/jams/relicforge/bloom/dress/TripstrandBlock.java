package com.jams.relicforge.bloom.dress;

import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Trap: a tripstrand (thread G v3, Jams V3 A). A strand stretched shin-high across a doorway, beaded with tiny sacs.
 * Walk into it and it snaps with a shriek the Bloom hears 32 blocks off, raising the district's alert. Sneaking steps
 * over it; breaking it (cutting it) is silent.
 */
public class TripstrandBlock extends GrowthBlock {
    /** The way the strand runs (wall to wall). */
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    private static final VoxelShape ALONG_X = Block.box(0, 1, 6, 16, 8, 10), ALONG_Z = Block.box(6, 1, 0, 10, 8, 16);
    static final double NOISE = 32;

    public TripstrandBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ASHEN, false).setValue(AXIS, Direction.Axis.X));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(AXIS);
    }

    @Override
    protected Direction support(BlockState state) {
        return Direction.DOWN;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(AXIS) == Direction.Axis.X ? ALONG_X : ALONG_Z;
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity e) {
        if (!(level instanceof ServerLevel sl) || !disturbs(e) || e.isSteppingCarefully()) return;
        if (!getShape(state, level, pos, CollisionContext.empty()).bounds().move(pos).intersects(e.getBoundingBox())) return;
        snap(sl, pos);
    }

    static void snap(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockState(pos).getBlock() instanceof TripstrandBlock)) return;
        level.removeBlock(pos, false);
        var s = BloomSounds.get("tripstrand");
        if (s != null) level.playSound(null, pos, s, SoundSource.BLOCKS, 1.4f, 0.95f + level.random.nextFloat() * 0.1f);
        BloomNoise.make(level, pos, NOISE, 0.6f);
    }

    @Override
    public net.minecraft.world.level.block.state.BlockState rotate(net.minecraft.world.level.block.state.BlockState s, Rotation r) {
        if (r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90)
            return s.setValue(AXIS, s.getValue(AXIS) == net.minecraft.core.Direction.Axis.X ? net.minecraft.core.Direction.Axis.Z : net.minecraft.core.Direction.Axis.X);
        return s;
    }
}
