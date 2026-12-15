package com.jams.relicforge.city.goods;

import com.jams.relicforge.registry.ModRecipes;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Duct tape and a worn tool, weapon or piece of armour in the grid (thread D): the piece comes back with a tenth of its
 * wear mended, and the roll stays in the grid one use lighter ({@link DuctTapeItem#getCraftingRemainingItem}).
 */
public class TapeMendRecipe extends CustomRecipe {
    public TapeMendRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer grid, Level level) {
        return worn(grid) != null;
    }

    private static ItemStack worn(CraftingContainer grid) {
        ItemStack piece = null;
        boolean tape = false;
        for (int i = 0; i < grid.getContainerSize(); i++) {
            ItemStack s = grid.getItem(i);
            if (s.isEmpty()) continue;
            if (s.getItem() instanceof DuctTapeItem) {
                if (tape) return null;
                tape = true;
            } else if (piece == null && s.isDamageableItem() && s.isDamaged() && s.getCount() == 1) {
                piece = s;
            } else {
                return null;
            }
        }
        return tape ? piece : null;
    }

    @Override
    public ItemStack assemble(CraftingContainer grid, RegistryAccess access) {
        ItemStack piece = worn(grid);
        if (piece == null) return ItemStack.EMPTY;
        ItemStack out = piece.copy();
        out.setDamageValue(Math.max(0, out.getDamageValue() - mend(out.getMaxDamage())));
        return out;
    }

    /** Wear a strip of tape takes off: a tenth of the piece's durability, at least one. */
    public static int mend(int max) {
        return Math.max(1, max / 10);
    }

    @Override
    public boolean canCraftInDimensions(int w, int h) {
        return w * h >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.TAPE_MEND.get();
    }
}
