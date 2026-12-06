package com.jams.relicforge.compat.jei;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.viewer.ViewerCard;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Grit in a furnace: grit, washed grit, dust and purified dust of one metal smelt back to that metal. Stands in for the
 * two grit recipes, which JEI's furnace pages would show as "any grit to an iron ingot" (they're hidden there).
 */
final class GritCategory extends CardCategory<Views.Grit> {
    static final RecipeType<Views.Grit> TYPE = new RecipeType<>(RelicForge.id("grit"), Views.Grit.class);

    GritCategory(IGuiHelper gui, ItemStack icon) {
        super(gui, TYPE, Component.translatable("jei.relicforge.grit"), icon, ViewerCard.GRIT_W, ViewerCard.GRIT_H);
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Views.Grit recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, ViewerCard.IN_X, ViewerCard.IN_Y).addItemStacks(recipe.inputs());
        builder.addSlot(RecipeIngredientRole.OUTPUT, ViewerCard.GRIT_OUT_X, ViewerCard.IN_Y).addItemStack(recipe.output());
    }

    @Override
    public void draw(Views.Grit recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        ViewerCard.grit(painter(g), tick());
    }
}
