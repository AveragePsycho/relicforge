package com.jams.relicforge.backrooms;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** The Backrooms' walls: one of three wallpapers, plain or with a baseboard along the bottom or the top. */
public class WallpaperBlock extends Block {
    public static final IntegerProperty PATTERN = IntegerProperty.create("pattern", 0, 2);
    public static final EnumProperty<Trim> TRIM = EnumProperty.create("trim", Trim.class);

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
        registerDefaultState(stateDefinition.any().setValue(PATTERN, 0).setValue(TRIM, Trim.NONE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PATTERN, TRIM);
    }
}
