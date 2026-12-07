package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.alchemy.Lab;
import com.jams.relicforge.core.rune.works.FocusTable;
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
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * What each module does to one item (Runeworks): data recipes first (core.rune.works.ProcessBook), then the generic
 * ore rules, so any metal a furnace smelts goes through the chain with no data: crush a raw ore or ore block to grit,
 * wash grit, sift its slurry, mill washed grit to dust, purify it in a Cauldron, smelt any of them back to the metal
 * or melt them. A focus's element bends each (core.rune.works.FocusTable). Anything a module can't work passes through.
 */
final class WorksOps {
    private WorksOps() {}

    static final Random RNG = new Random();

    /** Purifiers for a Cauldron: one purifies {@link WorksRules#PURIFY_CHARGES} grit (an earth essence shard does too). */
    static final TagKey<Item> PURIFIERS = TagKey.create(Registries.ITEM, new ResourceLocation("relicforge", "works/purifiers"));

    /** What a module brings to working one item: its kind and tier, its focus's bend, whether it's warm, and its state. */
    record Ctx(ServerLevel level, ModuleKind kind, int tier, FocusTable.Bend bend, boolean heated, ModuleState m, int deed) {
        /** Both deeds at once (a module with no writ-language writ): its own craft, else the data's recipes. */
        Ctx(ServerLevel level, ModuleKind kind, int tier, FocusTable.Bend bend, boolean heated, ModuleState m) {
            this(level, kind, tier, bend, heated, m, -1);
        }
    }

    /** Kinds with a craft of their own besides the data's recipes: their Deed I is that craft, their Deed II the recipes. */
    private static final java.util.Set<ModuleKind> OWN_CRAFT = java.util.EnumSet.of(ModuleKind.CRUSH, ModuleKind.WASH, ModuleKind.SIFT,
            ModuleKind.MILL, ModuleKind.PRESS);

    /** The data's recipe for {@code one}, unless the deed being done is the module's own craft. */
    private static ProcessBook.Recipe find(Ctx c, ProcessBook book, String process, ItemStack one) {
        if (c.deed() == 0 && OWN_CRAFT.contains(c.kind())) return null;
        return book.find(process, in -> matches(in, one));
    }

    /**
     * What working one item comes to: what comes out, Mana spent (negative: made, a Kiln burning a shard), and heat
     * used (negative: banked); how many of the item it takes (a Press's nine), fluid it makes (into the module's made
     * tank), purifier charges it adds (negative: spends), and whether it goes into a Cauldron's pot instead.
     */
    record Outcome(List<ItemStack> out, double mana, int heat, int uses, FluidStack fluid, int charges, boolean toPot) {
        static Outcome of(List<ItemStack> out, double mana) {
            return new Outcome(out, mana, 0, 1, FluidStack.EMPTY, 0, false);
        }

        /** It would be worked, but the module is cold (a Cauldron melting with nothing hot under it). */
        static final Outcome COLD = new Outcome(List.of(), 0, 0, 0, FluidStack.EMPTY, 0, false);

        static Outcome heat(List<ItemStack> out, double mana, int heat) {
            return new Outcome(out, mana, heat, 1, FluidStack.EMPTY, 0, false);
        }
    }

