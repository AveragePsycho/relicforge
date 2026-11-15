package com.jams.relicforge.backrooms;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * The Backrooms' walls: one of three wallpapers, plain or with a baseboard along the bottom or the top,
 * and sometimes something on it ({@link #DECOR}: an outlet, an air vent, a water streak, peeling paper)
 * on the two faces across the wall line ({@link #AXIS}: x for a wall running east-west, decor on its
 * north and south faces). A tear (rf371: {@link Decor#PEEL} starts it, PEEL_MID carries it on, PEEL_END stops it)
 * runs down two or three blocks on one face only: {@link #TEAR} bit 0 puts it on the other face, bit 1 leans it
 * the other way.
 */
public class WallpaperBlock extends Block {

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
    public static final IntegerProperty PATTERN = IntegerProperty.create("pattern", 0, 2);
    public static final EnumProperty<Trim> TRIM = EnumProperty.create("trim", Trim.class);

    public static final EnumProperty<Decor> DECOR = EnumProperty.create("decor", Decor.class);
    public static final IntegerProperty TEAR = IntegerProperty.create("tear", 0, 3);
    public static final EnumProperty<net.minecraft.core.Direction.Axis> AXIS = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS;

    /** In the order of the layout's codes (core.backrooms.Tile PLAIN to PEEL_END). */
    public enum Decor implements StringRepresentable {
        NONE("none"), OUTLET("outlet"), VENT("vent"), STREAK("streak"), STREAK_END("streak_end"), PEEL("peel"),
        PEEL_MID("peel_mid"), PEEL_END("peel_end");

        private final String id;

        Decor(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public enum Trim implements StringRepresentable {
        NONE("none"), BASE("base"), CROWN("crown");

        private final String id;

        Trim(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public WallpaperBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PATTERN, 0).setValue(TRIM, Trim.NONE)
                .setValue(DECOR, Decor.NONE).setValue(TEAR, 0).setValue(AXIS, net.minecraft.core.Direction.Axis.X));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PATTERN, TRIM, DECOR, TEAR, AXIS);
    }
}
