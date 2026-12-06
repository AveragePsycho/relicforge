package com.jams.relicforge.backrooms;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * Something fixed to the edge of a block in the deeper levels (rf150): pipes run along the top of a
 * boiler-room wall, a valve wheel on a stub out of it, a railing along a catwalk or a stair hole.
 * {@link #FACING}: pipes and valves face away from their wall; a railing stands on that side of its block.
 *
 * <p>rf282: a valve wheel turns by hand, with a squeal and a hiss; in the Foreman's hall it bleeds off its pressure
 * (entity.boss.BoilerRoom).
 */
public class BackroomsFixtureBlock extends HorizontalDirectionalBlock implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty WATERLOGGED =
            net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;
    public enum Kind { PIPES, VALVE, RAILING }

    private final Kind kind;
    private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    public BackroomsFixtureBlock(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(WATERLOGGED, false));
        for (Direction d : Direction.Plane.HORIZONTAL) shapes.put(d, shape(kind, d));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WATERLOGGED);
    }

    /** Abyss step 2: it can stand in water (a sunken floor's furniture, a lamp hung in the Abyss). */
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.material.FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? net.minecraft.world.level.material.Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, net.minecraft.world.level.LevelAccessor level,
                                  BlockPos pos, BlockPos otherPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, net.minecraft.world.level.material.Fluids.WATER,
                net.minecraft.world.level.material.Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, dir, other, level, pos, otherPos);
    }

    /** Boxes drawn for a fixture facing north (its wall to the south), turned to face {@code d}. */
    private static VoxelShape shape(Kind kind, Direction d) {
        return switch (kind) {
            case PIPES -> turn(d, 0, 6, 9, 16, 16, 16);
            case VALVE -> turn(d, 3, 3, 10, 13, 13, 16);
            case RAILING -> turn(d, 0, 0, 0, 16, 24, 2);
        };
    }

    /** A box given for north (x, y, z in pixels), turned about the block's centre to face {@code d}. */
    static VoxelShape turn(Direction d, double x0, double y0, double z0, double x1, double y1, double z1) {
        return switch (d) {
            case EAST -> Block.box(16 - z1, y0, x0, 16 - z0, y1, x1);
            case SOUTH -> Block.box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0);
            case WEST -> Block.box(z0, y0, 16 - x1, z1, y1, 16 - x0);
            default -> Block.box(x0, y0, z0, x1, y1, z1);
        };
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.get(state.getValue(FACING));
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return kind == Kind.VALVE ? Shapes.empty() : shapes.get(state.getValue(FACING));
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.InteractionResult use(BlockState state, net.minecraft.world.level.Level level, BlockPos pos,
                                                     net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand,
                                                     net.minecraft.world.phys.BlockHitResult hit) {
        if (kind != Kind.VALVE) return net.minecraft.world.InteractionResult.PASS;
        if (level instanceof net.minecraft.server.level.ServerLevel sl) {
            sl.playSound(null, pos, net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_OPEN, net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 0.5f);
            if (!com.jams.relicforge.entity.boss.BoilerRoom.turned(sl, pos, player) & !com.jams.relicforge.entity.Leviathan.valve(sl, pos, player)
                    & !com.jams.relicforge.plenum.Halls.turned(sl, pos, player)) {
                SceneFx.play(sl, SceneVerb.PUFF, SceneLook.BOILER_STEAM, new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), 0.3f, 1); // was CLOUD
            }
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }
}
