package com.jams.relicforge.bloom.dress;

import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A growth more than one block long (thread G v3): a towering cap, a stipe pillar, a cap stand, a hanging veil. The
 * {@link Part#ROOT} holds on to its support (the floor, or the ceiling for a hanging one), any {@link Part#MID}s stack
 * on it and the {@link Part#TIP} ends it. Each block needs its neighbour toward the root, and every block but the tip
 * its neighbour beyond, so breaking any one brings the whole piece down. {@link #FACING} only turns the look.
 */
public class StackedGrowthBlock extends GrowthBlock {
    public enum Part implements StringRepresentable {
        ROOT, MID, TIP;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private final boolean hanging;
    private final VoxelShape root, mid, tip;
    private final boolean solid;

    /** {@code solid}: the shapes block movement (a pillar, a cap's stem); otherwise they are walk-through. */
    public StackedGrowthBlock(Properties properties, boolean hanging, boolean solid, VoxelShape root, VoxelShape mid, VoxelShape tip) {
        super(properties);
        this.hanging = hanging;
        this.solid = solid;
        this.root = root;
        this.mid = mid;
        this.tip = tip;
        registerDefaultState(stateDefinition.any().setValue(ASHEN, false).setValue(PART, Part.ROOT).setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PART, FACING);
    }

    /** The way from the tip back to the root (and on to the support). */
    Direction toRoot() {
        return hanging ? Direction.UP : Direction.DOWN;
    }

    @Override
    protected Direction support(BlockState state) {
        return toRoot();
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (state.getValue(PART) == Part.ROOT) return super.canSurvive(state, level, pos);
        return level.getBlockState(pos.relative(toRoot())).is(this);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        if (dir == toRoot() && !canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
        if (dir == toRoot().getOpposite() && state.getValue(PART) != Part.TIP && !other.is(this)) return Blocks.AIR.defaultBlockState();
        return state;
    }

    VoxelShape shape(BlockState state) {
        return switch (state.getValue(PART)) {
            case ROOT -> root;
            case MID -> mid;
            case TIP -> tip;
        };
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shape(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return solid ? shape(state) : Shapes.empty();
    }

    /** A player placing one (creative) lays the whole piece: {@code placeLength} blocks, or up to a ceiling (pillars). */
    private int placeLength = 2;

    public StackedGrowthBlock length(int n) {
        placeLength = n;
        return this;
    }

    @Override
    public void setPlacedBy(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, @org.jetbrains.annotations.Nullable net.minecraft.world.entity.LivingEntity by, net.minecraft.world.item.ItemStack stack) {
        if (level.isClientSide) return;
        Direction away = toRoot().getOpposite();
        int n = placeLength;
        if (n <= 0) {   // to the ceiling
            n = 1;
            while (n < 8 && level.getBlockState(pos.relative(away, n)).isAir()) n++;
        }
        Direction facing = by == null ? Direction.NORTH : by.getDirection().getOpposite();
        BlockState[] p = piece(n, state.getValue(ASHEN), facing);
        for (int i = 1; i < p.length; i++) if (!level.getBlockState(pos.relative(away, i)).isAir()) {
            level.removeBlock(pos, false);
            return;
        }
        level.setBlock(pos, p[0], Block.UPDATE_CLIENTS);
        for (int i = 1; i < p.length; i++) level.setBlock(pos.relative(away, i), p[i], Block.UPDATE_ALL);
    }

    /** The states of a piece {@code length} blocks long, root first. */
    public BlockState[] piece(int length, boolean ashen, Direction facing) {
        BlockState[] out = new BlockState[Math.max(2, length)];
        for (int i = 0; i < out.length; i++) {
            Part p = i == 0 ? Part.ROOT : i == out.length - 1 ? Part.TIP : Part.MID;
            out[i] = defaultBlockState().setValue(ASHEN, ashen).setValue(PART, p).setValue(FACING, facing);
        }
        return out;
    }

    @Override
    public net.minecraft.world.level.block.state.BlockState rotate(net.minecraft.world.level.block.state.BlockState s, Rotation r) {
        return s.setValue(StackedGrowthBlock.FACING, r.rotate(s.getValue(StackedGrowthBlock.FACING)));
    }

    @Override
    public net.minecraft.world.level.block.state.BlockState mirror(net.minecraft.world.level.block.state.BlockState s, Mirror m) {
        return s.rotate(m.getRotation(s.getValue(StackedGrowthBlock.FACING)));
    }
}
