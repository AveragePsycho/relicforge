package mezz.jei.api.recipe;

import net.minecraft.resources.ResourceLocation;

public final class RecipeType<T> {
    public static <T> RecipeType<T> create(String nameSpace, String path, Class<? extends T> recipeClass) {
        return new RecipeType<>(new ResourceLocation(nameSpace, path), recipeClass);
    }

    public RecipeType(ResourceLocation uid, Class<? extends T> recipeClass) {}

    public ResourceLocation getUid() { return null; }

    public Class<? extends T> getRecipeClass() { return null; }
}
