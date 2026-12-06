package com.jams.relicforge.compat.jei;

import com.jams.relicforge.core.viewer.ViewerCard;
import mezz.jei.api.gui.ITickTimer;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * What every Relicforge category shares (create-tier plan 02): a blank JEI background the card is drawn over (all the
 * look is core.viewer.ViewerCard's), the station's name, its icon, and the 40-tick loop the cards animate on.
 */
abstract class CardCategory<T> implements IRecipeCategory<T> {
    private final RecipeType<T> type;
    private final Component title;
    private final IDrawable background, icon;
    private final ITickTimer timer;
    protected final int width, height;

    CardCategory(IGuiHelper gui, RecipeType<T> type, Component title, ItemStack icon, int width, int height) {
        this.type = type;
        this.title = title;
        this.width = width;
        this.height = height;
        this.background = gui.createBlankDrawable(width, height);
        this.icon = gui.createDrawableItemStack(icon);
        this.timer = gui.createTickTimer(ViewerCard.LOOP, ViewerCard.LOOP - 1, false);
    }

    @Override
    public RecipeType<T> getRecipeType() {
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
        return height;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    protected int tick() {
        return timer.getValue();
    }

    /** The card's painter on JEI's GUI graphics: fills, and words in the game's font with no shadow. */
    protected static ViewerCard.Painter painter(GuiGraphics g) {
        Font font = Minecraft.getInstance().font;
        return new ViewerCard.Painter() {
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
        };
    }
}
