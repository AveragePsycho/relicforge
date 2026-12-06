package com.jams.relicforge.blight.block;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.blight.Aspect;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** What the Blight's blocks share: the Hive's aspect (its light colour), and flakes that fall upward. */
public final class BlightBlocks {
    private BlightBlocks() {}

    /** The Hive's {@link Aspect}, by ordinal: the blocks' lit parts take its colour. */
    public static final IntegerProperty ASPECT = IntegerProperty.create("aspect", 0, Aspect.values().length - 1);

    public static Aspect aspect(BlockState state) {
        return state.hasProperty(ASPECT) ? Aspect.values()[state.getValue(ASPECT)] : Aspect.HOLLOW;
    }

    public static int colour(BlockState state) {
        if (state.hasProperty(BlightPipeBlock.DARK) && state.getValue(BlightPipeBlock.DARK)) return 0x1C1A22; // gone out (rf224)
        return aspect(state).colour;
    }

    /** The block a built {@link com.jams.relicforge.core.blight.Finish} is, in a Hive's aspect (rf205). */
    public static BlockState finish(com.jams.relicforge.core.blight.Finish f, int aspect) {
        return switch (f) {
            case CHITIN -> com.jams.relicforge.registry.ModBlocks.BLIGHT_CHITIN.get().defaultBlockState();
            case PLATE -> com.jams.relicforge.registry.ModBlocks.BLIGHT_PLATING.get().defaultBlockState().setValue(ASPECT, aspect);
            case PILLAR -> com.jams.relicforge.registry.ModBlocks.BLIGHT_PILLAR.get().defaultBlockState().setValue(ASPECT, aspect);
            case GLYPH -> com.jams.relicforge.registry.ModBlocks.BLIGHT_GLYPH.get().defaultBlockState().setValue(ASPECT, aspect);
            case GRILLE -> com.jams.relicforge.registry.ModBlocks.BLIGHT_GRILLE.get().defaultBlockState().setValue(ASPECT, aspect);
            case TRUSS -> com.jams.relicforge.registry.ModBlocks.BLIGHT_TRUSS.get().defaultBlockState().setValue(ASPECT, aspect);
        };
    }

    /** Whether a block is the stuff the Blight builds its halls of (chitin, comb, and the Works' set): what falls when a Hold collapses. */
    public static boolean fabric(BlockState s) {
        return s.is(com.jams.relicforge.registry.ModBlocks.BLIGHT_CHITIN.get()) || s.is(com.jams.relicforge.registry.ModBlocks.BLIGHT_COMB.get())
                || s.is(com.jams.relicforge.registry.ModBlocks.BLIGHT_PLATING.get()) || s.is(com.jams.relicforge.registry.ModBlocks.BLIGHT_PILLAR.get())
                || s.is(com.jams.relicforge.registry.ModBlocks.BLIGHT_GLYPH.get()) || s.is(com.jams.relicforge.registry.ModBlocks.BLIGHT_GRILLE.get())
                || s.is(com.jams.relicforge.registry.ModBlocks.BLIGHT_TRUSS.get());
    }

    /** A mote of hive light drifting up off a block (the Blight's flakes fall upward). */
    public static void flake(BlockState state, Level level, BlockPos pos, RandomSource random, double y0) {
        int c = colour(state);
        com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.DRIP, SceneLook.CHITIN, new Vec3(pos.getX() + random.nextDouble(), pos.getY() + y0, pos.getZ() + random.nextDouble()), new Vec3(pos.getX() + random.nextDouble(), pos.getY() + y0, pos.getZ() + random.nextDouble()).add((0) * 12, (0.04) * 12, (0) * 12), 0.3f, 1); // was dust
    }
}