    /** What the module makes of {@code one}, or null when it can't work it (it passes through). */
    static Outcome work(Ctx c, ItemStack one) {
        ProcessBook book = RelicContent.processes();
        ModuleKind kind = c.kind();
        double cost = WorksRules.manaPerItem(kind);
        // Deed III: a sideways craft of its own on the ore line, else the data's "_rich" recipes.
        if (c.deed() == 2) return rich(c, one, book, cost);
        // Deed II is the data's recipes alone.
        if (c.deed() == 1 && !OWN_CRAFT.contains(kind) && kind != ModuleKind.CHILL) return null;
        if (c.deed() == 1) {
            ProcessBook.Recipe r = book.find(kind.id, in -> matches(in, one));
            return r == null ? null : new Outcome(outputs(r.outputs(), c.bend().doubled(), 1), cost, 0, r.count(), FluidStack.EMPTY, 0, false);
        }
        return switch (kind) {
            case CRUSH -> {
                ProcessBook.Recipe r = find(c, book, "crush", one);
                if (r != null) yield Outcome.of(outputs(r.outputs(), c.bend().doubled(), 1), cost);
                String metal = oreMetal(c.level(), one);
                if (metal == null) yield null;
                if (c.bend().presmelt()) {
                    // Scorched: out comes the metal itself, one for one.
                    Item item = item(metal);
                    yield item == null ? null : Outcome.of(List.of(new ItemStack(item)), cost);
                }
                yield Outcome.of(List.of(GritItem.of(ModItems.GRIT.get(), metal, WorksRules.roll(WorksRules.CRUSH_YIELD + c.bend().yield(), RNG))), cost);
            }
            case WASH -> {
                String source = washes(c.level(), one);
                if (source != null) {
                    List<ItemStack> out = new ArrayList<>();
                    out.add(GritItem.of(ModItems.WASHED_GRIT.get(), source, WorksRules.roll(WorksRules.WASH_YIELD + c.bend().yield(), RNG)));
                    if (RNG.nextDouble() < WorksRules.SLURRY_CHANCE * c.bend().byproduct()) out.add(GritItem.of(ModItems.SLURRY.get(), source, 1));
                    yield Outcome.of(out, cost);
                }
                ProcessBook.Recipe r = find(c, book, "wash", one);
                yield r == null ? null : Outcome.of(outputs(r.outputs(), c.bend().doubled(), 1), cost);
            }
            case SIFT -> {
                String source = one.is(ModItems.SLURRY.get()) ? GritItem.source(one) : null;
                if (source != null) yield Outcome.of(outputs(book.byproducts(source), false, c.bend().byproduct()), cost);
                ProcessBook.Recipe r = find(c, book, "sift", one);
                yield r == null ? null : Outcome.of(outputs(r.outputs(), c.bend().doubled(), c.bend().byproduct()), cost);
            }
            case MILL -> {
                String source = one.is(ModItems.WASHED_GRIT.get()) ? GritItem.source(one) : null;
                if (source != null) {
                    double yield = WorksRules.MILL_YIELD[Math.max(0, Math.min(2, c.tier()))] + c.bend().yield();
                    yield Outcome.of(List.of(GritItem.of(ModItems.DUST.get(), source, WorksRules.roll(yield, RNG))), cost);
                }
                ProcessBook.Recipe r = find(c, book, "mill", one);
                yield r == null ? null : Outcome.of(outputs(r.outputs(), c.bend().doubled(), 1), cost);
            }
            case PRESS -> press(c, one, book, cost);
            case CHILL -> {
                ProcessBook.Recipe r = find(c, book, "chill", one);
                yield r == null ? null : new Outcome(outputs(r.outputs(), c.bend().doubled(), 1), cost, 0, r.count(), FluidStack.EMPTY, 0, false);
            }
            case KILN -> kiln(c, one);
            case CAULDRON -> cauldron(c, one, cost);
            // An Etcher and a Reliquary work gear in their own loops (WorksRuntime.etcher, reliquary).
            case CISTERN, ANCHOR, MOULD, STILL, ETCHER, RELIQUARY, BORE, REAPER, CONCORD, TAP, TENDER, TICKER, CONSERVATOR, GOVERNOR, GATEHOUSE, LODESTAR, ORRERY, WELLSPRING, REACTOR, SPIRE, WARD, QUICKENING, GARDEN, DEMESNE, CHOIR, BREACH, APOTHEOSIS, WITNESS -> null;
        };
    }

    /** A Press's: a data recipe first, else whatever nine (or four) of the item craft to. */
    private static Outcome press(Ctx c, ItemStack one, ProcessBook book, double cost) {
        ProcessBook.Recipe r = find(c, book, "press", one);
        if (r != null) return new Outcome(outputs(r.outputs(), c.bend().doubled(), 1), cost, 0, r.count(), FluidStack.EMPTY, 0, false);
        if (one.hasTag()) return null;
        for (int side : new int[] {3, 2}) {
            ItemStack made = WorksCrafting.compact(c.level(), one.getItem(), side);
            if (made.isEmpty() || made.getCount() != 1 || made.getItem() == one.getItem()) continue;
            // Compacting, not crafting: only what the table takes apart again (nuggets, ingots, storage blocks, hay),
            // so four planks never press into a crafting table. Anything else is the data's to add.
            ItemStack back = WorksCrafting.loosen(c.level(), made.getItem());
            if (back.getItem() != one.getItem() || back.getCount() != side * side) continue;
            return new Outcome(List.of(made), cost, 0, side * side, FluidStack.EMPTY, 0, false);
        }
        return null;
    }

