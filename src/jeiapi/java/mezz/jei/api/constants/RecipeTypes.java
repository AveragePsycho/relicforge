package mezz.jei.api.constants;

import mezz.jei.api.recipe.RecipeType;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;

public final class RecipeTypes {
    public static final RecipeType<SmeltingRecipe> SMELTING = RecipeType.create("minecraft", "smelting", SmeltingRecipe.class);
    public static final RecipeType<BlastingRecipe> BLASTING = RecipeType.create("minecraft", "blasting", BlastingRecipe.class);

    private RecipeTypes() {}
}
