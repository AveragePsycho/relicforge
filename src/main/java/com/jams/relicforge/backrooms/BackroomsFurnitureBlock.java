package com.jams.relicforge.backrooms;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A furnishing of the deeper Backrooms (rf161): one block of a bed or a wardrobe, a machine, a mannequin.
 * {@link #FACING} is the way its front looks; {@link #VARIANT} which piece it is. Each piece has its own shape
 * (given facing north, turned with it) and light.
 */
public class BackroomsFurnitureBlock extends HorizontalDirectionalBlock {
    public static final IntegerProperty VARIANT = BackroomsVariantBlock.VARIANT;

    /** Shapes by piece, then by facing (its 2D value: south, west, north, east). */
    private final VoxelShape[][] shapes;

    /**
     * @param light the light each piece gives (null: none)
     * @param north each piece's shape facing north (a missing one is a full block)
     */
    public BackroomsFurnitureBlock(Properties properties, int[] light, VoxelShape... north) {
        super(light == null ? properties : properties.lightLevel(s -> light[Math.min(s.getValue(VARIANT), light.length - 1)]));
        shapes = new VoxelShape[10][4];
        for (int v = 0; v < 10; v++) {
            VoxelShape s = v < north.length && north[v] != null ? north[v] : Shapes.block();
            for (int f = 0; f < 4; f++) shapes[v][f] = turn(s, Direction.from2DDataValue(f));
        }
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(VARIANT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, VARIANT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes[state.getValue(VARIANT)][state.getValue(FACING).get2DDataValue()];
    }

    public static int piece(BlockState state) {
        return state.getValue(VARIANT);
    }

    /** A shape made facing north, turned to face {@code to} (as the blockstate turns the model, clockwise from above). */
    static VoxelShape turn(VoxelShape s, Direction to) {
        int quarter = switch (to) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
        if (quarter == 0) return s;
        VoxelShape out = Shapes.empty();
        for (AABB b : s.toAabbs()) {
            double x0 = b.minX, z0 = b.minZ, x1 = b.maxX, z1 = b.maxZ;
            for (int i = 0; i < quarter; i++) {
                // (x, z) -> (1 - z, x)
                double nx0 = 1 - z1, nx1 = 1 - z0, nz0 = x0, nz1 = x1;
                x0 = nx0; x1 = nx1; z0 = nz0; z1 = nz1;
            }
            out = Shapes.or(out, Shapes.box(x0, b.minY, z0, x1, b.maxY, z1));
        }
        return out.optimize();
    }
}
