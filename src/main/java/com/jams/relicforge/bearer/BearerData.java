package com.jams.relicforge.bearer;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.bearer.BearerConfig;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Loads who carries relics from {@code data/<namespace>/relicforge_bearers/*.json} (format in
 * {@link BearerConfig}). Server only: clients never need it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BearerData extends SimplePreparableReloadListener<List<Map.Entry<String, String>>> {
    public static final String ROOT = "relicforge_bearers";

    private static volatile BearerConfig config = BearerConfig.load(List.of());

    public static BearerConfig config() {
        return config;
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new BearerData());
    }

    @Override
    protected List<Map.Entry<String, String>> prepare(ResourceManager manager, ProfilerFiller profiler) {
        List<Map.Entry<String, String>> files = new ArrayList<>();
        Map<ResourceLocation, Resource> found = manager.listResources(ROOT, rl -> rl.getPath().endsWith(".json"));
        found.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            try (BufferedReader r = e.getValue().openAsReader()) {
                files.add(new AbstractMap.SimpleEntry<>(e.getKey().toString(), r.lines().collect(Collectors.joining("\n"))));
            } catch (IOException ex) {
                RelicForge.LOGGER.error("Couldn't read bearer data {}: {}", e.getKey(), ex.toString());
            }
        });
        return files;
    }

    @Override
    protected void apply(List<Map.Entry<String, String>> files, ResourceManager manager, ProfilerFiller profiler) {
        BearerConfig loaded = BearerConfig.load(files);
        for (String error : loaded.errors()) RelicForge.LOGGER.error("Bearer data error: {}", error);
        config = loaded;
    }

    /** Matches an entity id or {@code #tag} from a rule against a creature's type. */
    public static Predicate<String> matcher(EntityType<?> type) {
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(type);
        String id = key == null ? "" : key.toString();
        return s -> {
            if (s.startsWith("#")) {
                ResourceLocation tag = ResourceLocation.tryParse(s.substring(1));
                return tag != null && type.is(TagKey.create(Registries.ENTITY_TYPE, tag));
            }
            return s.equals(id);
        };
    }
}
