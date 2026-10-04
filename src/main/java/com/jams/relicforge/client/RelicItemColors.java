package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.visual.VisualProfile;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.registry.ModItems;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;


/**
 * The relic icon is a greyscale gem tinted with the relic's own procedural primary colour,
 * so two relics of the same element are still told apart at a glance.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RelicItemColors {
    private RelicItemColors() {}

    /** Each relic gets its own tint: the primary colour of its procedural visual profile. */
    public static int colorOf(RelicGenome genome) {
        return VisualProfile.of(genome.seed(), genome.elements(), genome.delivery(), genome.rarity().ordinal()).primary();
    }

    @SubscribeEvent
    public static void register(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> tintIndex != 0 ? -1
                        : RelicNbt.fromStack(stack).map(RelicItemColors::colorOf).orElse(0xFFFFFF),
                ModItems.RELIC.get());
        // Shards glow in their rank's colour.
        event.register((stack, tintIndex) -> tintIndex != 0 ? -1
                        : RelicShardItem.rarity(stack).map(r -> {
                            Integer c = RelicItem.color(r).getColor();
                            return c == null ? 0xFFFFFF : c;
                        }).orElse(0xFFFFFF),
                ModItems.RELIC_SHARD.get());
        // Conjured items: layer 0 is the neutral hilt or casing, layer 1 the relic's own glowing colour.
        event.register((stack, tintIndex) -> tintIndex != 1 ? -1
                        : com.jams.relicforge.item.ConjuredItem.genome(stack).map(RelicItemColors::colorOf).orElse(0xFFFFFF),
                ModItems.CONJURED.values().stream().map(r -> (net.minecraft.world.level.ItemLike) r.get())
                        .toArray(net.minecraft.world.level.ItemLike[]::new));
        // Artifacts: layer 0 in the material's colour, layer 1 (the accent) in the rank's.
        event.register(com.jams.relicforge.artifact.ArtifactColors::tint,
                ModItems.ARTIFACTS.values().stream().map(r -> (net.minecraft.world.level.ItemLike) r.get())
                        .toArray(net.minecraft.world.level.ItemLike[]::new));
    }
}
