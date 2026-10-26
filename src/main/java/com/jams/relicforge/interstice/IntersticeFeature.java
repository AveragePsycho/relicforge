package com.jams.relicforge.interstice;

import com.jams.relicforge.config.ServerConfig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * The Interstice as worldgen (biome modifier {@code relicforge:interstice}, every End biome): once per chunk, its own
 * slice of the Strands, their knots and Seams. Off with {@code interstice.strands}.
 */
public class IntersticeFeature extends Feature<NoneFeatureConfiguration> {
    public IntersticeFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (ctx.level().getLevel().dimension() != Level.END || !ServerConfig.intersticeStrands()) return false;
        ChunkPos cp = new ChunkPos(ctx.origin());
        IntersticeWorld.draw(ctx.level(), cp.x, cp.z);
        return true;
    }
}
