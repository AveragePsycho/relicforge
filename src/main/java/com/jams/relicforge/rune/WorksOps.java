package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.ProcessBook;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.item.GritItem;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.Tags;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * What each module does to one item (Runeworks): data recipes first (core.rune.works.ProcessBook), then the generic
 * ore rules, so any metal a furnace smelts goes through the chain with no data: crush a raw ore or ore block to grit,
 * wash grit, sift its slurry, smelt grit back to the metal. Anything a module can't work passes through it.
 */
final class WorksOps {
    private WorksOps() {}

    static final Random RNG = new Random();

    /**
     * What working one item comes to: what comes out, Mana spent (negative: made, a Kiln burning a shard), and heat
     * used (negative: banked).
     */
    record Outcome(List<ItemStack> out, double mana, int heat) {
        static Outcome of(List<ItemStack> out, double mana) {
            return new Outcome(out, mana, 0);
        }
    }

    /** What {@code kind} makes of {@code one}, or null when it can't work it (it passes through). */
    static Outcome work(ServerLevel level, ModuleKind kind, ItemStack one) {
        ProcessBook book = RelicContent.processes();
        return switch (kind) {
            case CRUSH -> {
                ProcessBook.Recipe r = book.find("crush", in -> matches(in, one));
                if (r != null) yield Outcome.of(outputs(r.outputs()), WorksRules.manaPerItem(kind));
                String metal = oreMetal(level, one);
                if (metal == null) yield null;
                yield Outcome.of(List.of(GritItem.of(ModItems.GRIT.get(), metal, WorksRules.roll(WorksRules.CRUSH_YIELD, RNG))),
                        WorksRules.manaPerItem(kind));
            }
            case WASH -> {
                String source = one.is(ModItems.GRIT.get()) ? GritItem.source(one) : null;
                if (source != null) {
                    List<ItemStack> out = new ArrayList<>();
                    out.add(GritItem.of(ModItems.WASHED_GRIT.get(), source, WorksRules.roll(WorksRules.WASH_YIELD, RNG)));
                    if (RNG.nextDouble() < WorksRules.SLURRY_CHANCE) out.add(GritItem.of(ModItems.SLURRY.get(), source, 1));
                    yield Outcome.of(out, WorksRules.manaPerItem(kind));
                }
                ProcessBook.Recipe r = book.find("wash", in -> matches(in, one));
                yield r == null ? null : Outcome.of(outputs(r.outputs()), WorksRules.manaPerItem(kind));
            }
            case SIFT -> {
                String source = one.is(ModItems.SLURRY.get()) ? GritItem.source(one) : null;
                if (source != null) yield Outcome.of(outputs(book.byproducts(source)), WorksRules.manaPerItem(kind));
                ProcessBook.Recipe r = book.find("sift", in -> matches(in, one));
                yield r == null ? null : Outcome.of(outputs(r.outputs()), WorksRules.manaPerItem(kind));
            }
            case KILN -> kiln(level, one);
            case CISTERN, ANCHOR -> null;
        };
    }

    /**
     * A Kiln's: shards, relics and data fuels burn into Mana; anything a furnace smelts is smelted, on banked heat if
     * there's enough, else on Mana; plain fuel (coal, logs that won't smelt, lava) banks heat.
     */
    private static Outcome kiln(ServerLevel level, ItemStack one) {
        double mana = burnMana(one);
        if (mana > 0) return new Outcome(List.of(), -mana, 0);
        Optional<SmeltingRecipe> recipe = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, new SimpleContainer(one), level);
        if (recipe.isPresent()) {
            ItemStack result = recipe.get().assemble(new SimpleContainer(one), level.registryAccess());
            if (!result.isEmpty()) return new Outcome(List.of(result.copy()), WorksRules.KILN_MANA_SMELT, WorksRules.SMELT_HEAT);
        }
        int burn = ForgeHooks.getBurnTime(one, RecipeType.SMELTING);
        if (burn > 0) {
            ItemStack left = one.getCraftingRemainingItem();
            return new Outcome(left.isEmpty() ? List.of() : List.of(left), 0, -burn);
        }
        return null;
    }

    /** Mana a Kiln makes burning {@code one}: a shard or relic by its rarity, else the burn data's. */
    static double burnMana(ItemStack one) {
        if (one.getItem() instanceof RelicShardItem) {
            return RelicShardItem.rarity(one).map(r -> WorksRules.SHARD_MANA[r.ordinal()]).orElse(0.0);
        }
        if (one.getItem() instanceof RelicItem) {
            return RelicNbt.fromStack(one).map(g -> WorksRules.relicMana(g.rarity().ordinal())).orElse(0.0);
        }
        ProcessBook.Fuel f = RelicContent.processes().fuel(in -> matches(in, one));
        return f == null ? 0 : f.mana();
    }

    /**
     * The metal a raw ore or ore block smelts to (its id), when it's an ore whose furnace result is an ingot (or
     * netherite scrap); else null. Gems and dusts aren't ground: their ores have Fortune.
     */
    static String oreMetal(ServerLevel level, ItemStack one) {
        if (!one.is(Tags.Items.RAW_MATERIALS) && !one.is(Tags.Items.ORES)) return null;
        Optional<SmeltingRecipe> recipe = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, new SimpleContainer(one), level);
        if (recipe.isEmpty()) return null;
        ItemStack result = recipe.get().assemble(new SimpleContainer(one), level.registryAccess());
        if (result.isEmpty() || !(result.is(Tags.Items.INGOTS) || result.is(Items.NETHERITE_SCRAP))) return null;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(result.getItem());
        return id == null ? null : id.toString();
    }

    /** Whether a data input ("ns:item" or "#ns:tag") names {@code stack}. */
    static boolean matches(String input, ItemStack stack) {
        if (input.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(input.substring(1));
            return tag != null && stack.is(TagKey.create(Registries.ITEM, tag));
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && id.toString().equals(input);
    }

    /** The outputs, rolled, as stacks (any naming an unknown item left out). */
    static List<ItemStack> outputs(List<WorksRules.Output> outs) {
        List<ItemStack> out = new ArrayList<>();
        for (WorksRules.Output o : WorksRules.rolled(outs, RNG)) {
            ResourceLocation id = ResourceLocation.tryParse(o.item());
            Item item = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
            if (item == null || item == Items.AIR) continue;
            out.add(new ItemStack(item, o.count()));
        }
        return out;
    }
}
