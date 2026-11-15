package mezz.jei.api.gui.builder;

import mezz.jei.api.recipe.RecipeIngredientRole;

public interface IRecipeLayoutBuilder {
    IRecipeSlotBuilder addSlot(RecipeIngredientRole role, int x, int y);
}
