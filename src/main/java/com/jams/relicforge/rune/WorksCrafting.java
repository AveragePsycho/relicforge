package com.jams.relicforge.rune;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The crafting table's answers the works need (Runeworks step 3), looked up once per item and kept: what nine (or
 * four) of an item compact to, for the Press and for melting nuggets; and what one of an item breaks into, for the
 * Mould casting nuggets. Forgotten when the server stops and when data packs reload.
 */
public final class WorksCrafting {
    private WorksCrafting() {}

    private static final Map<Item, ItemStack> NINE = new HashMap<>(), FOUR = new HashMap<>(), ONE = new HashMap<>();

    /** What a full {@code side} by {@code side} grid of {@code item} crafts to (empty for nothing). */
    static ItemStack compact(ServerLevel level, Item item, int side) {
        Map<Item, ItemStack> cache = side == 3 ? NINE : FOUR;
        return cache.computeIfAbsent(item, i -> {
            TransientCraftingContainer grid = grid(side);
            for (int k = 0; k < side * side; k++) grid.setItem(k, new ItemStack(i));
            return craft(level, grid);
        }).copy();
    }

    /** What one {@code item} alone on the grid crafts to (an ingot's nine nuggets), or empty. */
    static ItemStack loosen(ServerLevel level, Item item) {
        return ONE.computeIfAbsent(item, i -> {
            TransientCraftingContainer grid = grid(3);
            grid.setItem(4, new ItemStack(i));
            return craft(level, grid);
        }).copy();
    }

    private static ItemStack craft(ServerLevel level, TransientCraftingContainer grid) {
        Optional<CraftingRecipe> r = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level);
        return r.map(recipe -> recipe.assemble(grid, level.registryAccess())).orElse(ItemStack.EMPTY);
    }

    private static TransientCraftingContainer grid(int side) {
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override
            public ItemStack quickMoveStack(Player player, int slot) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(Player player) {
                return false;
            }
        }, side, side);
    }

    public static void clear() {
        NINE.clear();
        FOUR.clear();
        ONE.clear();
    }
}
