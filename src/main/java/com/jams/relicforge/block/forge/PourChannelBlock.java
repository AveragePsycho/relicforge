package com.jams.relicforge.block.forge;

import com.jams.relicforge.block.WorkshopStationBlock;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.Map;

/**
 * Workshop look pass (Jams 2026-11-07, "automatic corners"): the Pour Channel joins what's round it as Tinkers' channels
 * do. An arm opens toward a channel beside it, a channel a step down or up, and a table or basin one block down beside it
 * (the run spills off that open end); a closed end everywhere else. A channel joined to nothing runs straight along the way
 * it was placed. {@link #DOWN}: a table, basin or spout waits below, and the floor has a hole the metal drops through.
 * Models: tools/gen_kiln_look.py (multipart); where metal runs is still workshop.Drains / core.workshop.PourRun.
 */
public class PourChannelBlock extends ForgePartBlock {
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;

    private static final VoxelShape CORE = Shapes.or(Block.box(5, 0, 5, 11, 2, 11),
            Block.box(3, 0, 3, 5, 5, 5), Block.box(11, 0, 3, 13, 5, 5), Block.box(3, 0, 11, 5, 5, 13), Block.box(11, 0, 11, 13, 5, 13));
    private static final Map<Direction, VoxelShape> ARM = new HashMap<>(), END = new HashMap<>();
    private final Map<BlockState, VoxelShape> shapes = new HashMap<>();

    static {
        double[][] arm = {{5, 0, 0, 11, 2, 5}, {3, 0, 0, 5, 5, 3}, {11, 0, 0, 13, 5, 3}};
        double[][] end = {{5, 0, 3, 11, 5, 5}};
        for (Direction d : Direction.Plane.HORIZONTAL) {
            ARM.put(d, WorkshopStationBlock.shape(arm, d));
            END.put(d, WorkshopStationBlock.shape(end, d));
        }
    }

    public PourChannelBlock(Properties properties) {
        super(properties, new double[][]{{3, 0, 3, 13, 5, 13}});
        registerDefaultState(defaultBlockState().setValue(NORTH, true).setValue(SOUTH, true).setValue(EAST, false)
                .setValue(WEST, false).setValue(DOWN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(NORTH, EAST, SOUTH, WEST, DOWN);
    }

    public static BooleanProperty side(Direction d) {
        return switch (d) {
            case NORTH -> NORTH;
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            default -> WEST;
        };
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return joined(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos());
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        return joined(state, level, pos);
    }

    /** The state with its arms and hole set from what's round it. */
    public static BlockState joined(BlockState state, BlockGetter level, BlockPos pos) {
        boolean any = false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            boolean j = joins(level, pos, d);
            any |= j;
            state = state.setValue(side(d), j);
        }
        if (!any) {
            Direction f = state.getValue(FACING);
            state = state.setValue(side(f), true).setValue(side(f.getOpposite()), true);
        }
        return state.setValue(DOWN, catches(level.getBlockState(pos.below())));
    }

    private static boolean joins(BlockGetter level, BlockPos pos, Direction d) {
        BlockPos n = pos.relative(d);
        if (isChannel(level.getBlockState(n))) return true;
        if (isChannel(level.getBlockState(n.below())) || isChannel(level.getBlockState(n.above()))) return true;
        return level.getBlockState(n).isAir() && fed(level.getBlockState(n.below()));
    }

    private static boolean isChannel(BlockState s) {
        return s.is(ModBlocks.POUR_CHANNEL.get());
    }

    /** A table or basin, which the run feeds. */
    private static boolean fed(BlockState s) {
        return s.getBlock() instanceof CastingTableBlock
                || s.getBlock() instanceof KilnPartBlock k && k.role() == KilnPartBlock.Role.BASIN;
    }

    /** What may wait under a channel's hole. */
    private static boolean catches(BlockState s) {
        return fed(s) || s.getBlock() instanceof KilnPartBlock k && k.role() == KilnPartBlock.Role.SPOUT;
    }

    /**
     * Channels a step up or down beside {@code pos}, and beside the block over it, can't hear a change here (they aren't
     * its neighbours); a table, basin, spout or channel set or taken away calls this so they look again.
     */
    public static void refreshAround(Level level, BlockPos pos) {
        if (level.isClientSide()) return;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int dy = -1; dy <= 1; dy++) {
                BlockPos p = pos.relative(d).above(dy);
                BlockState s = level.getBlockState(p);
                if (!isChannel(s)) continue;
                BlockState n = joined(s, level, p);
                if (n != s) level.setBlock(p, n, Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.computeIfAbsent(state, s -> {
            VoxelShape out = CORE;
            for (Direction d : Direction.Plane.HORIZONTAL) out = Shapes.or(out, s.getValue(side(d)) ? ARM.get(d) : END.get(d));
            return out.optimize();
        });
    }
}
