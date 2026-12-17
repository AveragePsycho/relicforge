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
        // Assemblies step 2: a component's metal parts take its material's colour; lenses and coils glow cyan.
        event.register((stack, tint) -> {
            var p = com.jams.relicforge.item.ComponentItem.read(stack);
            if (tint == 1) return p != null && p.kind() == com.jams.relicforge.core.assembly.PartKind.FEED ? 0x5FA8FF : 0x9FE6F0;
            return tint == 0 || tint == 2 ? com.jams.relicforge.item.ComponentItem.tint(p == null ? "" : p.material()) : -1;
        }, ModItems.COMPONENT.get());
        event.register((stack, tint) -> tint == 0 || tint == 2 ? com.jams.relicforge.item.ComponentItem.tint(com.jams.relicforge.item.CastShotItem.metal(stack)) : -1,
                ModItems.CAST_SHOT.get());
        // A Heart Seed's seam (tone-down T3A): a Hive's light, before it knows which Hive it'll be.
        event.register((stack, tint) -> tint == 0 ? com.jams.relicforge.core.blight.Aspect.VOID.colour : -1,
                com.jams.relicforge.registry.ModItems.HEART_SEED.get());
        // Emblems (step 3): the rim in the metal it was cast from, the boss in its purpose's colour, each socket in its
        // member's rank colour (dark when empty), the ring studs brighter the fuller it is. A blank is all metal.
        event.register((stack, tint) -> {
            if (tint == 0) return com.jams.relicforge.item.EmblemNbt.metalColour(com.jams.relicforge.item.EmblemNbt.metal(stack));
            var c = com.jams.relicforge.item.EmblemNbt.fromStack(stack).orElse(null);
            if (tint == 1) return c == null ? 0xC8A050 : com.jams.relicforge.RelicContent.purposes().get(c.purpose())
                    .map(com.jams.relicforge.core.emblem.Purpose::colour).orElse(0xC8A050);
            if (tint == 8) {
                // The resonance ring (step 5): brighter the fuller the emblem.
                if (c == null) return 0x2A2620;
                int rgb = com.jams.relicforge.RelicContent.purposes().get(c.purpose()).map(com.jams.relicforge.core.emblem.Purpose::colour).orElse(0xC8A050);
                return com.jams.relicforge.core.emblem.EmblemRules.ringColour(rgb, c.members().size());
            }
            int i = tint - 2;
            if (c == null || i < 0 || i >= c.members().size()) return 0x2A2620;
            return RelicNbt.fromStack(c.members().get(i)).map(g -> RankColours.still(g, 0xFFFFFF)).orElse(0x2A2620);
        }, ModItems.EMBLEM.get());
        event.register((stack, tint) -> tint != 0 ? -1 : com.jams.relicforge.item.EmblemNbt.metalColour(com.jams.relicforge.item.EmblemNbt.metal(stack)),
                ModItems.EMBLEM_BLANK.get());
        // Research satchels and slips (rf398): the wax seal takes the grade's colour.
        event.register((stack, tint) -> tint != 1 ? -1 : com.jams.relicforge.research.ResearchSatchelItem.grade(stack).colour,
                ModItems.RESEARCH_SATCHEL.get(), ModItems.RESEARCH_SLIP.get());
        // Inkstones (New Leaf step 6): the bead in the stone's rank colour.
        event.register(com.jams.relicforge.leaf.margin.InkstoneItem::tint, ModItems.INKSTONE.get());
        event.register(com.jams.relicforge.leaf.margin.QuireItem::tint, ModItems.QUIRE.get());
        // The Breach Gate (part 5): the seal's light in the Annex's blue.
        event.register((stack, tint) -> tint != 0 ? -1 : com.jams.relicforge.core.blight.Aspect.ANNEX.colour,
                com.jams.relicforge.registry.ModItems.BREACH_GATE.get());
        // The Blight's block items (polish package 17): their lit parts in the Hive colour their block has by default,
        // as placed blocks show it, not the bare white of an untinted overlay.
        event.register((stack, tint) -> tint != 0 || !(stack.getItem() instanceof net.minecraft.world.item.BlockItem b) ? -1
                        : com.jams.relicforge.blight.block.BlightBlocks.colour(b.getBlock().defaultBlockState()),
                com.jams.relicforge.registry.ModBlocks.blightAspected().stream().map(net.minecraft.world.level.block.Block::asItem)
                        .filter(i -> i != net.minecraft.world.item.Items.AIR).toArray(net.minecraft.world.level.ItemLike[]::new));
        // A Department Head's name badge (rf292): the stripe in its level's colour.
        event.register(com.jams.relicforge.item.BossKeepsakeItem::tint, ModItems.NAME_BADGE.get());
        // Sigil stones (rf270): the stone in its sigil's colour, the glyph in its rank's (a Blighted one's in the Annex blue).
        event.register(com.jams.relicforge.sigil.SigilStoneItem::tint, com.jams.relicforge.registry.ModItems.SIGIL_STONE.get());
        // Runeworks: grit, washed grit and slurry in their metal's colour.
        WorksColours.clear();
        event.register((stack, tint) -> tint != 0 ? -1 : WorksColours.of(stack), ModItems.GRIT.get(), ModItems.WASHED_GRIT.get(),
                ModItems.SLURRY.get(), ModItems.DUST.get(), ModItems.PURE_DUST.get());
        // Alchemy (rf108): a flask's liquid takes its brew's colour.
        event.register((stack, tint) -> tint != 0 ? -1
                : com.jams.relicforge.alchemy.BrewNbt.fromStack(stack).map(com.jams.relicforge.alchemy.BrewColours::of).orElse(0x9FC4E8),
                com.jams.relicforge.registry.ModItems.FLASK.get());
        // The brew in progress (rf113): the brew showing under the lid, in its colour so far.
        event.register((stack, tint) -> tint != 0 ? -1 : com.jams.relicforge.item.BrewVesselItem.colour(stack),
                com.jams.relicforge.registry.ModItems.BREW_VESSEL.get());
        event.register(TintCache.of(1, (stack, tintIndex) -> tintIndex != 0 ? -1
                        : RelicNbt.fromStack(stack).map(RelicItemColors::colorOf).orElse(0xFFFFFF)),
                ModItems.RELIC.get());
        // Sundries (design v2.1): the glowing part in their relic's own colour; the Mainspring's coil in its rank's.
        event.register((stack, tintIndex) -> tintIndex != 0 ? -1
                        : com.jams.relicforge.sundry.SundryNbt.fromStack(stack).map(g -> colorOf(g.relic())).orElse(0xC8B8A0),
                ModItems.SUNDRIES.values().stream().map(r -> (net.minecraft.world.level.ItemLike) r.get())
                        .toArray(net.minecraft.world.level.ItemLike[]::new));
        event.register((stack, tintIndex) -> {
            if (tintIndex != 0) return -1;
            Integer c = RelicItem.color(com.jams.relicforge.sundry.MainspringItem.rank(stack)).getColor();
            return c == null ? 0xFFFFFF : c;
        }, ModItems.MAINSPRING.get());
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
        // The workpiece: layer 0 glows with its heat, layer 1 (the rune) in its rank's colour.
        event.register((stack, tintIndex) -> {
            if (tintIndex == com.jams.relicforge.client.workshop.WorkpieceModels.STAGE) {
                var level = net.minecraft.client.Minecraft.getInstance().level;
                return com.jams.relicforge.client.workshop.WorkpieceModels.colour(stack, level == null ? -1 : level.getGameTime());
            }
            if (tintIndex == 0) {
                var level = net.minecraft.client.Minecraft.getInstance().level;
                return com.jams.relicforge.workshop.WorkpieceNbt.heatColor(level == null ? 0.5
                        : Math.max(0.12, com.jams.relicforge.workshop.WorkpieceNbt.heat(stack, level.getGameTime())));
            }
            if (tintIndex != 1) return -1;
            Integer c = RelicItem.color(com.jams.relicforge.workshop.WorkpieceNbt.read(stack).rarity).getColor();
            return c == null ? 0xFFFFFF : c;
        }, ModItems.WORKPIECE.get());
        // Workshop blocks in hand: the trim in the tier's colour (crude unless the item carries a tier).
        event.register((stack, tintIndex) -> {
            if (tintIndex != 0) return -1;
            var tag = stack.getTagElement("BlockStateTag");
            String tier = tag == null ? "" : tag.getString("tier");
            for (com.jams.relicforge.block.StationTier t : com.jams.relicforge.block.StationTier.values()) {
                if (t.getSerializedName().equals(tier)) return t.color();
            }
            return com.jams.relicforge.block.StationTier.CRUDE.color();
        }, com.jams.relicforge.registry.ModBlocks.workshop().stream().map(b -> (net.minecraft.world.level.ItemLike) b)
                .toArray(net.minecraft.world.level.ItemLike[]::new));
        // Artifacts: layer 0 in the material's colour, layer 1 (the accent) in the rank's.
        // ... and from tint 10 each fitting in its material's colour (Assemblies 3b, client/workshop/ComposedModels).
        net.minecraft.client.color.item.ItemColor fitted = TintCache.of(3, com.jams.relicforge.artifact.ArtifactColors::tint);
        event.register((stack, tint) -> tint >= com.jams.relicforge.client.gun.GunModels.TINT
                        ? com.jams.relicforge.client.gun.GunModels.tint(stack, tint) // Assemblies 4c: a gun's parts
                        : tint >= com.jams.relicforge.client.workshop.ComposedModels.TINT
                        ? com.jams.relicforge.client.workshop.ComposedModels.tint(stack, tint) : fitted.getColor(stack, tint),
                ModItems.ARTIFACTS.values().stream().map(r -> (net.minecraft.world.level.ItemLike) r.get())
                        .toArray(net.minecraft.world.level.ItemLike[]::new));
    }
}
