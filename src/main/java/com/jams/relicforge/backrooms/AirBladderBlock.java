package com.jams.relicforge.backrooms;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * An air bladder (Abyss step 1, answer 97A): a pale sac clinging to a chain in the Abyss, faintly lit. Hit it or use it
 * and it bursts in a stream of bubbles that gives back a third of your air (anyone close enough, really); spent, it
 * hangs slack and dark until it fills again, slowly, on random ticks. Part of the place: unbreakable, no drops.
 */
public class AirBladderBlock extends Block implements SimpleWaterloggedBlock {
    public static final BooleanProperty FULL = BooleanProperty.create("full");
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    /** Air given back (ticks of the 300 a player holds), how far the burst reaches, the chance a random tick refills one. */
    static final int AIR = 100;
    static final double REACH = 3.0, REFILL = 0.08;

    private static final VoxelShape SAC = Block.box(3, 2, 3, 13, 14, 13);
    private static final VoxelShape SLACK = Block.box(5, 6, 5, 11, 14, 11);

    public AirBladderBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FULL, true).setValue(WATERLOGGED, true));
    }

    public static int light(BlockState s) {
        return s.getValue(FULL) ? 7 : 0;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FULL, WATERLOGGED);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FULL) ? SAC : SLACK;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!state.getValue(FULL)) return InteractionResult.PASS;
        if (level instanceof ServerLevel sl) burst(sl, pos, state);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (state.getValue(FULL) && level instanceof ServerLevel sl) burst(sl, pos, state);
    }

    /** Pops: air for everyone breathing water close by, bubbles and a gulp, and it hangs slack (its twin too). */
    public static void burst(ServerLevel level, BlockPos pos, BlockState state) {
        BlockState spent = state.setValue(FULL, false);
        level.setBlock(pos, spent, Block.UPDATE_ALL);
        AbyssEvents.mirror(level, pos);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(REACH))) {
            e.setAirSupply(Math.min(e.getMaxAirSupply(), e.getAirSupply() + AIR));
        }
        SceneFx.play(level, SceneVerb.RISE, SceneLook.BRINE, new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), 0.45f, 13); // was BUBBLE_COLUMN_UP
        SceneFx.play(level, SceneVerb.RISE, SceneLook.BRINE, new Vec3(pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5), 0.9f, 10); // was BUBBLE
        level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.BLOCKS, 1.0f, 0.7f);
        level.playSound(null, pos, SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 0.8f, 0.8f);
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return !state.getValue(FULL);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(FULL) || random.nextDouble() >= REFILL) return;
        level.setBlock(pos, state.setValue(FULL, true), Block.UPDATE_ALL);
        AbyssEvents.mirror(level, pos);
    }

    @Override
    @SuppressWarnings("deprecation")
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, dir, other, level, pos, otherPos);
    }
}
