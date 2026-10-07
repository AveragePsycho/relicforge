package com.jams.relicforge.block;

import com.jams.relicforge.effect.TerrainSpikes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A conjured spike (the terrain_spikes payload, e.g. Frostfang Spire). Tinted by element.
 *
 * Since rf70 a spike is a bundle of rebar torn up out of the ground (the model, see
 * tools/gen_rebar_model.py): a chunk of rubble at the foot, rods of the element's colour through it,
 * bent and snapped at the top. Spikes stand two blocks tall: a base with the tip on top. The tip
 * needs its base (or solid ground, when there was only room for one block); break the base and
 * the tip loses its footing and shatters a moment later, as pointed dripstone does in reverse.
 * Breaking either, by hand, explosion or projectile, can trigger the relic's on-shatter blast.
 * Temporary spikes melt away on a scheduled tick (the tip melting with its base); permanent ones
 * (permanent_terrain modifier) stay.
 */
public class RelicSpikeBlock extends Block {
    public static final IntegerProperty ELEMENT = IntegerProperty.create("element", 0, 12); // ElementStyle.INDEXED
    public static final BooleanProperty PERMANENT = BooleanProperty.create("permanent");
    /** The upper, pointed half. Walls (a subclass) never set it. */
    public static final BooleanProperty TIP = BooleanProperty.create("tip");
    /**
     * Run through a creature (rf70): no collision, so whoever it skewers stays where it is (held by
     * rooting, not trapped in a block); it melts when the skewering ends.
     */
    public static final BooleanProperty SKEWER = BooleanProperty.create("skewer");

    private static final VoxelShape TIP_SHAPE = Block.box(3, 0, 3, 13, 15, 13);
    private static final VoxelShape BASE_SHAPE = Block.box(2, 0, 2, 14, 16, 14);

    public RelicSpikeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ELEMENT, 0).setValue(PERMANENT, false).setValue(TIP, false)
                .setValue(SKEWER, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ELEMENT, PERMANENT, TIP, SKEWER);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(TIP) ? TIP_SHAPE : BASE_SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(SKEWER) ? Shapes.empty() : super.getCollisionShape(state, level, pos, context);
    }

    /** A tip stands on its own base, or on solid ground when it's a lone short spike. */
    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (!state.getValue(TIP)) return true;
        BlockPos below = pos.below();
        BlockState under = level.getBlockState(below);
        return (under.is(this) && !under.getValue(TIP)) || under.isFaceSturdy(level, below, Direction.UP);
    }

    /** Losing the base schedules the tip to shatter next tick (so it breaks with sound and shards). */
    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
                                  BlockPos pos, BlockPos neighbourPos) {
        if (direction == Direction.DOWN && state.getValue(TIP) && !canSurvive(state, level, pos)) {
            level.scheduleTick(pos, this, 1);
        }
        return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
    }

    /** Scheduled tick: an unsupported tip shatters; otherwise a temporary spike melts without shattering. */
    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(TIP) && !canSurvive(state, level, pos)) {
            level.destroyBlock(pos, false);
            return;
        }
        // A standing domain's shell isn't melted by an older backstop left on the same spot (rf91).
        if (!state.getValue(PERMANENT) && !com.jams.relicforge.rite.DomainService.standing(level, pos)) TerrainSpikes.melt(level, pos);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel) {
            TerrainSpikes.onRemoved(serverLevel, pos, state);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** Shoot a spike to shatter it. */
    @Override
    public void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (!level.isClientSide()) level.destroyBlock(hit.getBlockPos(), false);
    }
}
