package com.jams.relicforge.block.decor;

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
 * Decor wallpaper (plan 05): a full block that dresses itself as a wall. With the same wallpaper above and below it is
 * plain; at the foot of a run it shows the skirting, at the top the crown, and a lone block shows both. Only the
 * decor wallpaper uses this; the Lobby's own wallpaper ({@code backrooms.WallpaperBlock}) has its own states.
 */
public class DecorPanelBlock extends Block {
    public enum Part implements StringRepresentable {
        BASE("base"), MID("mid"), CROWN("crown"), SINGLE("single");

        private final String name;

        Part(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        /** The strip a block shows from whether the same wallpaper is above and below it. */
        public static Part of(boolean above, boolean below) {
            return above ? below ? MID : BASE : below ? CROWN : SINGLE;
        }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    public DecorPanelBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PART, Part.SINGLE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART);
    }

    private BlockState placed(BlockState state, BlockGetter level, BlockPos pos) {
        return state.setValue(PART, Part.of(level.getBlockState(pos.above()).is(this), level.getBlockState(pos.below()).is(this)));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return placed(defaultBlockState(), ctx.getLevel(), ctx.getClickedPos());
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        if (dir.getAxis() != Direction.Axis.Y) return state;
        return placed(state, level, pos);
    }
}
