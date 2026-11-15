package com.jams.relicforge.block;

import com.jams.relicforge.rune.ArrayRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The air just in front of a carved face while its array is giving redstone power or light (rf102): a
 * pulse_out or latch rune powers it (and, through it, the carved block, like a lever on a wall), a
 * kindle rune makes it shine while the face smoulders. Nothing to see, touch or pick up; anything
 * placed or flowing there takes its place, and it goes when the carving does
 * ({@link ArrayRuntime#front}).
 */
public class RuneFieldBlock extends Block {

    // Plan 07 (block feel): turns with a structure or schematic (block.Turn).
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState rotate(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return com.jams.relicforge.block.Turn.rotate(state, rotation);
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState mirror(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return com.jams.relicforge.block.Turn.mirror(state, mirror);
    }
    /** The carved face it stands in front of (it's at the carved block plus this). */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** A writ's Ring (design automation/writ-language, "Signals"): the power it rings its block at, 0 to 15. */
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty POWER = BlockStateProperties.POWER;

    public RuneFieldBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(POWERED, false).setValue(LIT, false).setValue(POWER, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED, LIT, POWER);
    }

    public static BlockPos carved(BlockState state, BlockPos pos) {
        return pos.relative(state.getValue(FACING).getOpposite());
    }

    @Override
    @SuppressWarnings("deprecation")
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean isSignalSource(BlockState state) {
        return power(state) > 0;
    }

    /** What it powers its block at: full from an array's latch or pulse, else what a writ's Ring rang. */
    public static int power(BlockState state) {
        return state.getValue(POWERED) ? 15 : state.getValue(POWER);
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return power(state);
    }

    /** Strong power only into the carved block (asked with the direction from it to here). */
    @Override
    @SuppressWarnings("deprecation")
    public int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction == state.getValue(FACING) ? power(state) : 0;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        if (!old.is(this) || power(old) != power(state)) level.updateNeighborsAt(carved(state, pos), this);
        // A Ring's field goes once its writ stops ringing it.
        if (state.getValue(POWER) > 0 && !level.isClientSide) level.scheduleTick(pos, this, com.jams.relicforge.rune.WorksQuill.RING_CHECK);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        boolean wasPowered = power(state) > 0;
        super.onRemove(state, level, pos, now, moving);
        if (wasPowered && !now.is(this)) {
            level.updateNeighborsAt(pos, this);
            level.updateNeighborsAt(carved(state, pos), this);
        }
    }

    /** The carved block went (broken, blown up, moved): so does this, unless the array still wants it. */
    @Override
    @SuppressWarnings("deprecation")
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        if (level instanceof ServerLevel sl && from.equals(carved(state, pos))) ArrayRuntime.checkFront(sl, pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(POWER) == 0) return;
        if (com.jams.relicforge.rune.WorksQuill.ringHeld(level, pos)) level.scheduleTick(pos, this, com.jams.relicforge.rune.WorksQuill.RING_CHECK);
        else if (state.getValue(POWERED) || state.getValue(LIT)) level.setBlock(pos, state.setValue(POWER, 0), Block.UPDATE_ALL);
        else level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        Direction f = state.getValue(FACING);
        // A point on the carved face, just proud of it.
        double u = random.nextDouble() - 0.5, v = random.nextDouble() - 0.5;
        double x = pos.getX() + 0.5 - f.getStepX() * 0.47, y = pos.getY() + 0.5 - f.getStepY() * 0.47, z = pos.getZ() + 0.5 - f.getStepZ() * 0.47;
        if (f.getAxis() == Direction.Axis.X) { y += u * 0.8; z += v * 0.8; }
        else if (f.getAxis() == Direction.Axis.Y) { x += u * 0.8; z += v * 0.8; }
        else { x += u * 0.8; y += v * 0.8; }
        if (state.getValue(LIT)) {
            // The face smoulders: embers creep out of the cuts and smoke curls off.
            if (random.nextInt(2) == 0) level.addParticle(ParticleTypes.SMALL_FLAME, x, y, z, f.getStepX() * 0.01, 0.01, f.getStepZ() * 0.01);
            if (random.nextInt(5) == 0) level.addParticle(ParticleTypes.SMOKE, x, y, z, f.getStepX() * 0.02, 0.03, f.getStepZ() * 0.02);
            if (random.nextInt(12) == 0) level.addParticle(ParticleTypes.LAVA, x, y, z, 0, 0, 0);
        }
        if (power(state) > 0 && random.nextInt(3) == 0) {
            level.addParticle(DustParticleOptions.REDSTONE, x, y, z, 0, 0, 0);
        }
    }
}
