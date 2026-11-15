package mezz.jei.api.registration;

import java.util.List;
import mezz.jei.api.recipe.RecipeType;

public interface IRecipeRegistration {
    <T> void addRecipes(RecipeType<T> recipeType, List<T> recipes);
}
