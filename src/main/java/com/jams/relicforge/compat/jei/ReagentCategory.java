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
import java.util.ArrayList;

/**
 * Reagents: the item, the pestle, a bar per aspect, its element and toxicity. Only a player who has put the reagent in
 * a brew (or watched a crewmate do it) sees anything but the item: the rest reads "?" (client.alchemy.ClientReagents).
 * Drawn at draw time, so it works the same in JEI and in EMI.
 */
final class ReagentCategory extends CardCategory<Views.Reagent> {
    static final RecipeType<Views.Reagent> TYPE = new RecipeType<>(RelicForge.id("reagent"), Views.Reagent.class);

    ReagentCategory(IGuiHelper gui, ItemStack icon) {
        super(gui, TYPE, Component.translatable("block.relicforge.athanor"), icon, ViewerCard.REAGENT_W, ViewerCard.REAGENT_H);
    }

    private static boolean known(Views.Reagent r) {
        return com.jams.relicforge.client.alchemy.ClientReagents.knows(r.id());
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Views.Reagent recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, ViewerCard.IN_X, ViewerCard.IN_Y).addItemStack(recipe.item());
    }

    @Override
    public void draw(Views.Reagent recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics g, double mouseX, double mouseY) {
        List<ViewerCard.AspectRow> rows = new ArrayList<>();
        for (int i = 0; i < recipe.aspects().size(); i++) rows.add(new ViewerCard.AspectRow(recipe.aspects().get(i), recipe.shares().get(i)));
        int element = recipe.element().isEmpty() ? -1 : com.jams.relicforge.core.element.ElementBook.color(recipe.element()) & 0xFFFFFF;
        ViewerCard.reagent(painter(g), rows, known(recipe), element, recipe.toxicity(),
                com.jams.relicforge.core.viewer.ViewerRecipes.MAX_TOXICITY, tick());
    }

    @Override
    public List<Component> getTooltipStrings(Views.Reagent recipe, IRecipeSlotsView recipeSlotsView, double mouseX, double mouseY) {
        boolean known = known(recipe);
        if (!known && (ViewerCard.overAspects(mouseX, mouseY) || ViewerCard.overChip(mouseX, mouseY)
                || ViewerCard.overToxicity(mouseX, mouseY, com.jams.relicforge.core.viewer.ViewerRecipes.MAX_TOXICITY)))
            return List.of(Component.translatable("jei.relicforge.reagent_unknown"));
        if (!known) return List.of();
        if (ViewerCard.overChip(mouseX, mouseY))
            return List.of(recipe.element().isEmpty() ? Component.translatable("jei.relicforge.no_element")
                    : Component.literal(com.jams.relicforge.core.element.ElementBook.name(recipe.element())));
        if (ViewerCard.overToxicity(mouseX, mouseY, com.jams.relicforge.core.viewer.ViewerRecipes.MAX_TOXICITY))
            return List.of(Component.translatable("jei.relicforge.toxicity", recipe.toxicity()));
        return List.of();
    }
}
