package com.jams.relicforge.mixin.compat;

import com.jams.relicforge.compat.create.CreateBrews;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import net.minecraft.world.item.crafting.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mixer brews (Create integration, design C8 A): Create's Basin works its recipes in {@code BasinRecipe.apply}, from
 * fixed ingredients to fixed results. A brew is rolled from whatever reagents are in the Basin, so the one Relicforge
 * mixing recipe ({@link CreateBrews#RECIPE}) is worked here by {@link CreateBrews#brew} instead. Only applies with
 * Create installed ({@code @Pseudo}); checked against Create 6.0.8 for 1.20.1.
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.processing.basin.BasinRecipe", remap = false)
public abstract class CreateBasinBrewMixin {
    @Inject(method = "apply(Lcom/simibubi/create/content/processing/basin/BasinBlockEntity;Lnet/minecraft/world/item/crafting/Recipe;Z)Z",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void relicforge$brew(BasinBlockEntity basin, Recipe<?> recipe, boolean test, CallbackInfoReturnable<Boolean> cir) {
        if (CreateBrews.RECIPE.equals(recipe.getId())) cir.setReturnValue(CreateBrews.brew(basin, test));
    }
}