    /**
     * A Cauldron's, in this order: a purifier goes in (charges); washed grit or dust with charges purifies; anything
     * metal melts (if it's warm); a reagent goes into the pot to steep. Unwashed grit spends a charge for nothing.
     */
    private static Outcome cauldron(Ctx c, ItemStack one, double cost) {
        if (purifier(one)) return new Outcome(List.of(), 0, 0, 1, FluidStack.EMPTY, WorksRules.PURIFY_CHARGES, false);
        boolean purifiable = one.is(ModItems.WASHED_GRIT.get()) || one.is(ModItems.DUST.get());
        if (c.m().charges > 0 && purifiable && GritItem.source(one) != null) {
            ItemStack pure = GritItem.of(ModItems.PURE_DUST.get(), GritItem.source(one), WorksRules.roll(WorksRules.PURIFY_YIELD + c.bend().yield(), RNG));
            return new Outcome(List.of(pure), cost, 0, 1, FluidStack.EMPTY, -1, false);
        }
        if (c.m().charges > 0 && one.is(ModItems.GRIT.get())) {
            return new Outcome(List.of(one.copy()), cost, 0, 1, FluidStack.EMPTY, -1, false);
        }
        FluidStack molten = melt(c.level(), one);
        if (molten != null) return c.heated() ? new Outcome(List.of(), cost, 0, 1, molten, 0, false) : Outcome.COLD;
        if (Lab.reagent(one).isPresent()) return new Outcome(List.of(), 0, 0, 1, FluidStack.EMPTY, 0, true);
        return null;
    }

    /** A purifier: anything the works/purifiers tag names, or a relic shard of earth. */
    static boolean purifier(ItemStack one) {
        if (one.is(PURIFIERS)) return true;
        return one.getItem() instanceof RelicShardItem && RelicShardItem.affinity(one).contains("earth");
    }

    /** What {@code one} melts to in a Cauldron (molten metal), or null when it isn't metal. */
    static FluidStack melt(ServerLevel level, ItemStack one) {
        if (one.getItem() instanceof GritItem && !one.is(ModItems.SLURRY.get())) {
            String source = GritItem.source(one);
            return source == null ? null : WorksFluids.molten(source, WorksRules.INGOT_MB);
        }
        if (one.hasTag()) return null;
        if (one.is(Tags.Items.INGOTS)) return WorksFluids.molten(id(one.getItem()), WorksRules.INGOT_MB);
        if (one.is(Tags.Items.NUGGETS)) {
            ItemStack ingot = WorksCrafting.compact(level, one.getItem(), 3);
            return ingot.is(Tags.Items.INGOTS) ? WorksFluids.molten(id(ingot.getItem()), WorksRules.NUGGET_MB) : null;
        }
        String metal = oreMetal(level, one);
        return metal == null ? null : WorksFluids.molten(metal, WorksRules.INGOT_MB);
    }

