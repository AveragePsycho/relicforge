package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.recipe.GritBlastingRecipe;
import com.jams.relicforge.recipe.GritSmeltingRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Recipe serializers (Runeworks: grit smelts to its own metal). */
public final class ModRecipes {
    private ModRecipes() {}

    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, RelicForge.MODID);

    public static final RegistryObject<RecipeSerializer<GritSmeltingRecipe>> GRIT_SMELTING = SERIALIZERS.register("grit_smelting",
            GritSmeltingRecipe.Serializer::new);
    public static final RegistryObject<RecipeSerializer<GritBlastingRecipe>> GRIT_BLASTING = SERIALIZERS.register("grit_blasting",
            GritBlastingRecipe.Serializer::new);
    /** Thread D: duct tape mends a tenth of a worn piece's wear in the crafting grid. */
    public static final RegistryObject<RecipeSerializer<com.jams.relicforge.city.goods.TapeMendRecipe>> TAPE_MEND = SERIALIZERS.register("tape_mend",
            () -> new net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer<>(com.jams.relicforge.city.goods.TapeMendRecipe::new));
}
