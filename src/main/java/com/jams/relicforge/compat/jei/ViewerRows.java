package com.jams.relicforge.compat.jei;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.viewer.ViewerRecipes;
import com.jams.relicforge.item.GritItem;
import com.jams.relicforge.item.MoldItem;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.Tags;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Turns the core's rows (core.viewer.ViewerRecipes) into stacks for JEI, on the client: the data the server sent
 * (RelicContent), and the ore rule worked out from the client's furnace recipes and tags, as WorksOps does it. A row
 * naming an item this game doesn't have, or one tagged relicforge:viewer_hidden (Blight, Annex and Vault things), is
 * left out.
 */
final class ViewerRows {
    private ViewerRows() {}

    /** Items the viewer never names: the Blight's, the Annex's, the Vaults'. A pack can add to the tag. */
    static final TagKey<Item> HIDDEN = TagKey.create(Registries.ITEM, new ResourceLocation("relicforge", "viewer_hidden"));

    static Set<String> hidden() {
        Set<String> out = new HashSet<>();
        var tags = ForgeRegistries.ITEMS.tags();
        if (tags == null) return out;
        for (Item i : tags.getTag(HIDDEN)) {
            String id = id(i);
            if (id != null) out.add(id);
        }
        return out;
    }

    /** Every metal a furnace makes from an ore (ingot or netherite scrap id), with the raw ores and ore blocks that make it. */
    static Map<String, List<String>> metals() {
        Level level = Minecraft.getInstance().level;
        Map<String, List<String>> out = new TreeMap<>();
        if (level == null) return out;
        Map<String, Set<String>> byMetal = new TreeMap<>();
        for (SmeltingRecipe r : level.getRecipeManager().getAllRecipesFor(RecipeType.SMELTING)) {
            ItemStack result = r.getResultItem(level.registryAccess());
            if (result.isEmpty() || !(result.is(Tags.Items.INGOTS) || result.is(Items.NETHERITE_SCRAP))) continue;
            String metal = id(result.getItem());
            if (metal == null) continue;
            for (Ingredient ing : r.getIngredients()) {
                for (ItemStack s : ing.getItems()) {
                    if (!s.is(Tags.Items.RAW_MATERIALS) && !s.is(Tags.Items.ORES)) continue;
                    String ore = id(s.getItem());
                    if (ore != null) byMetal.computeIfAbsent(metal, k -> new LinkedHashSet<>()).add(ore);
                }
            }
        }
        for (var e : byMetal.entrySet()) {
            List<String> ores = new ArrayList<>(e.getValue());
            ores.sort(Comparator.comparing((String s) -> !s.contains("raw_")).thenComparing(s -> s)); // raw ore first
            out.put(e.getKey(), ores);
        }
        return out;
    }

    // --- Works --------------------------------------------------------------------------------------

    /** A Works module's rows: the ore line's first (one per metal), then the data's, plain before Rich. */
    static List<WorksView> works(String op, Map<String, List<String>> metals, Set<String> hidden) {
        List<ViewerRecipes.WorksRecipe> rows = new ArrayList<>();
        for (var e : metals.entrySet()) {
            String metal = e.getKey();
            switch (op) {
                case "crush" -> rows.addAll(ViewerRecipes.oreCrush(e.getValue(), metal));
                case "wash" -> rows.addAll(ViewerRecipes.oreWash(metal));
                case "mill" -> rows.add(ViewerRecipes.oreMill(metal));
                case "sift" -> rows.add(ViewerRecipes.oreSift(RelicContent.processes(), metal));
                default -> {}
            }
        }
        rows.addAll(ViewerRecipes.works(RelicContent.processes(), op));
        rows.sort(Comparator.comparing(ViewerRecipes.WorksRecipe::rich)); // stable: keeps each half's order
        List<WorksView> out = new ArrayList<>();
        for (ViewerRecipes.WorksRecipe r : rows) {
            WorksView v = view(r, hidden);
            if (v != null) out.add(v);
        }
        return out;
    }

    private static WorksView view(ViewerRecipes.WorksRecipe r, Set<String> hidden) {
        List<ItemStack> inputs = new ArrayList<>();
        for (String in : r.inputs()) for (ItemStack s : stacks(in, r.count())) {
            if (hidden.contains(id(s.getItem()))) continue;
            inputs.add(r.source().isEmpty() ? s : GritItem.of(s.getItem(), r.source(), s.getCount()));
        }
        if (inputs.isEmpty() || r.outputs().isEmpty()) return null;
        List<ItemStack> outputs = new ArrayList<>();
        List<String> chances = new ArrayList<>();
        for (ViewerRecipes.Out o : r.outputs()) {
            Item item = item(o.item());
            if (item == null || hidden.contains(o.item())) return null;
            outputs.add(o.source().isEmpty() ? new ItemStack(item, o.count()) : GritItem.of(item, o.source(), o.count()));
            chances.add(o.chanceLabel());
        }
        return new WorksView(r.op(), r.rich(), inputs, outputs, chances);
    }

    // --- the kiln -----------------------------------------------------------------------------------

