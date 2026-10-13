package com.jams.relicforge.dimension;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps other mods' wandering mobs out of the mod's own dimensions (rf301). Modpack mobs added to
 * {@code forge:any} or {@code #minecraft:is_overworld}-style biome sets otherwise turn up in the
 * Backrooms' levels, the Annex and the pocket realm, where they break the mood and the spawn caps.
 *
 * <p>Only world spawning is filtered (natural spawns and chunk generation): spawners, eggs, summons,
 * relic powers and our own mobs are untouched. A modpack can let a mob back in with the entity tag
 * {@code #relicforge:dimension_spawn_allowed}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DimensionSpawns {
    public static final TagKey<EntityType<?>> ALLOWED =
            TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("dimension_spawn_allowed"));

    private DimensionSpawns() {}

    /** One of the mod's own dimensions (every one of them is ours to keep quiet). */
    static boolean ours(Level level) {
        return RelicForge.MODID.equals(level.dimension().location().getNamespace());
    }

    /** A mob that may spawn on its own in our dimensions: ours, or one a pack let back in. */
    static boolean welcome(EntityType<?> type) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return RelicForge.MODID.equals(id.getNamespace()) || type.is(ALLOWED);
    }

    /** Drops foreign entries from the natural spawn list, so they don't eat the roll or the cap. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onPotentialSpawns(LevelEvent.PotentialSpawns event) {
        if (!(event.getLevel() instanceof Level level) || !ours(level)) return;
        List<MobSpawnSettings.SpawnerData> foreign = new ArrayList<>();
        for (MobSpawnSettings.SpawnerData d : event.getSpawnerDataList()) if (!welcome(d.type)) foreign.add(d);
        foreign.forEach(event::removeSpawnerData);
    }

    /** Backstop for chunk-generation spawns, which never go through the list above. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event) {
        MobSpawnType why = event.getSpawnType();
        if (why != MobSpawnType.NATURAL && why != MobSpawnType.CHUNK_GENERATION) return;
        if (!ours(event.getLevel().getLevel()) || welcome(event.getEntity().getType())) return;
        event.setSpawnCancelled(true);
    }
}
