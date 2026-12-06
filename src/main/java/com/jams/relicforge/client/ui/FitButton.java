package com.jams.relicforge.client.ui;

import com.jams.relicforge.core.ui.ForgeFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * A button whose label always stays inside it: wrapped onto as many lines as its height holds,
 * the last one cut short with "..." if it still doesn't fit. Vanilla buttons scroll a long label
 * inside a scissor box, which breaks on our scaled screens (the box is in real pixels, the button
 * in the scaled space) and lets the text run off the button or vanish. When the label is cut,
 * {@link #truncated} says so, and the screens show the whole label as a tooltip.
 *
 * It is drawn as a brass-trimmed walnut plate (rf310), the Spatial Core's look, not vanilla's grey stone.
 */
public class FitButton extends Button {
    private List<FormattedCharSequence> lines = List.of();
    private Component laidOut;
    private int laidWidth;
    private boolean truncated;

    public FitButton(int x, int y, int width, int height, Component message, OnPress onPress) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
    }

    public boolean truncated() {
        layout();
        return truncated;
    }

    private void layout() {
        if (getMessage() == laidOut && width == laidWidth) return;
        laidOut = getMessage();
        laidWidth = width;
        Font font = Minecraft.getInstance().font;
        int room = Math.max(8, width - 8);
        int max = Math.max(1, (height - 4) / 10);
        List<FormattedCharSequence> all = font.split(getMessage(), room);
        truncated = all.size() > max;
        if (!truncated) {
            lines = all;
            return;
        }
        List<FormattedCharSequence> out = new ArrayList<>(all.subList(0, max - 1));
        // The last line: whatever of the rest fits, then "...".
        List<FormattedText> rest = font.getSplitter().splitLines(getMessage(), room, getMessage().getStyle());
        FormattedText tail = rest.get(max - 1);
        int dots = font.width("...");
        FormattedText cut = font.substrByWidth(tail, room - dots);
        out.add(Language.getInstance().getVisualOrder(FormattedText.composite(cut, FormattedText.of("..."))));
        lines = out;
    }

    /** Whether the pointer was over it last frame, so moving onto it ticks once (plan 08, house rule 3). */
    private boolean wasHovered;

    /** A press sounds through UiSounds, as every screen's presses do, at vanilla's own loudness. */
    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {
        com.jams.relicforge.client.UiSounds.click(1f, 0.25f);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (active && visible && isHovered && !wasHovered) com.jams.relicforge.client.UiSounds.hover();
        wasHovered = active && visible && isHovered;
        boolean hot = active && isHoveredOrFocused();
        int x = getX(), y = getY(), r = x + width, b = y + height;
        g.fill(x, y, r, b, ForgeFrame.EDGE);
        g.fill(x + 1, y + 1, r - 1, b - 1, !active ? com.jams.relicforge.core.ui.ForgeKit.SpatialCore.PLATE_OFF : hot ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        ForgeFrame.outline(g::fill, x + 1, y + 1, width - 2, height - 2, !active ? 0xFF3A2E22 : hot ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
        if (active) g.fill(x + 2, y + 2, r - 2, y + 3, hot ? 0x40FFE6A0 : 0x20FFFFFF);
        int a = (int) (Math.max(0, Math.min(1, alpha)) * 255) << 24;
        renderString(g, Minecraft.getInstance().font, (!active ? 0x6A6050 : hot ? 0xFFE6A0 : ForgeFrame.INK & 0xFFFFFF) | a);
    }

    @Override
    public void renderString(GuiGraphics g, Font font, int colour) {
        layout();
        int top = getY() + (height - lines.size() * 10) / 2 + 1;
        for (int i = 0; i < lines.size(); i++) {
            FormattedCharSequence line = lines.get(i);
            g.drawString(font, line, getX() + (width - font.width(line)) / 2, top + i * 10, colour);
        }
    }

    /**
     * Draws a tooltip for {@code anchor} under it (or over it, if there's no room below), kept
     * inside {@code screenW} x {@code screenH}. It never follows the mouse, so it can't cover what
     * the player is working on to the side of the button.
     */
    public static void tooltip(GuiGraphics g, Font font, Component text, int ax, int ay, int aw, int ah, int screenW, int screenH) {
        List<FormattedCharSequence> lines = font.split(text, Math.min(240, screenW - 16));
        int w = 0;
        for (FormattedCharSequence l : lines) w = Math.max(w, font.width(l));
        int bw = w + 8, bh = lines.size() * 10 + 6;
        int x = Math.max(4, Math.min(ax, screenW - bw - 4));
        int y = ay + ah + 3;
        if (y + bh > screenH - 4) y = Math.max(4, ay - bh - 3);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        // A walnut plaque with a brass edge, like the character sheet's tooltips.
        g.fill(x - 1, y - 1, x + bw + 1, y + bh + 1, ForgeFrame.EDGE);
        g.fill(x, y, x + bw, y + bh, 0xF21E1610);
        ForgeFrame.outline(g::fill, x, y, bw, bh, ForgeFrame.BRASS_DARK);
        g.fill(x + 1, y + 1, x + bw - 1, y + 2, 0x30FFE6A0);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x + 4, y + 4 + i * 10, ForgeFrame.INK);
        g.pose().popPose();
    }
}
