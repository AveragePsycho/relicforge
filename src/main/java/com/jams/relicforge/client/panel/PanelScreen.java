package com.jams.relicforge.client.panel;

import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelLayout;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.PanelActionPacket;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws any relic panel (rf83): one renderer for every page a rite or other part describes, so they
 * all share the forge's look (dark walnut, brass trim, the relic's colour as the accent) and behave the
 * same. Every use of a widget goes to the server as a PanelActionPacket; the server answers with the
 * panel as it now stands, which this screen swaps in without closing (tab, scroll and typing kept).
 */
public class PanelScreen extends Screen {
    private static final int W = 372, PAD = 10, HEADER = 24, TAB_H = 16;
    // The palette: walnut, brass, parchment.
    static final int WOOD_TOP = 0xF2241A12, WOOD_BOTTOM = 0xF2130E0A, EDGE = 0xFF0A0705, BRASS = 0xFFB08A48, BRASS_LIGHT = 0xFFE8C77A,
            BRASS_DARK = 0xFF5A4630, INK = 0xFFE9DFC8, MUTED = 0xFF8A8070, FIELD = 0xFF120D09, PLATE = 0xFF3A2C1F, PLATE_HOVER = 0xFF4A3828,
            DANGER = 0xFFB0493A;
    /** How long a confirm button waits for its second click. */
    private static final long CONFIRM_MS = 3000;

    private Panel panel;
    private int tab;
    private final long openedAt = Util.getMillis();
    private long tabSince = Util.getMillis();
    private int scroll;
    private List<PanelLayout.Placed> placed = List.of();
    private int bodyTop, bodyBottom, left, top, height;

    /** The input being typed in, and what's typed so far. */
    private String focus;
    private String typed = "";
    /** A confirm button clicked once, and when. */
    private String confirming;
    private long confirmAt;
    /** The slider being dragged and its value so far. */
    private String dragging;
    private double dragValue;
    /** Smoothed per widget: hover glow and gauge fill. */
    private final Map<String, Float> hover = new HashMap<>(), fill = new HashMap<>();
    private final Map<String, Facsimile> previews = new HashMap<>();

    public PanelScreen(Panel panel) {
        super(text(panel.title()));
        this.panel = panel;
    }

