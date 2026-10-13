package com.jams.relicforge.dome;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * The dome's wall as worldgen (rf333): placed once per overworld chunk, last of all its decoration (the biome
 * modifier {@code relicforge:dome_wall} adds it to every overworld biome). It does nothing short of the apron.
 */
public class DomeWallFeature extends Feature<NoneFeatureConfiguration> {
    public static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, RelicForge.MODID);
    public static final RegistryObject<DomeWallFeature> DOME_WALL = FEATURES.register("dome_wall", DomeWallFeature::new);

    public DomeWallFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        if (level.getLevel().dimension() != Level.OVERWORLD || !Dome.wall()) return false;
        ChunkPos cp = new ChunkPos(ctx.origin());
        int radius = Dome.radius();
        if (!DomeWall.touches(cp, radius)) return false;
        DomeWall.build(level.getChunk(cp.x, cp.z), radius, level.getSeaLevel());
        return true;
    }
}
