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

/** Casting: the kiln's melt and how many units it takes, poured into a mold (or the Basin), and what comes out. */
final class CastCategory extends CardCategory<Views.Cast> {
    static final RecipeType<Views.Cast> TYPE = new RecipeType<>(RelicForge.id("casting"), Views.Cast.class);

    CastCategory(IGuiHelper gui, ItemStack icon) {
        super(gui, TYPE, Component.translatable("block.relicforge.casting_table"), icon, ViewerCard.CAST_W, ViewerCard.CAST_H);
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Views.Cast recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, ViewerCard.CAST_MOLD_X, ViewerCard.IN_Y).addItemStack(recipe.shape());
        builder.addSlot(RecipeIngredientRole.OUTPUT, ViewerCard.CAST_OUT_X, ViewerCard.IN_Y).addItemStacks(recipe.outputs());
    }

    @Override
    public void draw(Views.Cast recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        ViewerCard.cast(painter(g), com.jams.relicforge.core.viewer.ViewerRecipes.MOLTEN, recipe.units(), tick());
    }

    @Override
    public List<Component> getTooltipStrings(Views.Cast recipe, IRecipeSlotsView recipeSlotsView, double mouseX, double mouseY) {
        if (ViewerCard.overUnits(mouseX, mouseY)) return List.of(Component.translatable("jei.relicforge.cast_units", recipe.units()));
        return List.of();
    }
}
