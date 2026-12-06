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
 * A Runeworks module's category: the input in a slot cut into walnut, the rune-cut groove lighting towards the outputs,
 * each output's chance under it, and a small Rich flask on the module's Deed III rows. All of it is drawn by
 * core.viewer.ViewerCard, the same code the offline preview runs.
 */
final class WorksCategory extends CardCategory<WorksView> {
    static RecipeType<WorksView> type(String op) {
        return new RecipeType<>(RelicForge.id("works_" + op), WorksView.class);
    }

    WorksCategory(IGuiHelper gui, RecipeType<WorksView> type, Component title, ItemStack icon, List<WorksView> rows) {
        super(gui, type, title, icon, ViewerCard.width(most(rows)), ViewerCard.H);
    }

    private static int most(List<WorksView> rows) {
        int most = 1;
        for (WorksView r : rows) most = Math.max(most, r.outputs().size());
        return most;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, WorksView recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, ViewerCard.IN_X, ViewerCard.IN_Y).addItemStacks(recipe.inputs());
        List<ItemStack> outs = recipe.outputs();
        for (int i = 0; i < outs.size(); i++)
            builder.addSlot(RecipeIngredientRole.OUTPUT, ViewerCard.outX(i), ViewerCard.OUT_Y).addItemStack(outs.get(i));
    }

    @Override
    public void draw(WorksView recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        ViewerCard.works(painter(g), width, recipe.chances(), recipe.rich(), tick());
    }

    @Override
    public List<Component> getTooltipStrings(WorksView recipe, IRecipeSlotsView recipeSlotsView, double mouseX, double mouseY) {
        if (recipe.rich() && ViewerCard.overRich(mouseX, mouseY)) return List.of(Component.translatable("jei.relicforge.rich"));
        return List.of();
    }
}
