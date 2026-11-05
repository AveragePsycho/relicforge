package com.jams.relicforge.secret.lab;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * The pressure tank (Jams 2026-11-05: "the pressure tanks don't scale/stack nicely"): tanks stood one on another join
 * into one tall vessel, the body running through, the dome and valve only on the top one.
 */
public class TankBlock extends LabBlock {
    public enum Part implements StringRepresentable {
        SINGLE, BOTTOM, MIDDLE, TOP;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Part of(boolean below, boolean above) {
            return below ? above ? MIDDLE : TOP : above ? BOTTOM : SINGLE;
        }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    public TankBlock(Properties p) {
        super(p, 2, 0, 1, 14, 16, 14);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, Part.SINGLE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(PART);
    }

    private BlockState joined(BlockState s, BlockGetter level, BlockPos pos) {
        return s.setValue(PART, Part.of(level.getBlockState(pos.below()).is(this), level.getBlockState(pos.above()).is(this)));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState s = super.getStateForPlacement(ctx);
        return s == null ? null : joined(s, ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    public BlockState updateShape(BlockState s, Direction d, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        return d.getAxis() == Direction.Axis.Y ? joined(s, level, pos) : s;
    }
}
