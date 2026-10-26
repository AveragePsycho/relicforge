package com.jams.relicforge.plenum;

import com.jams.relicforge.config.ServerConfig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * The Mains as worldgen (design 3.1): placed once per Nether chunk, last of all (the biome modifier
 * {@code relicforge:mains}); each chunk draws only its own columns of the grid, so they line up with no structure pieces.
 */
public class MainsFeature extends Feature<NoneFeatureConfiguration> {
    public MainsFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        if (level.getLevel().dimension() != Level.NETHER || !ServerConfig.plenumMains()) return false;
        ChunkPos cp = new ChunkPos(ctx.origin());
        ChunkAccess chunk = level.getChunk(cp.x, cp.z);
        if (MainsBuild.guarded(level, chunk)) return false;
        // A neighbour a fortress or a bastion reaches into gets no Mains: the ones running into it end here, sealed.
        return MainsBuild.build(level.getSeed(), cp.x, cp.z, chunk, (pos, state) -> chunk.setBlockState(pos, state, false), (nx, nz) -> {
            ChunkAccess n = level.getChunk(nx, nz, ChunkStatus.STRUCTURE_REFERENCES, false);
            return n != null && MainsBuild.guarded(level, n);
        });
    }
}
