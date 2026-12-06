package mezz.jei.api.recipe;

import java.util.Collection;
import java.util.List;

public interface IRecipeManager {
    <T> void addRecipes(RecipeType<T> recipeType, List<T> recipes);

    <T> void hideRecipes(RecipeType<T> recipeType, Collection<T> recipes);
}
