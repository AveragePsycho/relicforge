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

/** The kiln melting things: the item, the fire, the pool of melt in its colour, and the heat it needs. */
final class MeltCategory extends CardCategory<Views.Melt> {
    static final RecipeType<Views.Melt> TYPE = new RecipeType<>(RelicForge.id("kiln_melt"), Views.Melt.class);
    private final int maxHeat;

    MeltCategory(IGuiHelper gui, ItemStack icon, int maxHeat) {
        super(gui, TYPE, Component.translatable("jei.relicforge.kiln_melt"), icon, ViewerCard.MELT_W, ViewerCard.MELT_H);
        this.maxHeat = maxHeat;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Views.Melt recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, ViewerCard.IN_X, ViewerCard.IN_Y).addItemStacks(recipe.inputs());
    }

    @Override
    public void draw(Views.Melt recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        ViewerCard.melt(painter(g), recipe.tint(), recipe.heat(), maxHeat, tick());
    }

    @Override
    public List<Component> getTooltipStrings(Views.Melt recipe, IRecipeSlotsView recipeSlotsView, double mouseX, double mouseY) {
        if (!ViewerCard.overHeat(mouseX, mouseY, maxHeat)) return List.of();
        return List.of(Component.translatable(recipe.heat() >= maxHeat ? "jei.relicforge.heat_lava" : "jei.relicforge.heat", recipe.heat(), maxHeat));
    }
}
