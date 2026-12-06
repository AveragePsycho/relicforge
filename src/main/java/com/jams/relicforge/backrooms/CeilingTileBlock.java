package com.jams.relicforge.backrooms;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * The Backrooms' drop ceiling: a plain tile, one stained by a leak (it drips now and then), a gap where
 * a tile has fallen out (a dark recess with the ductwork showing), or an air vent.
 */
public class CeilingTileBlock extends Block {
    public static final EnumProperty<Kind> TILE = EnumProperty.create("tile", Kind.class);

    public enum Kind implements StringRepresentable {
        PLAIN("plain"), STAINED("stained"), MISSING("missing"), VENT("vent");

        private final String id;

        Kind(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public CeilingTileBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(TILE, Kind.PLAIN));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TILE);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        // A leak: a drop gathers under the stain and falls to the carpet.
        if (state.getValue(TILE) == Kind.STAINED && random.nextInt(12) == 0 && level.getBlockState(pos.below()).isAir()) {
            com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.DRIP, SceneLook.DAMP_CARPET, new Vec3(pos.getX() + 0.2 + random.nextDouble() * 0.6, pos.getY() - 0.05, pos.getZ() + 0.2 + random.nextDouble() * 0.6), new Vec3(pos.getX() + 0.2 + random.nextDouble() * 0.6, pos.getY() - 0.05, pos.getZ() + 0.2 + random.nextDouble() * 0.6).add((0) * 12, (0) * 12, (0) * 12), 0.3f, 1); // was DRIPPING_WATER
        }
    }
}
