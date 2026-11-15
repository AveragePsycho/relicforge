package com.jams.relicforge.compat.jei;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.viewer.ViewerCard;
import mezz.jei.api.gui.ITickTimer;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * A Runeworks module's category: the input in a slot cut into walnut, the rune-cut groove lighting towards the outputs,
 * each output's chance under it, and a small Rich flask on the module's Deed III rows. All of it is drawn by
 * core.viewer.ViewerCard, the same code the offline preview runs.
 */
final class WorksCategory implements IRecipeCategory<WorksView> {
    static final RecipeType<WorksView> CRUSH = new RecipeType<>(RelicForge.id("works_crush"), WorksView.class);

    private final RecipeType<WorksView> type;
    private final Component title;
    private final IDrawable background, icon;
    private final ITickTimer timer;
    private final int width;

    WorksCategory(IGuiHelper gui, RecipeType<WorksView> type, String titleKey, ItemStack iconStack, List<WorksView> rows) {
        this.type = type;
        this.title = Component.translatable(titleKey);
        int most = 1;
        for (WorksView r : rows) most = Math.max(most, r.outputs().size());
        this.width = ViewerCard.width(most);
        this.background = gui.createBlankDrawable(width, ViewerCard.H);
        this.icon = gui.createDrawableItemStack(iconStack);
        this.timer = gui.createTickTimer(ViewerCard.LOOP, ViewerCard.LOOP - 1, false);
    }

    @Override
    public RecipeType<WorksView> getRecipeType() {
        return type;
    }

    @Override
    public Component getTitle() {
        return title;
    }

    @Override
    public IDrawable getBackground() {
        return background;
    }

    // Newer JEI asks for the size directly; older builds take it from the background. No @Override: either way compiles.
    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return ViewerCard.H;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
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
        Font font = Minecraft.getInstance().font;
        ViewerCard.works(new ViewerCard.Painter() {
            @Override
            public void fill(int x0, int y0, int x1, int y1, int argb) {
                g.fill(x0, y0, x1, y1, argb);
            }

            @Override
            public void text(String s, int x, int y, int argb) {
                g.drawString(font, s, x, y, argb, false);
            }

            @Override
            public int width(String s) {
                return font.width(s);
            }
        }, width, recipe.chances(), recipe.rich(), timer.getValue());
    }

    @Override
    public List<Component> getTooltipStrings(WorksView recipe, IRecipeSlotsView recipeSlotsView, double mouseX, double mouseY) {
        if (recipe.rich() && ViewerCard.overRich(mouseX, mouseY)) return List.of(Component.translatable("jei.relicforge.rich"));
        return List.of();
    }
}