    static List<Views.Melt> melts(Map<String, List<String>> metals, Set<String> hidden) {
        List<String> ores = new ArrayList<>();
        metals.values().forEach(ores::addAll);
        var pool = RelicContent.artifacts();
        List<Views.Melt> out = new ArrayList<>();
        for (ViewerRecipes.MeltRecipe r : ViewerRecipes.withOres(ViewerRecipes.melts(pool, hidden), pool, ores)) {
            List<ItemStack> in = new ArrayList<>();
            if (!r.shard().isEmpty()) {
                try {
                    in.add(RelicShardItem.create(Rarity.byId(r.shard()), Set.of(), 1));
                } catch (RuntimeException ignored) {
                    continue;
                }
            } else {
                for (String s : r.items()) {
                    Item i = item(s);
                    if (i != null) in.add(new ItemStack(i));
                }
            }
            if (!in.isEmpty()) out.add(new Views.Melt(in, r.tint(), r.heat()));
        }
        return out;
    }

    static List<Views.Alloy> alloys(Set<String> hidden) {
        List<Views.Alloy> out = new ArrayList<>();
        for (ViewerRecipes.AlloyRecipe a : ViewerRecipes.alloys(RelicContent.artifacts(), hidden)) {
            List<List<ItemStack>> parts = new ArrayList<>();
            List<Integer> tints = new ArrayList<>();
            List<String> shares = new ArrayList<>();
            for (ViewerRecipes.AlloyPart p : a.parts()) {
                List<ItemStack> stacks = new ArrayList<>();
                for (String s : p.items()) {
                    Item i = item(s);
                    if (i != null) stacks.add(new ItemStack(i));
                }
                parts.add(stacks);
                tints.add(p.tint());
                shares.add(p.share());
            }
            if (parts.stream().noneMatch(List::isEmpty)) out.add(new Views.Alloy(a.id(), a.name(), a.tint(), parts, tints, shares));
        }
        return out;
    }

    // --- casting ------------------------------------------------------------------------------------

    static List<Views.Cast> casts(Set<String> hidden) {
        List<ItemStack> ingots = new ArrayList<>(), blocks = new ArrayList<>();
        for (var m : RelicContent.artifacts().materials()) {
            Item ingot = item(m.repair());
            if (ingot == null || hidden.contains(m.repair()) || m.id().equals("relic_shard")) continue;
            String path = m.repair().substring(m.repair().indexOf(':') + 1);
            if (!path.endsWith("_ingot")) continue;
            ingots.add(new ItemStack(ingot));
            Item block = item(m.repair().substring(0, m.repair().length() - "_ingot".length()) + "_block");
            if (block != null) blocks.add(new ItemStack(block));
        }
        List<Views.Cast> out = new ArrayList<>();
        for (ViewerRecipes.CastRecipe c : ViewerRecipes.casts()) {
            switch (c.shape()) {
                case INGOT -> { if (!ingots.isEmpty()) out.add(new Views.Cast(new ItemStack(ModItems.INGOT_MOLD.get()), c.units(), ingots)); }
                case BLOCK -> { if (!blocks.isEmpty()) out.add(new Views.Cast(new ItemStack(ModItems.CASTING_BASIN.get()), c.units(), blocks)); }
                case KIND -> {
                    ArtifactKind k = ArtifactKind.byId(c.kind());
                    if (k != null) out.add(new Views.Cast(MoldItem.create(k, ""), c.units(), List.of(new ItemStack(ModItems.artifact(k)))));
                }
            }
        }
        return out;
    }

    // --- the lab ------------------------------------------------------------------------------------

    static List<Views.Reagent> reagents(Set<String> hidden) {
        List<Views.Reagent> out = new ArrayList<>();
        for (ViewerRecipes.ReagentRecipe r : ViewerRecipes.reagents(RelicContent.reagents(), hidden)) {
            Item i = item(r.item());
            if (i == null) continue;
            List<String> names = new ArrayList<>();
            List<Double> shares = new ArrayList<>();
            for (ViewerRecipes.AspectLine a : r.aspects()) {
                names.add(a.title());
                shares.add(Math.min(1, a.value() / ViewerRecipes.FULL_ASPECT));
            }
            out.add(new Views.Reagent(r.id(), new ItemStack(i), names, shares, r.element(), (int) Math.round(r.toxicity())));
        }
        return out;
    }

    // --- grit ---------------------------------------------------------------------------------------

    static List<Views.Grit> grit(Map<String, List<String>> metals) {
        List<Views.Grit> out = new ArrayList<>();
        for (String metal : metals.keySet()) {
            Item m = item(metal);
            if (m == null) continue;
            List<ItemStack> in = new ArrayList<>();
            for (String g : ViewerRecipes.SMELTS) {
                Item gi = item(g);
                if (gi != null) in.add(GritItem.of(gi, metal, 1));
            }
            if (!in.isEmpty()) out.add(new Views.Grit(in, new ItemStack(m)));
        }
        return out;
    }

    // --- ids ----------------------------------------------------------------------------------------

    /** An item id, or "#" and an item tag, as stacks of {@code count}. */
    private static List<ItemStack> stacks(String input, int count) {
        List<ItemStack> out = new ArrayList<>();
        if (input.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(input.substring(1));
            var tags = ForgeRegistries.ITEMS.tags();
            if (tag == null || tags == null) return out;
            for (Item i : tags.getTag(TagKey.create(Registries.ITEM, tag))) out.add(new ItemStack(i, count));
            return out;
        }
        Item item = item(input);
        if (item != null) out.add(new ItemStack(item, count));
        return out;
    }

    static Item item(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !ForgeRegistries.ITEMS.containsKey(rl)) return null;
        Item item = ForgeRegistries.ITEMS.getValue(rl);
        return item == null || item == Items.AIR ? null : item;
    }

    static String id(Item item) {
        ResourceLocation rl = ForgeRegistries.ITEMS.getKey(item);
        return rl == null ? null : rl.toString();
    }
}
