package com.jams.relicforge.client.guide;

import com.jams.relicforge.client.workshop.AnvilArt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The Smith's Guide. Chapters down the left, the chapter's text on the right, paged to fit (the
 * text is one lang entry per chapter, {@code guide.relicforge.text.<id>}, paragraphs split by
 * blank lines). Like the workshop screens it shrinks to fit small windows. Arrow keys or the
 * buttons turn pages; the last chapter and page stay open between readings.
 */
public class GuideScreen extends Screen {
    /** The chapters, in reading order. */
    public static final List<String> CHAPTERS = List.of("welcome", "workshop", "hearth", "artifacts", "stages", "heat", "quality",
            "upgrades", "repair", "relics", "signatures", "facsimiles", "death");

    private static final int PANEL = 0xF01E1A26, EDGE = 0xFF5B4A7A, PAPER = 0xFF2A2433, TEXT = 0xFFE4DCF2, MUTED = 0xFF8E84A3,
            EMBER = 0xFFE89A3C;
    private static final int W = 360, H = 230, LIST_W = 104;

    private static int lastChapter, lastPage;

    private final AnvilArt art = new AnvilArt();
    private float uiScale = 1;
    private int px, py, chapter = lastChapter, page = lastPage, ticks, step = 18;
    private List<List<FormattedCharSequence>> pages = List.of();
    private Button prev, next;

    public GuideScreen() {
        super(Component.translatable("item.relicforge.smiths_guide"));
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new GuideScreen());
    }

    @Override
    protected void init() {
        uiScale = Math.min(1f, Math.min((width - 8) / (float) W, (height - 8) / (float) H));
        if (uiScale < 1) {
            width = (int) Math.ceil(width / uiScale);
            height = (int) Math.ceil(height / uiScale);
        }
        px = (width - W) / 2;
        py = (height - H) / 2;
        // Chapter buttons close up as chapters are added, so the list always ends inside the panel.
        step = Math.min(18, (H - 46) / CHAPTERS.size());
        for (int i = 0; i < CHAPTERS.size(); i++) {
            final int c = i;
            addRenderableWidget(new com.jams.relicforge.client.ui.FitButton(px + 6, py + 40 + i * step, LIST_W - 8, step - 2,
                    Component.translatable("guide.relicforge.chapter." + CHAPTERS.get(i)), b -> show(c, 0)));
        }
        prev = addRenderableWidget(new com.jams.relicforge.client.ui.FitButton(px + LIST_W + 8, py + H - 22, 20, 16, Component.literal("<"), b -> turn(-1)));
        next = addRenderableWidget(new com.jams.relicforge.client.ui.FitButton(px + W - 28, py + H - 22, 20, 16, Component.literal(">"), b -> turn(1)));
        layout();
    }

    private int textX() {
        return px + LIST_W + 12;
    }

    private int textW() {
        return W - LIST_W - 28; // leaves room for the page bar on the right
    }

    /** Splits the chapter into pages of as many lines as fit. */
    private void layout() {
        Component text = Component.translatable("guide.relicforge.text." + CHAPTERS.get(chapter));
        List<FormattedCharSequence> lines = font.split(text, textW());
        int per = (H - 46 - 26) / 10;
        List<List<FormattedCharSequence>> out = new ArrayList<>();
        List<FormattedCharSequence> cur = new ArrayList<>();
        for (FormattedCharSequence line : lines) {
            // A page never opens on the blank line between two paragraphs.
            if (cur.isEmpty() && font.width(line) == 0) continue;
            cur.add(line);
            if (cur.size() == per) {
                out.add(cur);
                cur = new ArrayList<>();
            }
        }
        if (!cur.isEmpty()) out.add(cur);
        if (out.isEmpty()) out.add(List.of());
        pages = out;
        page = Math.max(0, Math.min(page, pages.size() - 1));
        lastChapter = chapter;
        lastPage = page;
        if (prev != null) prev.active = page > 0 || chapter > 0;
        if (next != null) next.active = page < pages.size() - 1 || chapter < CHAPTERS.size() - 1;
    }

    private void show(int c, int p) {
        chapter = Math.max(0, Math.min(CHAPTERS.size() - 1, c));
        page = p;
        layout();
        if (p < 0) {
            page = pages.size() - 1;
            layout();
        }
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1f));
    }

    private void turn(int d) {
        if (d > 0) {
            if (page < pages.size() - 1) show(chapter, page + 1);
            else if (chapter < CHAPTERS.size() - 1) show(chapter + 1, 0);
        } else {
            if (page > 0) show(chapter, page - 1);
            else if (chapter > 0) show(chapter - 1, -1);
        }
    }

    @Override
    public void tick() {
        ticks++;
        art.tick();
        if (ticks % 60 == 0) art.strike(0.35f);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_PAGE_DOWN) {
            turn(1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_PAGE_UP) {
            turn(-1);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return super.mouseClicked(x / uiScale, y / uiScale, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return super.mouseReleased(x / uiScale, y / uiScale, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return super.mouseDragged(x / uiScale, y / uiScale, button, dx / uiScale, dy / uiScale);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        turn(delta < 0 ? 1 : -1);
        return true;
    }

    @Override
    public void mouseMoved(double x, double y) {
        super.mouseMoved(x / uiScale, y / uiScale);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int rawX, int rawY, float partialTick) {
        g.pose().pushPose();
        g.pose().scale(uiScale, uiScale, 1);
        int mouseX = (int) (rawX / uiScale), mouseY = (int) (rawY / uiScale);
        renderBackground(g);
        g.fill(px - 1, py - 1, px + W + 1, py + H + 1, EDGE);
        g.fill(px, py, px + W, py + H, PANEL);
        g.fill(px + LIST_W + 4, py + 26, px + W - 4, py + H - 4, PAPER);
        art.draw(g, px + 30, py + 9, 1, ticks + partialTick, 0xFFB040, false);
        g.drawString(font, title, px + 62, py + 10, EMBER, false);
        // The chapter's title, its page, and the text.
        String id = CHAPTERS.get(chapter);
        Component heading = Component.translatable("guide.relicforge.chapter." + id);
        g.drawString(font, heading, textX(), py + 32, EMBER, false);
        Component count = Component.translatable("guide.relicforge.page", page + 1, pages.size());
        g.drawString(font, count, px + W - 10 - font.width(count), py + 32, MUTED, false);
        List<FormattedCharSequence> lines = pages.get(page);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), textX(), py + 46 + i * 10, TEXT, false);
        drawScrollBar(g);
        super.render(g, mouseX, mouseY, partialTick);
        // The open chapter's button is marked, at the same spacing the buttons were laid out with
        // (it used a fixed 18 while the buttons close up as chapters are added, so it drifted).
        int by = py + 40 + chapter * step;
        g.fill(px + 2, by, px + 4, by + step - 2, EMBER);
        g.pose().popPose();
    }

    /** Where in the chapter you are: a thumb as tall as one page's share, at this page's place. */
    private void drawScrollBar(GuiGraphics g) {
        int x = px + W - 8, top = py + 44, bottom = py + H - 26, track = bottom - top;
        g.fill(x, top, x + 2, bottom, 0xFF3A3150);
        int n = Math.max(1, pages.size());
        int y0 = top + track * page / n, y1 = top + track * (page + 1) / n;
        g.fill(x, y0, x + 2, Math.max(y0 + 3, y1), n > 1 ? EMBER : MUTED);
    }
}
