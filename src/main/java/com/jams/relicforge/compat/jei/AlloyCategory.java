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
 * The named alloys this player has made: a slot per part with its share, the melts running into the alloy's pool.
 * Rows are added at run time as the player makes them (RelicforgeJeiPlugin), the Smith's Guide's own rule.
 */
final class AlloyCategory extends CardCategory<Views.Alloy> {
    static final RecipeType<Views.Alloy> TYPE = new RecipeType<>(RelicForge.id("kiln_alloy"), Views.Alloy.class);

    AlloyCategory(IGuiHelper gui, ItemStack icon, int mostParts) {
        super(gui, TYPE, Component.translatable("jei.relicforge.kiln_alloy"), icon, ViewerCard.alloyWidth(mostParts), ViewerCard.ALLOY_H);
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Views.Alloy recipe, IFocusGroup focuses) {
        for (int i = 0; i < recipe.parts().size(); i++)
            builder.addSlot(RecipeIngredientRole.INPUT, ViewerCard.alloyX(i), ViewerCard.ALLOY_SLOT_Y).addItemStacks(recipe.parts().get(i));
    }

    @Override
    public void draw(Views.Alloy recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        ViewerCard.alloy(painter(g), recipe.name(), recipe.tint(), recipe.tints(), recipe.shares(), tick());
    }

    @Override
    public List<Component> getTooltipStrings(Views.Alloy recipe, IRecipeSlotsView recipeSlotsView, double mouseX, double mouseY) {
        if (ViewerCard.overShare(mouseX, mouseY, recipe.parts().size())) return List.of(Component.translatable("jei.relicforge.alloy_share"));
        return List.of();
    }
}
