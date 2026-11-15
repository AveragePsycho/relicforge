package mezz.jei.api.gui.drawable;

import net.minecraft.client.gui.GuiGraphics;

public interface IDrawable {
    int getWidth();

    int getHeight();

    void draw(GuiGraphics guiGraphics, int xOffset, int yOffset);
}
