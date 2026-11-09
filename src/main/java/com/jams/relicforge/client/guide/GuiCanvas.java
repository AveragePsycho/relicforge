package com.jams.relicforge.client.guide;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Icon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The guide's {@link Canvas} on a real screen. Text is translated here (its {@code {key.*}} tokens
 * filled with the player's bindings, see {@link com.jams.relicforge.client.KeyText}), items come from
 * {@link GuideIcons}, and whatever the mouse is over (an item, or a box given a tip) leaves its
 * tooltip to be drawn last, over everything ({@link #drawTooltip}).
 *
 * <p>{@code scale} is the screen's own shrink-to-fit factor: the pose is already scaled by it, but
 * scissor boxes are in unscaled GUI pixels, so clipping multiplies by it.
 */
public final class GuiCanvas implements Canvas {
    private final GuiGraphics g;
    private final Font font;
    private final double mouseX, mouseY;
    private final float scale;
    private List<Component> tooltip;
    private ItemStack tooltipStack = ItemStack.EMPTY;

    public GuiCanvas(GuiGraphics g, double mouseX, double mouseY, float scale) {
        this.g = g;
        this.font = Minecraft.getInstance().font;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.scale = scale;
    }

    /** A canvas that only fills (for pixel art drawn outside the guide, like the anvil mark). */
    public static GuiCanvas fills(GuiGraphics g) {
        return new GuiCanvas(g, -1, -1, 1);
    }

    static Component component(String key, Object... args) {
        return key.startsWith("=") ? Component.literal(key.substring(1)) : com.jams.relicforge.client.KeyText.translatable(key, args);
    }

    @Override
    public void fill(int x0, int y0, int x1, int y1, int argb) {
        g.fill(x0, y0, x1, y1, argb);
    }

    @Override
    public void shapes(List<com.jams.relicforge.core.rune.works.GlyphArt.Prim> prims) {
        com.jams.relicforge.client.SmoothShapes.draw(g, prims, scale);
    }

    @Override
    public int text(String key, int x, int y, int argb, Object... args) {
        Component c = component(key, args);
        g.drawString(font, c, x, y, argb, false);
        return font.width(c);
    }

    @Override
    public int width(String key, Object... args) {
        return font.width(component(key, args));
    }

    @Override
    public void scaled(String key, float x, float y, float s, int argb, Object... args) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(s, s, 1);
        g.drawString(font, component(key, args), 0, 0, argb, false);
        g.pose().popPose();
    }

    @Override
    public int paragraph(String key, int x, int y, int w, int argb, float s) {
        List<FormattedCharSequence> lines = font.split(component(key), Math.max(1, Math.round(w / s)));
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(s, s, 1);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), 0, i * 10, argb, false);
        g.pose().popPose();
        return Math.round(lines.size() * 10 * s);
    }

    @Override
    public String words(String key) {
        return net.minecraft.client.resources.language.I18n.get(key);
    }

    @Override
    public int paragraph(String key, int x, int y, int w, int argb) {
        List<FormattedCharSequence> lines = font.split(component(key), w);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x, y + i * 10, argb, false);
        return lines.size() * 10;
    }

    @Override
    public String linkedParagraph(String key, int x, int y, int w, int argb, int linkArgb,
                                  java.util.function.Function<String, List<com.jams.relicforge.core.guide.GuideLinks.Span>> links) {
        String text = component(key).getString();
        List<com.jams.relicforge.core.guide.GuideLinks.Span> spans = links.apply(text);
        if (spans.isEmpty()) {
            paragraph(key, x, y, w, argb);
            return null;
        }
        // Each link carries the page it opens as its style's insertion, so the hovered one can be read back off the line.
        net.minecraft.network.chat.MutableComponent c = Component.empty();
        int at = 0;
        net.minecraft.network.chat.Style link = net.minecraft.network.chat.Style.EMPTY
                .withColor(net.minecraft.network.chat.TextColor.fromRgb(linkArgb & 0xFFFFFF)).withUnderlined(true);
        for (var s : spans) {
            if (s.start() > at) c.append(Component.literal(text.substring(at, s.start())));
            c.append(Component.literal(text.substring(s.start(), s.end())).withStyle(link.withInsertion(s.target())));
            at = s.end();
        }
        if (at < text.length()) c.append(Component.literal(text.substring(at)));
        List<FormattedCharSequence> lines = font.split(c, w);
        String hovered = null;
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(font, lines.get(i), x, y + i * 10, argb, false);
            if (over(x, y + i * 10, w, 10)) {
                net.minecraft.network.chat.Style st = font.getSplitter().componentStyleAtWidth(lines.get(i), (int) Math.floor(mouseX - x));
                if (st != null && st.getInsertion() != null) hovered = st.getInsertion();
            }
        }
        return hovered;
    }

    @Override
    public void icon(Icon icon, int x, int y, float s) {
        ItemStack stack = draw(icon, x, y, s);
        if (stack != null && over(x, y, Math.round(16 * s), Math.round(16 * s))) {
            tooltipStack = stack;
            List<Component> lines = new ArrayList<>();
            lines.add(stack.getHoverName());
            if (!icon.note().isEmpty()) lines.add(component(icon.note()).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            tooltip = lines;
        }
    }

    @Override
    public void iconQuiet(Icon icon, int x, int y, float s) {
        draw(icon, x, y, s);
    }

    /** Draws the item; returns its stack, or null when there's nothing to draw. */
    private ItemStack draw(Icon icon, int x, int y, float s) {
        ItemStack stack = GuideIcons.stack(icon);
        if (stack.isEmpty()) return null;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(s, s, 1);
        g.renderItem(stack, 0, 0);
        g.renderItemDecorations(font, stack, 0, 0);
        g.pose().popPose();
        return stack;
    }

    @Override
    public void tip(int x, int y, int w, int h, String key, Object... args) {
        if (over(x, y, w, h)) {
            tooltip = List.of(component(key, args));
            tooltipStack = ItemStack.EMPTY;
        }
    }

    @Override
    public boolean creature(String kind, long seed, int x, int y, int size, float yaw) {
        return GuideCreatures.draw(g, kind, seed, x, y, size, yaw);
    }

    @Override
    public boolean blocks(List<Placed> blocks, double ox, double oy, double scale, double yaw, double tilt) {
        return GuideBlocks.draw(g, blocks, ox, oy, scale, yaw, tilt);
    }

    @Override
    public Scene scene(String id) {
        return com.jams.relicforge.compat.PonderCompat.guideScene(id);
    }

    @Override
    public boolean scene(Scene scene, int x, int y, int w, int h, float partial) {
        return com.jams.relicforge.compat.PonderCompat.drawGuideScene(g, scene, x, y, w, h, partial, scale);
    }

    @Override
    public void clip(int x, int y, int w, int h) {
        g.enableScissor((int) Math.floor(x * scale), (int) Math.floor(y * scale), (int) Math.ceil((x + w) * scale), (int) Math.ceil((y + h) * scale));
    }

    @Override
    public void batch(Runnable r) {
        g.drawManaged(r);
    }

    @Override
    public void unclip() {
        g.disableScissor();
    }

    @Override
    public boolean hovering(int x, int y, int w, int h) {
        return over(x, y, w, h);
    }

    private boolean over(int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    /** The tooltip of whatever the mouse is over, if anything. */
    public void drawTooltip(int width) {
        if (tooltip == null) return;
        int mx = (int) mouseX, my = (int) mouseY;
        g.renderComponentTooltip(font, tooltip, Math.min(mx, width - 8), my);
    }
}
