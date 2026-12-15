package com.jams.relicforge.city;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;

/**
 * Which land is an outbreak city (zombie outbreak brief C, "city test"): biome tag {@code relicforge:outbreak_city},
 * holding Ground Zero's overgrown and ashen city biomes when that mod is present (optional entries, so a world without
 * it loads the tag empty). Any later city mod joins by adding its biomes to the tag; nothing here names Ground Zero.
 */
public final class CityBiomes {
    private CityBiomes() {}

    public static final TagKey<Biome> OUTBREAK_CITY = TagKey.create(Registries.BIOME, new ResourceLocation(RelicForge.MODID, "outbreak_city"));

    /** Whether the block at {@code pos} is in an outbreak city biome. */
    public static boolean city(LevelReader level, BlockPos pos) {
        return level.getBiome(pos).is(OUTBREAK_CITY);
    }

    /** Whether this world has any city biome at all (the tag is not empty). Cached per server start. */
    public static boolean exist(MinecraftServer server) {
        if (server != cachedFor) {
            cachedFor = server;
            cached = server.registryAccess().registryOrThrow(Registries.BIOME).getTag(OUTBREAK_CITY)
                    .map(t -> t.size() > 0).orElse(false);
        }
        return cached;
    }

    private static MinecraftServer cachedFor;
    private static boolean cached;
}