    static String id(Item item) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        return id == null ? "minecraft:air" : id.toString();
    }

    static Item item(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        Item item = rl == null ? null : ForgeRegistries.ITEMS.getValue(rl);
        return item == null || item == Items.AIR ? null : item;
    }

    /**
     * A Kiln's: shards, relics and data fuels burn into Mana; anything a furnace smelts is smelted, on banked heat if
     * there's enough, else on Mana; plain fuel (coal, logs that won't smelt, lava) banks heat.
     */
    private static Outcome kiln(Ctx c, ItemStack one) {
        ServerLevel level = c.level();
        double mana = burnMana(one) * c.bend().fuel();
        if (mana > 0) return Outcome.heat(List.of(), -mana, 0);
        Optional<SmeltingRecipe> recipe = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, new SimpleContainer(one), level);
        if (recipe.isPresent()) {
            ItemStack result = recipe.get().assemble(new SimpleContainer(one), level.registryAccess());
            if (!result.isEmpty()) return Outcome.heat(List.of(result.copy()), WorksRules.KILN_MANA_SMELT, WorksRules.SMELT_HEAT);
        }
        int burn = ForgeHooks.getBurnTime(one, RecipeType.SMELTING);
        if (burn > 0) {
            ItemStack left = one.getCraftingRemainingItem();
            return Outcome.heat(left.isEmpty() ? List.of() : List.of(left), 0, -burn);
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

    /** Create's crushed ores (Create integration): already through a crushing step, so they enter at the Wash. */
    static final TagKey<Item> CRUSHED = TagKey.create(Registries.ITEM, new ResourceLocation("create", "crushed_raw_materials"));

    /**
     * The metal a Wash washes {@code one} for: grit's own, or a Create crushed ore's (its furnace ingot), worth one grit.
     * Crushed ores aren't raw ores, so a Crush never takes them: each ore crosses one crushing step (design C2 A).
     */
    static String washes(ServerLevel level, ItemStack one) {
        if (one.is(ModItems.GRIT.get())) return GritItem.source(one);
        if (!one.is(CRUSHED)) return null;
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

    /**
     * The outputs, rolled, as stacks (any naming an unknown item left out): twice over when {@code doubled}, and each
     * chance below one times {@code chance} (a water focus's richer byproducts).
     */
    static List<ItemStack> outputs(List<WorksRules.Output> outs, boolean doubled, double chance) {
        List<ItemStack> out = new ArrayList<>();
        for (WorksRules.Output o : outs) {
            if (o.chance() < 1 && RNG.nextDouble() >= Math.min(1, o.chance() * chance)) continue;
            Item item = item(o.item());
            if (item == null) continue;
            out.add(new ItemStack(item, Math.min(64, o.count() * (doubled ? 2 : 1))));
        }
        return out;
    }

    /**
     * Deed III (design automation/writ-language, "Condensed Mana"): not more of the module's craft but a different one. A
     * Crusher grinds raw ore straight to one dust (a short line, less yield); a Washer silts grit to slurry for a Sifter.
     */
    private static Outcome rich(Ctx c, ItemStack one, ProcessBook book, double cost) {
        ProcessBook.Recipe r = book.find(c.kind().id + "_rich", in -> matches(in, one));
        if (r != null) return new Outcome(outputs(r.outputs(), c.bend().doubled(), 1), cost, 0, r.count(), FluidStack.EMPTY, 0, false);
        return switch (c.kind()) {
            case CRUSH -> {
                String metal = oreMetal(c.level(), one);
                yield metal == null ? null : Outcome.of(List.of(GritItem.of(ModItems.DUST.get(), metal, 1)), cost);
            }
            case WASH -> {
                String source = washes(c.level(), one);
                yield source == null ? null : Outcome.of(List.of(GritItem.of(ModItems.SLURRY.get(), source, 1)), cost);
            }
            default -> null;
        };
    }

    /** What a great deed turns up besides working {@code one} (WorksRules.GREAT_*): often nothing. */
    static List<ItemStack> greatByproduct(ServerLevel level, ModuleKind kind, ItemStack one) {
        ProcessBook book = RelicContent.processes();
        String source = one.getItem() instanceof GritItem ? GritItem.source(one) : null;
        switch (kind) {
            case CRUSH -> {
                String metal = oreMetal(level, one);
                if (metal != null && RNG.nextDouble() < WorksRules.GREAT_CRUSH) return outputs(book.byproducts(metal), false, 1);
            }
            case PRESS -> {
                if ((one.is(Tags.Items.SAND) || one.is(Tags.Items.GRAVEL)) && RNG.nextDouble() < WorksRules.GREAT_PRESS)
                    return List.of(new ItemStack(net.minecraft.world.item.Items.FLINT));
            }
            case WASH -> {
                String washed = washes(level, one);
                if (washed != null && RNG.nextDouble() < WorksRules.GREAT_WASH) return List.of(GritItem.of(ModItems.SLURRY.get(), washed, 1));
            }
            case MILL -> {
                if (source != null && one.is(ModItems.WASHED_GRIT.get()) && RNG.nextDouble() < WorksRules.GREAT_MILL)
                    return List.of(GritItem.of(ModItems.DUST.get(), source, 1));
            }
            case SIFT -> {
                if (source != null && one.is(ModItems.SLURRY.get())) return outputs(book.byproducts(source), false, WorksRules.GREAT_SIFT);
            }
            default -> {
            }
        }
        return List.of();
    }
}
