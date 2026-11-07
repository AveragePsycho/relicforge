package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicForge;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.MissingMappingsEvent;

import java.util.Map;
import java.util.function.Supplier;

/**
 * rf768: workshop blocks taken out of the mod. A world that still has one placed, or an item of one in a chest, gets
 * the block that does its job now instead of an empty space: the Inscription Table is the Inlay Bench.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RetiredBlocks {
    private RetiredBlocks() {}

    /** Each retired id and the block that stands in for it. */
    static final Map<String, Supplier<Block>> NOW = Map.of(
            "inscription_table", () -> com.jams.relicforge.registry.ModBlocks.INLAY_BENCH.get());

    @SubscribeEvent
    public static void remap(MissingMappingsEvent event) {
        for (MissingMappingsEvent.Mapping<Block> m : event.getMappings(ForgeRegistries.Keys.BLOCKS, RelicForge.MODID)) {
            Supplier<Block> to = NOW.get(m.getKey().getPath());
            if (to != null) m.remap(to.get());
        }
        for (MissingMappingsEvent.Mapping<Item> m : event.getMappings(ForgeRegistries.Keys.ITEMS, RelicForge.MODID)) {
            Supplier<Block> to = NOW.get(m.getKey().getPath());
            if (to != null) m.remap(to.get().asItem());
        }
    }
}
