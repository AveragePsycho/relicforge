package com.jams.relicforge.city;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Spawn takeover in outbreak cities (zombie outbreak brief C; question 5 A): while the Bloom holds the cities this
 * season ({@link CityOutbreak#present}, quieted or not: a cured city keeps its Bloomed), no monster spawns naturally in a city, not Ground Zero's vanilla zombies, husks,
 * skeletons, spiders and creepers, and not Facsimiles. The cities belong to the infected, whose numbers come from the
 * horde simulation rather than vanilla spawning; any type in entity tag {@code relicforge:outbreak_city_natives} is
 * still let through. Vanilla land outside keeps its Facsimiles and vanilla mobs. Animals are untouched (question 3 A:
 * they are what the infection takes). Spawners, eggs, commands and structures' own spawns are never stopped.
 *
 * <p>When the Bloom is absent (no city biomes, a season that began without them, or an admin's {@code off}), Ground Zero's spawns run as it
 * shipped them. A test against the surface column too: sewers and metro run under cave biomes.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CitySpawns {
    private CitySpawns() {}

    public static final TagKey<EntityType<?>> NATIVES = TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation(RelicForge.MODID, "outbreak_city_natives"));

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onPlacementCheck(MobSpawnEvent.SpawnPlacementCheck event) {
        MobSpawnType how = event.getSpawnType();
        if (how != MobSpawnType.NATURAL && how != MobSpawnType.CHUNK_GENERATION && how != MobSpawnType.PATROL) return;
        ServerLevel server = event.getLevel().getLevel();
        // Read biomes and heights through the accessor: during chunk generation it is the generating region.
        if (server != null && denies(server, event.getLevel(), event.getEntityType(), event.getPos())) event.setResult(Event.Result.DENY);
    }

    /** Whether a natural spawn of {@code type} at {@code pos} is kept out of a city now. */
    public static boolean denies(ServerLevel server, LevelReader reader, EntityType<?> type, BlockPos pos) {
        if (type.getCategory() != MobCategory.MONSTER || type.is(NATIVES)) return false;
        if (!CityOutbreak.present(server.getServer())) return false;
        return inCity(reader, pos);
    }

    /** In a city biome at the spot or at the surface above it. */
    public static boolean inCity(LevelReader level, BlockPos pos) {
        if (CityBiomes.city(level, pos)) return true;
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ());
        return top > pos.getY() && CityBiomes.city(level, pos.atY(top));
    }
}
