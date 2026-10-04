package com.jams.relicforge.client.workshop;

import com.jams.relicforge.client.guide.GuiCanvas;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The workshop's emblem on screen: {@link com.jams.relicforge.core.guide.AnvilArt} (which holds the
 * pixel art and its sparks, so the Smith's Guide can draw it offline too) drawn with a GuiGraphics.
 * Call {@link #tick} twenty times a second and {@link #strike} on a hit.
 */
public final class AnvilArt {
    public static final int W = com.jams.relicforge.core.guide.AnvilArt.W, H = com.jams.relicforge.core.guide.AnvilArt.H;

    private final com.jams.relicforge.core.guide.AnvilArt art = new com.jams.relicforge.core.guide.AnvilArt();

    public void tick() {
        art.tick();
    }

    /** A hammer blow: sparks (more for a harder hit), the anvil jolts and flashes, the hammer falls. */
    public void strike(float power) {
        art.strike(power);
    }

    /**
     * @param time   ticks plus the partial tick, for the animation
     * @param billet the hot work's colour on the face (0xRRGGBB), or -1 for none
     * @param hammer whether to draw the hammer that falls on a strike
     */
    public void draw(GuiGraphics g, int x, int y, int scale, float time, int billet, boolean hammer) {
        art.draw(GuiCanvas.fills(g), x, y, scale, time, billet, hammer);
    }
}
