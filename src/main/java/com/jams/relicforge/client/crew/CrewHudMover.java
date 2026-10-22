package com.jams.relicforge.client.crew;

import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.guide.GuiCanvas;
import com.jams.relicforge.core.ui.ForgeFrame;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;

/**
 * Placing the Crew frames (from the Crew page's Move button): drag them anywhere on the screen. Sample frames stand in
 * when nobody else is in the Crew. Saved to the client config ({@code crewX}, {@code crewY}) on letting go; Escape goes
 * back to the Crew page, R puts them back on the left edge.
 */
public final class CrewHudMover extends Screen {
    @Nullable
    private final Screen back;
    /** Where in the block the drag took hold, or null while not dragging. */
    @Nullable
    private int[] grip;

    public CrewHudMover(@Nullable Screen back) {
        super(Component.translatable("screen.relicforge.crew.move"));
        this.back = back;
    }

    @Override
    protected void init() {
        CrewHud.previewing = true;
    }

    @Override
    public void removed() {
        CrewHud.previewing = false;
    }

    @Override
    public void onClose() {
        CrewHud.previewing = false;
        if (minecraft != null) minecraft.setScreen(back);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int[] block() {
        return CrewHud.block(CrewHud.frameCount(minecraft), width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        GuiCanvas c = GuiCanvas.fills(g);
        int[] b = block();
        boolean over = grip != null || inside(b, mx, my);
        // The block's outline, brass while it can be (or is being) moved.
        ForgeFrame.outline(c::fill, b[0] - 2, b[1] - 2, b[2] + 4, b[3] + 4, over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.BRASS_DARK);
        CrewHud.frames(minecraft, g, width, height);
        Component hint = Component.translatable("screen.relicforge.crew.move.hint");
        int hw = font.width(hint) + 12;
        int hx = width / 2 - hw / 2, hy = height - 64;
        ForgeFrame.plaque(c::fill, hx, hy, hw, 14, ForgeFrame.BRASS);
        g.drawString(font, hint, hx + 6, hy + 3, ForgeFrame.INK, false);
        super.render(g, mx, my, pt);
    }

    private static boolean inside(int[] b, double mx, double my) {
        return mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int[] b = block();
        if (button == 0 && inside(b, mx, my)) {
            grip = new int[]{(int) mx - b[0], (int) my - b[1]};
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (grip == null) return super.mouseDragged(mx, my, button, dx, dy);
        int[] b = block();
        // Back from the block's top-left to the shares the HUD lays it out by (it keeps 4 px off every edge).
        double roomX = Math.max(1, width - b[2] - 8), roomY = Math.max(1, height - b[3] - 8);
        double x = (mx - grip[0] - 4) / roomX, y = (my - grip[1] - 4) / roomY;
        ClientConfig.setCrewPositionLive(x, y);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (grip != null) {
            grip = null;
            double[] at = ClientConfig.crewPosition();
            ClientConfig.setCrewPosition(at[0], at[1]);
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_R) {
            ClientConfig.setCrewPosition(0.0, 0.4);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
