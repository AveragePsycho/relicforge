package com.jams.relicforge.blight.block;

import com.jams.relicforge.core.blight.Aspect;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.joml.Vector3f;

/** What the Blight's blocks share: the Hive's aspect (its light colour), and flakes that fall upward. */
public final class BlightBlocks {
    private BlightBlocks() {}

    /** The Hive's {@link Aspect}, by ordinal: the blocks' lit parts take its colour. */
    public static final IntegerProperty ASPECT = IntegerProperty.create("aspect", 0, Aspect.values().length - 1);

    public static Aspect aspect(BlockState state) {
        return state.hasProperty(ASPECT) ? Aspect.values()[state.getValue(ASPECT)] : Aspect.HOLLOW;
    }

    public static int colour(BlockState state) {
        return aspect(state).colour;
    }

    /** A mote of hive light drifting up off a block (the Blight's flakes fall upward). */
    public static void flake(BlockState state, Level level, BlockPos pos, RandomSource random, double y0) {
        int c = colour(state);
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 0.6f);
        level.addParticle(dust, pos.getX() + random.nextDouble(), pos.getY() + y0, pos.getZ() + random.nextDouble(), 0, 0.04, 0);
    }
}
