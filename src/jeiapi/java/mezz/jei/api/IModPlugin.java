package mezz.jei.api;

import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;

public interface IModPlugin {
    ResourceLocation getPluginUid();

    default void registerItemSubtypes(ISubtypeRegistration registration) {}

    default void registerCategories(IRecipeCategoryRegistration registration) {}

    default void registerRecipes(IRecipeRegistration registration) {}

    default void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {}

    default void onRuntimeAvailable(IJeiRuntime jeiRuntime) {}

    default void onRuntimeUnavailable() {}
}
