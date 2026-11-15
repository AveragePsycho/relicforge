package com.jams.relicforge.compat.jei;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.viewer.ViewerRecipes;
import com.jams.relicforge.item.GritItem;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Turns the core's rows (core.viewer.ViewerRecipes) into stacks for JEI, on the client: the process data the server
 * sent (RelicContent), and the ore rule worked out from the client's furnace recipes and tags, as WorksOps does it.
 * A row naming an item this game doesn't have is left out.
 */
final class ViewerRows {
    private ViewerRows() {}

    /** A Works module's rows: plain workings first (the ore rule's, then the data's), then the Rich ones. */
    static List<WorksView> works(String op) {
        List<ViewerRecipes.WorksRecipe> rows = new ArrayList<>();
        if (op.equals("crush")) rows.addAll(oreCrush());
        rows.addAll(ViewerRecipes.works(RelicContent.processes(), op));
        rows.sort(Comparator.comparing(ViewerRecipes.WorksRecipe::rich)); // stable: keeps each half's order
        List<WorksView> out = new ArrayList<>();
        for (ViewerRecipes.WorksRecipe r : rows) {
            WorksView v = view(r);
            if (v != null) out.add(v);
        }
        return out;
    }

    /** One crush row per metal: every raw ore and ore block whose furnace result is that ingot (or netherite scrap). */
    private static List<ViewerRecipes.WorksRecipe> oreCrush() {
        Level level = Minecraft.getInstance().level;
        if (level == null) return List.of();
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
        List<ViewerRecipes.WorksRecipe> rows = new ArrayList<>();
        for (var e : byMetal.entrySet()) {
            List<String> ores = new ArrayList<>(e.getValue());
            ores.sort(Comparator.comparing((String s) -> !s.contains("raw_")).thenComparing(s -> s)); // raw ore first
            rows.addAll(ViewerRecipes.oreCrush(ores, e.getKey()));
        }
        return rows;
    }

    private static WorksView view(ViewerRecipes.WorksRecipe r) {
        List<ItemStack> inputs = new ArrayList<>();
        for (String in : r.inputs()) inputs.addAll(stacks(in, r.count()));
        if (inputs.isEmpty()) return null;
        List<ItemStack> outputs = new ArrayList<>();
        List<String> chances = new ArrayList<>();
        for (ViewerRecipes.Out o : r.outputs()) {
            Item item = item(o.item());
            if (item == null) return null;
            outputs.add(o.source().isEmpty() ? new ItemStack(item, o.count()) : GritItem.of(item, o.source(), o.count()));
            chances.add(o.chanceLabel());
        }
        return new WorksView(r.op(), r.rich(), inputs, outputs, chances);
    }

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

    private static Item item(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !ForgeRegistries.ITEMS.containsKey(rl)) return null;
        Item item = ForgeRegistries.ITEMS.getValue(rl);
        return item == null || item == Items.AIR ? null : item;
    }

    private static String id(Item item) {
        ResourceLocation rl = ForgeRegistries.ITEMS.getKey(item);
        return rl == null ? null : rl.toString();
    }
}
