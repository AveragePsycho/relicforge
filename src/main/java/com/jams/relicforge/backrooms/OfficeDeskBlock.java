package com.jams.relicforge.backrooms;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * An office desk. Desks pushed end to end make one long desk ({@link #SECTION}): a panel leg at one
 * end, a drawer pedestal at the other, only the top and the modesty panel between. A desk on its own
 * has both.
 */
public class OfficeDeskBlock extends OfficeFurnitureBlock {
    public enum Section implements StringRepresentable {
        SINGLE, LEG, MIDDLE, PEDESTAL;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Which part of a long desk this is (see {@link com.jams.relicforge.core.backrooms.Tile#deskSection}). */
    public static final EnumProperty<Section> SECTION = EnumProperty.create("section", Section.class);

    public OfficeDeskBlock(Properties properties) {
        super(Kind.DESK, properties);
        registerDefaultState(defaultBlockState().setValue(SECTION, Section.SINGLE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SECTION);
    }
}