    /** A panel arrived: open it, or refresh the one open on the same relic. */
    public static void receive(String json, boolean open) {
        Panel p;
        try {
            p = Panel.fromJson(json);
        } catch (RuntimeException e) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PanelScreen s && s.panel.relic() == p.relic()) s.update(p);
        else if (open && mc.screen == null) mc.setScreen(new PanelScreen(p));
    }

    private void update(Panel next) {
        String pageId = page() == null ? null : page().id();
        panel = next;
        tab = 0;
        for (int i = 0; i < next.pages().size(); i++) if (next.pages().get(i).id().equals(pageId)) tab = i;
        relayout();
    }

    private Page page() {
        return panel.pages().isEmpty() ? null : panel.pages().get(Math.min(tab, panel.pages().size() - 1));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        relayout();
    }

    private void relayout() {
        Page p = page();
        int bodyW = W - PAD * 2;
        int contentH = p == null ? 0 : PanelLayout.height(p.body(), bodyW, this::textHeight);
        int tabs = panel.pages().size() > 1 ? TAB_H + 4 : 0;
        height = Math.min(this.height - 16, HEADER + tabs + contentH + PAD * 2);
        height = Math.max(height, HEADER + tabs + 40);
        left = (width - W) / 2;
        top = (this.height - height) / 2;
        bodyTop = top + HEADER + tabs + PAD / 2;
        bodyBottom = top + height - PAD;
        scroll = Mth.clamp(scroll, 0, Math.max(0, contentH - (bodyBottom - bodyTop)));
        placed = p == null ? List.of() : PanelLayout.layout(p.body(), left + PAD, bodyTop - scroll, bodyW, this::textHeight);
        if (focus != null && find(focus) == null) focus = null;
    }

    private int textHeight(Object t, int w) {
        return Math.max(1, font.split(text(t), Math.max(10, w)).size()) * 10;
    }

    private Widget find(String id) {
        Page p = page();
        return p == null ? null : p.body().find(id);
    }

    // --- drawing -------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        long now = Util.getMillis();
        float open = Mth.clamp((now - openedAt) / 160f, 0, 1);
        float ease = 1 - (1 - open) * (1 - open);
        g.pose().pushPose();
        float cx = left + W / 2f, cy = top + height / 2f, s = 0.94f + 0.06f * ease;
        g.pose().translate(cx, cy + (1 - ease) * 6, 0);
        g.pose().scale(s, s, 1);
        g.pose().translate(-cx, -cy, 0);
        frame(g);
        tabs(g, mouseX, mouseY);
        g.enableScissor(left + 2, bodyTop - 2, left + W - 2, bodyBottom + 2);
        float pageIn = Mth.clamp((now - tabSince) / 140f, 0, 1);
        g.pose().pushPose();
        g.pose().translate((1 - pageIn) * 8, 0, 0);
        for (PanelLayout.Placed p : placed) draw(g, p, mouseX, mouseY, now);
        g.pose().popPose();
        g.disableScissor();
        scrollbar(g);
        g.pose().popPose();
        tooltip(g, mouseX, mouseY);
    }

    private void frame(GuiGraphics g) {
        int x = left, y = top, r = left + W, b = top + height;
        g.fill(x + 3, y + 4, r + 3, b + 4, 0x70000000);
        g.fill(x - 1, y - 1, r + 1, b + 1, EDGE);
        g.fillGradient(x, y, r, b, WOOD_TOP, WOOD_BOTTOM);
        // Grain: faint horizontal streaks, fixed per panel.
        long seed = panel.relic();
        for (int i = 0; i < 14; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            int gy = y + 4 + (int) ((seed >>> 33) % Math.max(1, height - 8));
            int gx = x + 3 + (int) ((seed >>> 13) % (W / 2));
            g.fill(gx, gy, gx + 40 + (int) ((seed >>> 50) % 120), gy + 1, 0x0CFFFFFF);
        }
        g.renderOutline(x + 2, y + 2, W - 4, height - 4, BRASS);
        g.fill(x + 3, y + 3, r - 3, y + 4, 0x40FFFFFF);
        for (int[] c : new int[][] {{x + 4, y + 4}, {r - 6, y + 4}, {x + 4, b - 6}, {r - 6, b - 6}}) {
            g.fill(c[0], c[1], c[0] + 2, c[1] + 2, BRASS_LIGHT);
            g.fill(c[0] + 1, c[1] + 1, c[0] + 2, c[1] + 2, BRASS_DARK);
        }
        int accent = 0xFF000000 | panel.accent();
        Component t = title.copy().withStyle(Style.EMPTY.withColor(panel.accent()));
        g.drawCenteredString(font, t, x + W / 2, y + 9, accent);
        int tw = font.width(t) / 2 + 8;
        g.fill(x + PAD, y + 13, x + W / 2 - tw, y + 14, BRASS_DARK);
        g.fill(x + W / 2 + tw, y + 13, r - PAD, y + 14, BRASS_DARK);
        g.fill(x + PAD, y + 14, x + W / 2 - tw, y + 15, 0x18FFFFFF);
        g.fill(x + W / 2 + tw, y + 14, r - PAD, y + 15, 0x18FFFFFF);
    }

    private void tabs(GuiGraphics g, int mx, int my) {
        if (panel.pages().size() < 2) return;
        int x = left + PAD, y = top + HEADER - 2;
        for (int i = 0; i < panel.pages().size(); i++) {
            Component name = text(panel.pages().get(i).title());
            int w = font.width(name) + 14;
            boolean sel = i == tab, over = mx >= x && mx < x + w && my >= y && my < y + TAB_H;
            g.fill(x, y, x + w, y + TAB_H, sel ? PLATE_HOVER : over ? PLATE : 0xFF231912);
            g.renderOutline(x, y, w, TAB_H, sel ? BRASS : BRASS_DARK);
            if (sel) g.fill(x + 1, y + TAB_H - 2, x + w - 1, y + TAB_H - 1, 0xFF000000 | panel.accent());
            g.drawCenteredString(font, name, x + w / 2, y + 4, sel ? BRASS_LIGHT : MUTED);
            x += w + 3;
        }
    }

    private void scrollbar(GuiGraphics g) {
        Page p = page();
        if (p == null) return;
        int content = PanelLayout.height(p.body(), W - PAD * 2, this::textHeight), view = bodyBottom - bodyTop;
        if (content <= view) return;
        int x = left + W - 6, h = Math.max(12, view * view / content);
        int y = bodyTop + (view - h) * scroll / Math.max(1, content - view);
        g.fill(x, bodyTop, x + 2, bodyBottom, 0x30000000);
        g.fill(x, y, x + 2, y + h, BRASS);
    }

    private void draw(GuiGraphics g, PanelLayout.Placed p, int mx, int my, long now) {
        Widget w = p.widget();
        if (p.y() > bodyBottom || p.y() + p.h() < bodyTop) return;
        boolean enabled = w.enabled();
        boolean over = enabled && p.contains(mx, my) && my >= bodyTop && my <= bodyBottom;
        String key = w.id().isEmpty() ? w.kind() + "@" + p.x() + "," + p.y() : w.id();
        float h = hover.merge(key, 0f, (a, b) -> a);
        h += ((over ? 1 : 0) - h) * 0.35f;
        hover.put(key, h);
        int accent = 0xFF000000 | panel.accent();
        switch (w.kind()) {
            case Widgets.HEADING -> {
                Component t = text(w.prop("text"));
                g.drawString(font, t, p.x(), p.y() + 2, BRASS_LIGHT, true);
                int tw = font.width(t) + 4;
                g.fill(p.x() + tw, p.y() + 6, p.x() + p.w(), p.y() + 7, BRASS_DARK);
                g.fill(p.x() + tw, p.y() + 7, p.x() + p.w(), p.y() + 8, 0x14FFFFFF);
            }
            case Widgets.TEXT -> {
                int y = p.y();
                for (FormattedCharSequence line : font.split(text(w.prop("text")), Math.max(10, p.w()))) {
                    g.drawString(font, line, p.x(), y, INK, false);
                    y += 10;
                }
            }
            case Widgets.BUTTON -> {
                boolean danger = "danger".equals(w.str("style", ""));
                boolean asking = w.id().equals(confirming) && now - confirmAt < CONFIRM_MS;
                Component t = asking ? Component.translatable("panel.relicforge.confirm") : text(w.prop("text"));
                plate(g, p, enabled, h, danger ? DANGER : accent, asking);
                g.drawCenteredString(font, t, p.x() + p.w() / 2, p.y() + (p.h() - 8) / 2,
                        !enabled ? MUTED : asking ? 0xFFFFB0A0 : INK);
            }
            case Widgets.CHOICE -> {
                if ("cycle".equals(w.str("style", "list"))) cycle(g, p, w, enabled, h, accent);
                else list(g, p, w, enabled, mx, my, accent);
            }
            case Widgets.TOGGLE -> {
                boolean on = w.bool("on", false);
                int bx = p.x(), by = p.y() + 3;
                g.fill(bx, by, bx + 10, by + 10, FIELD);
                g.renderOutline(bx, by, 10, 10, enabled ? BRASS : BRASS_DARK);
                if (on) g.fill(bx + 2, by + 2, bx + 8, by + 8, enabled ? accent : MUTED);
                g.drawString(font, text(w.prop("text")), bx + 15, p.y() + 4, enabled ? lerp(INK, 0xFFFFFFFF, h) : MUTED, false);
            }
            case Widgets.SLIDER -> slider(g, p, w, enabled, h, accent);
            case Widgets.INPUT -> input(g, p, w, enabled, h, now);
            case Widgets.GAUGE -> {
                double max = Math.max(1e-6, w.num("max", 1)), target = Mth.clamp(w.num("value", 0) / max, 0, 1);
                float f = fill.merge(key, (float) target, (a, b) -> a);
                f += ((float) target - f) * 0.2f;
                fill.put(key, f);
                int color = 0xFF000000 | (int) w.num("color", panel.accent());
                g.fill(p.x(), p.y() + 2, p.x() + p.w(), p.y() + p.h() - 2, FIELD);
                g.fillGradient(p.x() + 1, p.y() + 3, p.x() + 1 + (int) ((p.w() - 2) * f), p.y() + p.h() - 3, color, darken(color));
                g.renderOutline(p.x(), p.y() + 2, p.w(), p.h() - 4, BRASS_DARK);
                g.drawCenteredString(font, text(w.prop("text")), p.x() + p.w() / 2, p.y() + 3, INK);
            }
            case Widgets.PREVIEW -> preview(g, p, w, mx, my);
            case Widgets.STRIP -> strip(g, p, w, mx, my, accent);
            default -> {}
        }
    }

    /** A raised brass-edged plate (buttons, cycles), glowing toward the accent when hovered. */
    private void plate(GuiGraphics g, PanelLayout.Placed p, boolean enabled, float h, int edge, boolean lit) {
        int x = p.x(), y = p.y() + 1, w = p.w(), hh = p.h() - 2;
        g.fill(x, y, x + w, y + hh, enabled ? lerp(PLATE, PLATE_HOVER, h) : 0xFF261D15);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, enabled ? 0x30FFFFFF : 0x10FFFFFF);
        g.fill(x + 1, y + hh - 2, x + w - 1, y + hh - 1, 0x40000000);
        g.renderOutline(x, y, w, hh, !enabled ? BRASS_DARK : lit ? edge : lerp(BRASS_DARK, edge, Math.max(h, 0.35f)));
    }

    private void cycle(GuiGraphics g, PanelLayout.Placed p, Widget w, boolean enabled, float h, int accent) {
        plate(g, p, enabled, h, accent, false);
        Map<String, Object> sel = selected(w);
        Component value = sel == null ? Component.literal("?") : text(sel.get("text"));
        Component line = w.prop("label") == null ? value : text(w.prop("label")).copy().append(": ").append(value);
        int ty = p.y() + (p.h() - 8) / 2;
        g.drawString(font, "‹", p.x() + 4, ty, enabled ? BRASS_LIGHT : MUTED, false);
        g.drawString(font, "›", p.x() + p.w() - 8, ty, enabled ? BRASS_LIGHT : MUTED, false);
        String clipped = font.plainSubstrByWidth(line.getString(), p.w() - 22);
        Component shown = clipped.length() < line.getString().length() ? Component.literal(clipped + "…") : line;
        g.drawCenteredString(font, shown, p.x() + p.w() / 2, ty, enabled ? INK : MUTED);
    }

    private void list(GuiGraphics g, PanelLayout.Placed p, Widget w, boolean enabled, int mx, int my, int accent) {
        int y = p.y();
        if (w.prop("label") != null) {
            g.drawString(font, text(w.prop("label")), p.x(), y + 1, MUTED, false);
            y += PanelLayout.LABEL;
        }
        String sel = w.str("selected", "");
        for (Map<String, Object> o : w.options()) {
            boolean picked = sel.equals(o.get("value"));
            boolean over = enabled && mx >= p.x() && mx < p.x() + p.w() && my >= y && my < y + PanelLayout.OPTION;
            if (picked) {
                g.fill(p.x(), y, p.x() + p.w(), y + PanelLayout.OPTION - 1, (accent & 0xFFFFFF) | 0x50000000);
                g.fill(p.x(), y, p.x() + 2, y + PanelLayout.OPTION - 1, accent);
            } else if (over) {
                g.fill(p.x(), y, p.x() + p.w(), y + PanelLayout.OPTION - 1, 0x20FFFFFF);
            }
            Component t = text(o.get("text"));
            String clipped = font.plainSubstrByWidth(t.getString(), p.w() - 10);
            Component shown = clipped.length() < t.getString().length() ? Component.literal(clipped + "…").withStyle(t.getStyle()) : t;
            g.drawString(font, shown, p.x() + 6, y + 4, picked ? 0xFFFFFFFF : enabled ? INK : MUTED, false);
            y += PanelLayout.OPTION;
        }
    }

    private void slider(GuiGraphics g, PanelLayout.Placed p, Widget w, boolean enabled, float h, int accent) {
        double min = w.num("min", 0), max = w.num("max", 1);
        double v = w.id().equals(dragging) ? dragValue : w.num("value", min);
        g.drawString(font, text(w.prop("label")), p.x(), p.y() + 1, MUTED, false);
        g.drawString(font, Txt.number(v), p.x() + p.w() - font.width(Txt.number(v)), p.y() + 1, INK, false);
        int ty = p.y() + PanelLayout.LABEL + 7;
        g.fill(p.x(), ty, p.x() + p.w(), ty + 2, FIELD);
        int kx = p.x() + (int) ((p.w() - 6) * (max > min ? (v - min) / (max - min) : 0));
        g.fill(p.x(), ty, kx + 3, ty + 2, enabled ? accent : MUTED);
        g.fill(kx, ty - 4, kx + 6, ty + 6, enabled ? lerp(BRASS, BRASS_LIGHT, h) : BRASS_DARK);
        g.renderOutline(kx, ty - 4, 6, 10, EDGE);
    }

    private void input(GuiGraphics g, PanelLayout.Placed p, Widget w, boolean enabled, float h, long now) {
        g.drawString(font, text(w.prop("label")), p.x(), p.y() + 1, MUTED, false);
        int fy = p.y() + PanelLayout.LABEL;
        boolean focused = w.id().equals(focus);
        g.fill(p.x(), fy, p.x() + p.w(), fy + PanelLayout.FIELD - 1, FIELD);
        g.renderOutline(p.x(), fy, p.w(), PanelLayout.FIELD - 1, focused ? 0xFF000000 | panel.accent() : lerp(BRASS_DARK, BRASS, h));
        String value = focused ? typed : w.str("value", "");
        String shown = font.plainSubstrByWidth(value, p.w() - 10, true);
        if (value.isEmpty() && !focused) g.drawString(font, Component.translatable("panel.relicforge.input.hint"), p.x() + 4, fy + 4, 0xFF5A5040, false);
        g.drawString(font, shown, p.x() + 4, fy + 4, enabled ? INK : MUTED, false);
        if (focused && (now / 400) % 2 == 0) {
            int cx = p.x() + 4 + font.width(shown);
            g.fill(cx, fy + 3, cx + 1, fy + 12, BRASS_LIGHT);
        }
    }

    private void preview(GuiGraphics g, PanelLayout.Placed p, Widget w, int mx, int my) {
        g.fill(p.x(), p.y(), p.x() + p.w(), p.y() + p.h(), 0x50000000);
        g.renderOutline(p.x(), p.y(), p.w(), p.h(), BRASS_DARK);
        // A soft pool of the accent under the figure.
        int cx = p.x() + p.w() / 2, by = p.y() + p.h() - 10;
        for (int i = 0; i < 4; i++) {
            int rw = p.w() / 2 - 6 - i * 6;
            g.fill(cx - rw, by - 1 + i, cx + rw, by + i, ((panel.accent() & 0xFFFFFF) | (0x18 + i * 0x0C) << 24));
        }
        if (!"body".equals(w.str("type", "")) || minecraft == null || minecraft.level == null) return;
        String data = w.str("data", "");
        Facsimile f = previews.get(data);
        if (f == null && !data.isEmpty()) {
            try {
                f = ModEntities.FACSIMILE.get().create(minecraft.level);
                if (f != null) f.previewBody(BodyGenome.fromJson(data));
            } catch (RuntimeException e) {
                f = null;
            }
            if (f != null) {
                if (previews.size() > 8) previews.clear();
                previews.put(data, f);
            }
        }
        if (f == null) return;
        float bh = Math.max(0.6f, f.getBbHeight());
        int scale = (int) Math.max(10, Math.min(48, (p.h() - 22) / bh));
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, cx, by - 2, scale, cx - mx, by - p.h() / 2f - my, f);
    }

    private void strip(GuiGraphics g, PanelLayout.Placed p, Widget w, int mx, int my, int accent) {
        List<Map<String, Object>> tiles = w.options();
        if (tiles.isEmpty()) return;
        String sel = w.str("selected", "");
        int[] xs = tileEdges(p, tiles);
        for (int i = 0; i < tiles.size(); i++) {
            int x0 = xs[i], x1 = xs[i + 1] - 2;
            boolean picked = sel.equals(tiles.get(i).get("value"));
            boolean over = mx >= x0 && mx < x1 && my >= p.y() && my < p.y() + p.h();
            g.fill(x0, p.y(), x1, p.y() + p.h(), picked ? (accent & 0xFFFFFF) | 0x60000000 : over ? 0x30FFFFFF : 0x40000000);
            g.renderOutline(x0, p.y(), x1 - x0, p.h(), picked ? BRASS_LIGHT : BRASS_DARK);
            // A seam of stitches between joined rooms.
            if (i > 0) for (int sy = p.y() + 3; sy < p.y() + p.h() - 3; sy += 4) g.fill(x0 - 2, sy, x0, sy + 2, BRASS);
            Component t = text(tiles.get(i).get("text"));
            String clipped = font.plainSubstrByWidth(t.getString(), x1 - x0 - 6);
            g.drawCenteredString(font, clipped, (x0 + x1) / 2, p.y() + (p.h() - 8) / 2, picked ? 0xFFFFFFFF : INK);
        }
    }

    private static int[] tileEdges(PanelLayout.Placed p, List<Map<String, Object>> tiles) {
        double total = 0;
        for (Map<String, Object> t : tiles) total += t.get("w") instanceof Number n ? n.doubleValue() : 1;
        int[] xs = new int[tiles.size() + 1];
        double acc = 0;
        for (int i = 0; i < tiles.size(); i++) {
            xs[i] = p.x() + (int) Math.round(p.w() * acc / total);
            acc += tiles.get(i).get("w") instanceof Number n ? n.doubleValue() : 1;
        }
        xs[tiles.size()] = p.x() + p.w() + 2;
        return xs;
    }

    private void tooltip(GuiGraphics g, int mx, int my) {
        for (PanelLayout.Placed p : placed) {
            if (!p.contains(mx, my) || my < bodyTop || my > bodyBottom) continue;
            Object tip = p.widget().prop("tooltip");
            if (tip != null) g.renderTooltip(font, font.split(text(tip), 200), mx, my);
        }
    }

    // --- input ---------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        // Tabs.
        if (panel.pages().size() > 1) {
            int x = left + PAD, y = top + HEADER - 2;
            for (int i = 0; i < panel.pages().size(); i++) {
                int w = font.width(text(panel.pages().get(i).title())) + 14;
                if (mx >= x && mx < x + w && my >= y && my < y + TAB_H) {
                    if (i != tab) {
                        commitInput();
                        tab = i;
                        scroll = 0;
                        tabSince = Util.getMillis();
                        relayout();
                        play(SoundEvents.BOOK_PAGE_TURN, 1.0f);
                    }
                    return true;
                }
                x += w + 3;
            }
        }
        if (my < bodyTop || my > bodyBottom) {
            commitInput();
            return super.mouseClicked(mx, my, button);
        }
        String clickedInput = null;
        for (int i = placed.size() - 1; i >= 0; i--) {
            PanelLayout.Placed p = placed.get(i);
            Widget w = p.widget();
            if (!p.contains(mx, my) || w.id().isEmpty() || !Widgets.ACTIVE.contains(w.kind())) continue;
            if (!w.enabled()) return true;
            switch (w.kind()) {
                case Widgets.BUTTON -> {
                    if (w.bool("confirm", false) && !(w.id().equals(confirming) && Util.getMillis() - confirmAt < CONFIRM_MS)) {
                        confirming = w.id();
                        confirmAt = Util.getMillis();
                        play(SoundEvents.UI_BUTTON_CLICK.value(), 0.7f);
                    } else {
                        confirming = null;
                        send(w, "");
                        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.0f);
                    }
                }
                case Widgets.CHOICE -> {
                    if ("cycle".equals(w.str("style", "list"))) {
                        stepCycle(w, mx < p.x() + p.w() / 3.0 ? -1 : 1);
                    } else {
                        int y = p.y() + (w.prop("label") != null ? PanelLayout.LABEL : 0);
                        int idx = (int) ((my - y) / PanelLayout.OPTION);
                        List<Map<String, Object>> opts = w.options();
                        if (idx >= 0 && idx < opts.size() && !String.valueOf(opts.get(idx).get("value")).equals(w.str("selected", ""))) {
                            send(w, String.valueOf(opts.get(idx).get("value")));
                            play(SoundEvents.UI_BUTTON_CLICK.value(), 1.2f);
                        }
                    }
                }
                case Widgets.TOGGLE -> {
                    send(w, Boolean.toString(!w.bool("on", false)));
                    play(SoundEvents.UI_BUTTON_CLICK.value(), 1.1f);
                }
                case Widgets.SLIDER -> {
                    dragging = w.id();
                    dragValue = sliderValue(p, w, mx);
                }
                case Widgets.INPUT -> clickedInput = w.id();
                case Widgets.STRIP -> {
                    int[] xs = tileEdges(p, w.options());
                    for (int t = 0; t < w.options().size(); t++) {
                        if (mx >= xs[t] && mx < xs[t + 1]) {
                            String v = String.valueOf(w.options().get(t).get("value"));
                            if (!v.equals(w.str("selected", ""))) {
                                send(w, v);
                                play(SoundEvents.UI_BUTTON_CLICK.value(), 1.3f);
                            }
                        }
                    }
                }
                default -> {}
            }
            break;
        }
        if (clickedInput == null || !clickedInput.equals(focus)) commitInput();
        if (clickedInput != null && !clickedInput.equals(focus)) {
            focus = clickedInput;
            Widget w = find(focus);
            typed = w == null ? "" : w.str("value", "");
        }
        return true;
    }

    private void stepCycle(Widget w, int dir) {
        List<Map<String, Object>> opts = w.options();
        if (opts.size() < 2) return;
        int at = 0;
        for (int i = 0; i < opts.size(); i++) if (String.valueOf(opts.get(i).get("value")).equals(w.str("selected", ""))) at = i;
        int next = Math.floorMod(at + dir, opts.size());
        send(w, String.valueOf(opts.get(next).get("value")));
        play(SoundEvents.UI_BUTTON_CLICK.value(), dir < 0 ? 0.9f : 1.15f);
    }

    private double sliderValue(PanelLayout.Placed p, Widget w, double mx) {
        double min = w.num("min", 0), max = w.num("max", 1), step = w.num("step", 0);
        double v = min + (max - min) * Mth.clamp((mx - p.x()) / Math.max(1, p.w() - 6), 0, 1);
        if (step > 0) v = min + Math.round((v - min) / step) * step;
        return Mth.clamp(v, min, max);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging != null) {
            for (PanelLayout.Placed p : placed) if (p.widget().id().equals(dragging)) dragValue = sliderValue(p, p.widget(), mx);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging != null) {
            Widget w = find(dragging);
            if (w != null && Math.abs(dragValue - w.num("value", 0)) > 1e-9) send(w, Txt.number(dragValue));
            dragging = null;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        scroll -= (int) (delta * 14);
        relayout();
        return true;
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (focus == null) return super.charTyped(c, modifiers);
        Widget w = find(focus);
        if (w != null && !Character.isISOControl(c) && typed.length() < (int) w.num("max", 32)) typed += c;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (focus != null) {
            switch (key) {
                case GLFW.GLFW_KEY_BACKSPACE -> {
                    if (!typed.isEmpty()) typed = Screen.hasControlDown() ? "" : typed.substring(0, typed.length() - 1);
                }
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_TAB -> commitInput();
                case GLFW.GLFW_KEY_ESCAPE -> focus = null;   // drop the edit, keep the panel open
                default -> {}
            }
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    /** Sends what's typed in the focused input, if it changed, and leaves it. */
    private void commitInput() {
        if (focus == null) return;
        Widget w = find(focus);
        if (w != null && !typed.equals(w.str("value", ""))) send(w, typed);
        focus = null;
    }

    @Override
    public void onClose() {
        commitInput();
        super.onClose();
    }

    private void send(Widget w, String value) {
        Page p = page();
        if (p == null) return;
        ModNetwork.CHANNEL.sendToServer(new PanelActionPacket(panel.relic(), p.id(), w.id(), value));
    }

    private void play(SoundEvent sound, float pitch) {
        if (minecraft != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
    }

    // --- helpers -------------------------------------------------------------------------------------

    private static Map<String, Object> selected(Widget w) {
        String sel = w.str("selected", "");
        for (Map<String, Object> o : w.options()) if (sel.equals(String.valueOf(o.get("value")))) return o;
        return w.options().isEmpty() ? null : w.options().get(0);
    }

    /** A panel text as a component: a literal, or a translation with its arguments, in its colour if it has one. */
    public static Component text(Object t) {
        if (t == null) return Component.empty();
        if (t instanceof String s) return Component.literal(s);
        if (t instanceof Number n) return Component.literal(Txt.number(n.doubleValue()));
        if (!(t instanceof Map<?, ?> m)) return Component.literal(String.valueOf(t));
        MutableComponent c;
        if (m.get("s") instanceof String s) {
            c = Component.literal(s);
        } else {
            List<Object> args = new ArrayList<>();
            if (m.get("a") instanceof List<?> as) for (Object a : as) args.add(a instanceof Map<?, ?> ? text(a) : a instanceof Number n ? Txt.number(n.doubleValue()) : String.valueOf(a));
            c = Component.translatable(String.valueOf(m.get("k")), args.toArray());
        }
        if (m.get("c") instanceof Number n) c = c.withStyle(Style.EMPTY.withColor(TextColor.fromRgb(n.intValue())));
        return c;
    }

    private static int lerp(int a, int b, float t) {
        t = Mth.clamp(t, 0, 1);
        int r = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int ca = (a >>> shift) & 0xFF, cb = (b >>> shift) & 0xFF;
            r |= ((int) (ca + (cb - ca) * t) & 0xFF) << shift;
        }
        return r;
    }

    private static int darken(int c) {
        return (c & 0xFF000000) | (((c >> 16) & 0xFF) * 3 / 5) << 16 | (((c >> 8) & 0xFF) * 3 / 5) << 8 | ((c & 0xFF) * 3 / 5);
    }
}
