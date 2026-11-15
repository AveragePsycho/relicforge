package com.jams.relicforge.secret;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Secrets step 6: a clue's carrier set into the world ({@link Clues}). A <b>notice</b> is a small enamel plate screwed to
 * a wall, a line of House Script on it (some of it scratched off); a <b>bell</b> is a brass desk bell left on a floor that
 * rings its pattern now and then. The carriers pass (rf653) adds a <b>flap board</b> (a region plaque's split flaps,
 * clattering now and then), <b>cut stone</b> (a wall block with the line cut into its face, a wild writ's wall) and a
 * <b>stencil lamp</b> ({@link StencilLampBlock}, a pierced shade that throws the line on the floor at one hour).
 * Unbreakable, kept out of the Backrooms' rebuilds by their block entity.
 */
public class ClueBlock extends BaseEntityBlock {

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
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape NORTH = Block.box(3, 4, 15, 13, 12, 16), SOUTH = Block.box(3, 4, 0, 13, 12, 1),
            WEST = Block.box(15, 4, 3, 16, 12, 13), EAST = Block.box(0, 4, 3, 1, 12, 13), BELL = Block.box(5, 0, 5, 11, 5, 11);

    private static final VoxelShape FLAP_N = Block.box(2, 5, 14, 14, 11, 16), FLAP_S = Block.box(2, 5, 0, 14, 11, 2),
            FLAP_W = Block.box(14, 5, 2, 16, 11, 14), FLAP_E = Block.box(0, 5, 2, 2, 11, 14);

    /** What the carrier looks like. */
    public enum Look {
        /** An enamel plate on a wall. */
        NOTICE,
        /** A desk bell on a floor. */
        BELL,
        /** A split-flap board on a wall. */
        FLAPS,
        /** A whole wall block, the line cut into its face. */
        STONE,
        /** A pierced lamp on a wall. */
        LAMP
    }

    final Look look;
    final boolean bell;

    public ClueBlock(Properties p, Look look) {
        super(p);
        this.look = look;
        this.bell = look == Look.BELL;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    public boolean isBell() {
        return bell;
    }

    public Look look() {
        return look;
    }

    /** Read by looking at its face (a notice, flaps, cut stone); a bell is heard, a lamp's line is on the floor. */
    public boolean read() {
        return look == Look.NOTICE || look == Look.FLAPS || look == Look.STONE;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (bell) return BELL;
        if (look == Look.STONE) return net.minecraft.world.phys.shapes.Shapes.block();
        if (look == Look.FLAPS) return switch (state.getValue(FACING)) {
            case SOUTH -> FLAP_S;
            case WEST -> FLAP_W;
            case EAST -> FLAP_E;
            default -> FLAP_N;
        };
        return switch (state.getValue(FACING)) {
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            case EAST -> EAST;
            default -> NORTH;
        };
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ClueBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ModBlockEntities.CLUE.get(), ClueBlockEntity::serverTick);
    }
}
