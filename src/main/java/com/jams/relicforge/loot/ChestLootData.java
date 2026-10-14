package com.jams.relicforge.loot;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.drop.ChestLoot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Loads chest tiers and rules from {@code data/<namespace>/relicforge_chest_loot/*.json} (format in {@link ChestLoot}).
 * Server only. A modpack or another mod adds a file of its own to tier its chests; {@code "replace": true} takes over.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ChestLootData extends SimplePreparableReloadListener<List<Map.Entry<String, String>>> {
    public static final String ROOT = "relicforge_chest_loot";

    private static volatile ChestLoot rules = ChestLoot.load(List.of());

    public static ChestLoot rules() {
        return rules;
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new ChestLootData());
    }

    @Override
    protected List<Map.Entry<String, String>> prepare(ResourceManager manager, ProfilerFiller profiler) {
        List<Map.Entry<String, String>> files = new ArrayList<>();
        Map<ResourceLocation, Resource> found = manager.listResources(ROOT, rl -> rl.getPath().endsWith(".json"));
        // Relicforge's own file first, so every other pack's rules land after it and win ties.
        found.entrySet().stream().sorted((a, b) -> {
            boolean ma = a.getKey().getNamespace().equals(RelicForge.MODID), mb = b.getKey().getNamespace().equals(RelicForge.MODID);
            return ma != mb ? (ma ? -1 : 1) : a.getKey().compareTo(b.getKey());
        }).forEach(e -> {
            try (BufferedReader r = e.getValue().openAsReader()) {
                files.add(new AbstractMap.SimpleEntry<>(e.getKey().toString(), r.lines().collect(Collectors.joining("\n"))));
            } catch (IOException ex) {
                RelicForge.LOGGER.error("Couldn't read chest loot data {}: {}", e.getKey(), ex.toString());
            }
        });
        return files;
    }

    @Override
    protected void apply(List<Map.Entry<String, String>> files, ResourceManager manager, ProfilerFiller profiler) {
        ChestLoot loaded = ChestLoot.load(files);
        for (String error : loaded.errors()) RelicForge.LOGGER.error("Chest loot data error: {}", error);
        rules = loaded;
    }
}
