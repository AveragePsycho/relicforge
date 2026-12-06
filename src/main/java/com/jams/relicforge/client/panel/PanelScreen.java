package com.jams.relicforge.client.panel;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelLayout;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.PanelActionPacket;
import com.jams.relicforge.network.PanelWatchPacket;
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

import static com.jams.relicforge.core.ui.ForgeFrame.EDGE;
import static com.jams.relicforge.core.ui.ForgeFrame.BRASS;
import static com.jams.relicforge.core.ui.ForgeFrame.BRASS_LIGHT;
import static com.jams.relicforge.core.ui.ForgeFrame.BRASS_DARK;
import static com.jams.relicforge.core.ui.ForgeFrame.INK;
import static com.jams.relicforge.core.ui.ForgeFrame.MUTED;
import static com.jams.relicforge.core.ui.ForgeFrame.FIELD;
import static com.jams.relicforge.core.ui.ForgeFrame.PLATE;
import static com.jams.relicforge.core.ui.ForgeFrame.PLATE_HOVER;

/**
 * Instrument family. Draws any relic panel (rf83): one renderer for every page a rite or other part describes, so they
 * all share the forge's look (dark walnut, brass trim, the relic's colour as the accent) and behave the
 * same. Every use of a widget goes to the server as a PanelActionPacket; the server answers with the
 * panel as it now stands, which this screen swaps in without closing (tab, scroll and typing kept). While it's on screen the
 * server also sends it again whenever what it shows changes (live panels), so countdowns and gauges move.
 */
public class PanelScreen extends Screen {
    private static final int W = 372, PAD = 10, HEADER = 24, TAB_H = 16;
    // The palette is the forge's (ForgeFrame: walnut, brass, parchment), shared with every walnut-and-brass screen; DANGER is the panel's own.
    static final int DANGER = ForgeKit.Panel.DANGER;
    /** How long a confirm button waits for its second click. */
    private static final long CONFIRM_MS = 3000;

    private Panel panel;
    private int tab;
    private final long openedAt = Util.getMillis();
    private long tabSince = Util.getMillis();
    private int scroll;
    private List<PanelLayout.Placed> placed = List.of();
    // panelH, not height: a field named height hid the screen's own and squashed every panel to its smallest.
    private int bodyTop, bodyBottom, left, top, panelH;
    /** Below 1 when the window is narrower than the panel: it's drawn shrunk in a wider virtual space. */
    private float uiScale = 1;
    /** How far each writ wall is panned (page units), by widget id, and the middle-button drag under way (rf writ pan). */
    private final Map<String, double[]> pans = new HashMap<>();
    /** P14b: how far each writ wall is zoomed (the wheel over it, about the cursor), by widget id. */
    private final Map<String, Double> zooms = new HashMap<>();
    private static final double ZOOM_MIN = 0.6, ZOOM_MAX = 3.0;
    private String panning;
    private double panFromX, panFromY;
    /** Whether the server has been told this panel is on screen (so it keeps it current). */
    private boolean watching;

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
    private final Map<com.jams.relicforge.core.clay.ClayDesign, com.jams.relicforge.entity.ClayFigure> clayPreviews = new java.util.EnumMap<>(com.jams.relicforge.core.clay.ClayDesign.class);
    /** The stroke being drawn on a slate (rf90), which slate, and one sent but not yet answered. */
    private final List<Hex> drawing = new ArrayList<>();
    private String drawingOn;
    private List<Hex> sent = List.of();
    private String sentOn;
    /** A writ cell slate's cut (wave 5 juice): when a stroke went off to be cut, and when its cartouche rang in. */
    private long cutSentAt;
    private final Map<String, Long> cutAt = new HashMap<>();
    private final Map<String, String> carvedSeen = new HashMap<>();
    private static final long CUT_MS = 650;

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
        if (mc.screen instanceof PanelScreen s && s.panel.subject().equals(p.subject())) s.update(p);
        else if (open && mc.screen == null) mc.setScreen(new PanelScreen(p));
    }

    private void update(Panel next) {
        sent = List.of();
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
        // Live panels: init runs again on every resize, so the server hears it's up only once.
        if (!watching) {
            watching = true;
            ModNetwork.CHANNEL.sendToServer(new PanelWatchPacket(panel.subject(), true));
        }
        uiScale = Math.min(1f, (width - 8) / (float) W);
        if (uiScale < 1) {
            width = (int) Math.ceil(width / uiScale);
            height = (int) Math.ceil(height / uiScale);
        }
        relayout();
    }

    private void relayout() {
        Page p = page();
        int bodyW = W - PAD * 2;
        int tabs = panel.pages().size() > 1 ? TAB_H + 4 : 0;
        Widget body = p == null ? null : filled(p.body(), bodyW, this.height - 16 - (HEADER + tabs + PAD * 2));
        int contentH = body == null ? 0 : PanelLayout.height(body, bodyW, this::textHeight);
        panelH = Math.min(this.height - 16, HEADER + tabs + contentH + PAD * 2);
        panelH = Math.max(panelH, HEADER + tabs + 40);
        left = (width - W) / 2;
        top = (this.height - panelH) / 2;
        bodyTop = top + HEADER + tabs + PAD / 2;
        bodyBottom = top + panelH - PAD;
        scroll = Mth.clamp(scroll, 0, Math.max(0, contentH - (bodyBottom - bodyTop)));
        placed = body == null ? List.of() : PanelLayout.layout(body, left + PAD, bodyTop - scroll, bodyW, this::textHeight);
        if (focus != null && find(focus) == null) focus = null;
    }

    /**
     * {@code body} with a widget marked "fill" (a writ's wall) grown to take whatever height the screen has left over, so
     * the page fits without scrolling; its own height is the least it takes.
     */
    private Widget filled(Widget body, int bodyW, int room) {
        return PanelLayout.filled(body, bodyW, room, this::textHeight);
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
    public void render(GuiGraphics g, int rawX, int rawY, float partialTick) {
        g.pose().pushPose();
        g.pose().scale(uiScale, uiScale, 1);
        paint(g, (int) (rawX / uiScale), (int) (rawY / uiScale), partialTick);
        g.pose().popPose();
    }

    private void paint(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        long now = Util.getMillis();
        float open = Mth.clamp((now - openedAt) / 160f, 0, 1);
        float ease = 1 - (1 - open) * (1 - open);
        g.pose().pushPose();
        float cx = left + W / 2f, cy = top + panelH / 2f, s = 0.94f + 0.06f * ease;
        g.pose().translate(cx, cy + (1 - ease) * 6, 0);
        g.pose().scale(s, s, 1);
        g.pose().translate(-cx, -cy, 0);
        frame(g);
        tabs(g, mouseX, mouseY);
        // The scissor box is in real screen pixels, so it takes the screen's scale by hand.
        g.enableScissor((int) ((left + 2) * uiScale), (int) ((bodyTop - 2) * uiScale), (int) Math.ceil((left + W - 2) * uiScale),
                (int) Math.ceil((bodyBottom + 2) * uiScale));
        float pageIn = Mth.clamp((now - tabSince) / 140f, 0, 1);
        g.pose().pushPose();
        g.pose().translate((1 - pageIn) * 8, 0, 0);
        clipped.clear();
        for (PanelLayout.Placed p : placed) draw(g, p, mouseX, mouseY, now);
        g.pose().popPose();
        g.disableScissor();
        scrollbar(g);
        g.pose().popPose();
        tooltip(g, mouseX, mouseY);
    }

    private void frame(GuiGraphics g) {
        int x = left, y = top, r = left + W;
        ForgeFrame.window(g::fill, x, y, W, panelH, panel.subject().hashCode());
        int accent = ForgeKit.BLACK | panel.accent();
        Component t = title.copy().withStyle(Style.EMPTY.withColor(panel.accent()));
        g.drawCenteredString(font, t, x + W / 2, y + 9, accent);
        int tw = font.width(t) / 2 + 8;
        ForgeFrame.rule(g::fill, x + PAD, x + W / 2 - tw, y + 13);
        ForgeFrame.rule(g::fill, x + W / 2 + tw, r - PAD, y + 13);
    }

    private void tabs(GuiGraphics g, int mx, int my) {
        if (panel.pages().size() < 2) return;
        int x = left + PAD, y = top + HEADER - 2;
        for (int i = 0; i < panel.pages().size(); i++) {
            Component name = text(panel.pages().get(i).title());
            int w = font.width(name) + 14;
            boolean sel = i == tab, over = mx >= x && mx < x + w && my >= y && my < y + TAB_H;
            g.fill(x, y, x + w, y + TAB_H, sel ? PLATE_HOVER : over ? PLATE : ForgeKit.Panel.TAB_IDLE);
            g.renderOutline(x, y, w, TAB_H, sel ? BRASS : BRASS_DARK);
            if (sel) g.fill(x + 1, y + TAB_H - 2, x + w - 1, y + TAB_H - 1, ForgeKit.BLACK | panel.accent());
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
        g.fill(x, bodyTop, x + 2, bodyBottom, ForgeKit.shade(0x30));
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
        int accent = ForgeKit.BLACK | panel.accent();
        switch (w.kind()) {
            case Widgets.HEADING -> {
                Component t = text(w.prop("text"));
                int tw = fit(g, t, p.x(), p.y() + 2, p.w(), BRASS_LIGHT, false, true, key) + 4;
                g.fill(p.x() + tw, p.y() + 6, p.x() + p.w(), p.y() + 7, BRASS_DARK);
                g.fill(p.x() + tw, p.y() + 7, p.x() + p.w(), p.y() + 8, ForgeKit.light(0x14));
            }
            case Widgets.COLUMN -> {
                if (w.bool("card", false)) card(g, p, w);
            }
            case Widgets.TEXT -> {
                int y = p.y(), x = p.x(), width = p.w();
                if (w.prop("item") != null) {
                    icon(g, w.str("item", ""), x, y);
                    x += PanelLayout.ICON + 4;
                    width -= PanelLayout.ICON + 4;
                    List<FormattedCharSequence> lines = font.split(text(w.prop("text")), Math.max(10, width));
                    y += Math.max(0, (PanelLayout.ICON - lines.size() * 10) / 2 + 1);
                }
                for (FormattedCharSequence line : font.split(text(w.prop("text")), Math.max(10, width))) {
                    g.drawString(font, line, x, y, INK, false);
                    y += 10;
                }
            }
            case Widgets.PIPS -> {
                int n = (int) w.num("count", 0), at = (int) w.num("at", 0), step = PanelLayout.PIP + PanelLayout.PIP_GAP;
                int per = Math.max(1, (p.w() + PanelLayout.PIP_GAP) / step), color = ForgeKit.BLACK | (int) w.num("color", panel.accent());
                for (int i = 0; i < n; i++) {
                    int x = p.x() + (i % per) * step, y = p.y() + (i / per) * step;
                    g.fill(x, y, x + PanelLayout.PIP, y + PanelLayout.PIP, i < at ? color : ForgeKit.Panel.PIP_EMPTY);
                    if (i < at) g.fill(x, y, x + PanelLayout.PIP, y + 1, ForgeKit.light(0x50));
                    else g.renderOutline(x, y, PanelLayout.PIP, PanelLayout.PIP, BRASS_DARK);
                }
            }
            case Widgets.BUTTON -> {
                boolean danger = "danger".equals(w.str("style", ""));
                boolean asking = w.id().equals(confirming) && now - confirmAt < CONFIRM_MS;
                Component t = asking ? Component.translatable("panel.relicforge.confirm") : text(w.prop("text"));
                plate(g, p, enabled, h, danger ? DANGER : accent, asking);
                fit(g, t, p.x() + p.w() / 2, p.y() + (p.h() - 8) / 2, p.w() - 8, !enabled ? MUTED : asking ? ForgeKit.Panel.ASKING : INK, true, true, key);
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
                fit(g, text(w.prop("text")), bx + 15, p.y() + 4, p.w() - 15, enabled ? lerp(INK, ForgeKit.WHITE, h) : MUTED, false, false, key);
            }
            case Widgets.SLIDER -> slider(g, p, w, enabled, h, accent);
            case Widgets.INPUT -> input(g, p, w, enabled, h, now);
            case Widgets.GAUGE -> {
                double max = Math.max(1e-6, w.num("max", 1)), target = Mth.clamp(w.num("value", 0) / max, 0, 1);
                float f = fill.merge(key, (float) target, (a, b) -> a);
                f += ((float) target - f) * 0.2f;
                fill.put(key, f);
                int color = ForgeKit.BLACK | (int) w.num("color", panel.accent());
                g.fill(p.x(), p.y() + 2, p.x() + p.w(), p.y() + p.h() - 2, FIELD);
                g.fillGradient(p.x() + 1, p.y() + 3, p.x() + 1 + (int) ((p.w() - 2) * f), p.y() + p.h() - 3, color, darken(color));
                g.renderOutline(p.x(), p.y() + 2, p.w(), p.h() - 4, BRASS_DARK);
                fit(g, text(w.prop("text")), p.x() + p.w() / 2, p.y() + (p.h() - 8) / 2, p.w() - 6, INK, true, true, key);
            }
            case Widgets.PREVIEW -> preview(g, p, w, mx, my);
            case Widgets.STRIP -> strip(g, p, w, mx, my, accent);
            case Widgets.SLATE -> slate(g, p, w, mx, my, accent);
            case Widgets.WRIT -> {
                // P14b: zoomed or panned, nothing drawn past the widget.
                g.enableScissor((int) ((p.x() + 1) * uiScale), (int) ((p.y() + 1) * uiScale), (int) Math.ceil((p.x() + p.w() - 1) * uiScale),
                        (int) Math.ceil((p.y() + p.h() - 1) * uiScale));
                writ(g, p, w, mx, my, accent);
                g.disableScissor();
            }
            case Widgets.WRIT_GRID -> writGrid(g, p, w, mx, my, accent);
            default -> {}
        }
    }

    /** A titled card (the writ page's Quill, Hand, Ink and Trace): a dark plate, brass rules, bolts in its corners. */
    private void card(GuiGraphics g, PanelLayout.Placed p, Widget w) {
        int x = p.x(), y = p.y(), r = x + p.w(), b = y + p.h();
        g.fill(x, y, r, b, ForgeKit.Panel.VEIL);
        g.renderOutline(x, y, p.w(), p.h(), BRASS);
        g.renderOutline(x + 2, y + 2, p.w() - 4, p.h() - 4, ForgeKit.Panel.VEIL_EDGE);
        for (int[] c : new int[][] {{x, y}, {r - 3, y}, {x, b - 3}, {r - 3, b - 3}}) {
            g.fill(c[0], c[1], c[0] + 3, c[1] + 3, BRASS_DARK);
            g.fill(c[0] + 1, c[1] + 1, c[0] + 2, c[1] + 2, BRASS_LIGHT);
        }
        String t = text(w.prop("title")).getString().toUpperCase(java.util.Locale.ROOT);
        g.drawString(font, Component.literal(t).withStyle(s -> s.withBold(true)),
                x + PanelLayout.CARD_PAD, y + 4, BRASS_LIGHT, false);
    }

    /** An item's icon in a little slot. */
    private void icon(GuiGraphics g, String item, int x, int y) {
        int side = PanelLayout.ICON;
        g.fill(x, y, x + side, y + side, FIELD);
        g.renderOutline(x, y, side, side, BRASS);
        ResourceLocation id = ResourceLocation.tryParse(item);
        net.minecraft.world.item.Item it = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
        if (it != null && it != net.minecraft.world.item.Items.AIR) g.renderItem(new net.minecraft.world.item.ItemStack(it), x + 1, y + 1);
    }

    // --- the slate (rf90) -----------------------------------------------------------------------------

    /** The square the slate fills: x, y, side. */
    private static int[] slateBox(PanelLayout.Placed p) {
        int side = Math.min(p.w(), p.h());
        return new int[] {p.x() + (p.w() - side) / 2, p.y(), side};
    }

    /** A slate dot's place on screen. */
    private static double[] dotAt(int[] box, Hex h) {
        double[] uv = Slate.uv(h);
        return new double[] {box[0] + uv[0] * box[2], box[1] + uv[1] * box[2]};
    }

    /** The slate dot under the mouse, or null when it's not near enough to one. */
    private static Hex dotUnder(int[] box, double mx, double my) {
        double sp = Slate.SPACING * box[2];
        Hex h = Hex.nearest(mx - box[0] - box[2] / 2.0, my - box[1] - box[2] / 2.0, sp);
        if (!Slate.on(h)) return null;
        double[] at = dotAt(box, h);
        return Math.hypot(at[0] - mx, at[1] - my) <= sp * 0.42 ? h : null;
    }

    private void slate(GuiGraphics g, PanelLayout.Placed p, Widget w, int mx, int my, int accent) {
        int[] box = slateBox(p);
        int x = box[0], y = box[1], side = box[2];
        // The face itself, its texture blown up, a little shaded so the lines read.
        g.fill(x - 2, y - 2, x + side + 2, y + side + 2, EDGE);
        ResourceLocation id = ResourceLocation.tryParse(w.str("block", "minecraft:stone"));
        Block block = id == null ? null : ForgeRegistries.BLOCKS.getValue(id);
        if (block != null && minecraft != null) {
            BlockState state = block.defaultBlockState();
            TextureAtlasSprite sprite = minecraft.getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
            g.blit(x, y, 0, side, side, sprite);
        }
        g.fillGradient(x, y, x + side, y + side, ForgeKit.shade(0x30), ForgeKit.shade(0x60));
        g.renderOutline(x - 1, y - 1, side + 2, side + 2, w.enabled() ? BRASS : BRASS_DARK);
        double sp = Slate.SPACING * side;
        boolean writ = w.bool("writ", false);
        if (writ) cutJuice(g, w, x, y, side, accent);
        // Cut runes: a dark groove with a lit lower lip.
        for (Object o : w.list("carved")) {
            Stroke st = Stroke.decode(String.valueOf(o));
            if (st != null) path(g, box, st.points(), 3.2f, ForgeKit.Panel.GROOVE, ForgeKit.Panel.GROOVE_LIGHT);
        }
        // Pencilled runes: chalk.
        for (Object o : w.list("draft")) {
            Stroke st = Stroke.decode(String.valueOf(o));
            if (st != null) path(g, box, st.points(), 2.2f, ForgeKit.Panel.CHALK, 0);
        }
        if (!sent.isEmpty() && w.id().equals(sentOn)) path(g, box, sent, 2.2f, ForgeKit.Panel.CHALK_SENT, 0);
        // Dots, brighter near the pointer.
        Hex under = w.enabled() ? dotUnder(box, mx, my) : null;
        for (Hex h : Slate.dots()) {
            double[] at = dotAt(box, h);
            double d = Math.hypot(at[0] - mx, at[1] - my) / (sp * 3);
            int a = (int) Mth.clamp(110 + (1 - d) * 140, 90, 250);
            // While an awl is drawing, the dots it could reach next wake in the frame's colour.
            boolean wakes = writ && w.id().equals(drawingOn) && d * 3 < 1.8;
            int c = h.equals(under) ? accent : wakes ? (a << 24) | ForgeKit.rgb(accent) : (a << 24) | ForgeKit.Panel.HOLE;
            int r = h.equals(under) || wakes ? 2 : 1;
            g.fill((int) at[0] - r, (int) at[1] - r, (int) at[0] + r + (r == 1 ? 1 : 0), (int) at[1] + r + (r == 1 ? 1 : 0), c);
        }
        // The stroke under the pointer.
        if (w.id().equals(drawingOn) && !drawing.isEmpty()) {
            path(g, box, drawing, 2.6f, accent, 0);
            double[] last = dotAt(box, drawing.get(drawing.size() - 1));
            line(g, last[0], last[1], mx, my, 1.2f, ForgeKit.rgb(accent) | ForgeKit.shade(0x80));
        }
        // The awl itself at the pointer: a steel tip, a brass handle.
        if (writ && w.enabled() && mx >= x && my >= y && mx < x + side && my < y + side) {
            line(g, mx, my, mx + 5, my - 5, 1.2f, ForgeKit.Panel.STYLUS_TIP);
            line(g, mx + 4, my - 4, mx + 11, my - 11, 2.8f, ForgeKit.Panel.STYLUS);
            line(g, mx + 4.5, my - 5.5, mx + 10.5, my - 11.5, 1f, ForgeKit.Panel.STYLUS_LIGHT);
        }
    }

    /**
     * A writ cell slate's cartouche behind its glyph, and the moment it's cut: the frame rings in from small with a burst of
     * rays and a lift (a scratch with no frame for a stroke the quill can't read).
     */
    private void cutJuice(GuiGraphics g, Widget w, int x, int y, int side, int accent) {
        String carved = String.join("|", w.list("carved").stream().map(String::valueOf).toList());
        String before = carvedSeen.put(w.id(), carved);
        char look = w.str("look", "x").isEmpty() ? 'x' : w.str("look", "x").charAt(0);
        long now = Util.getMillis();
        if (before != null && before.isEmpty() && !carved.isEmpty() && now - cutSentAt < 3000) {
            cutAt.put(w.id(), now);
            cutSentAt = 0;
            play(com.jams.relicforge.registry.ModSounds.juice(look == 'x' ? "writ_scratch" : "writ_lift"), look == 'x' ? 1f : 1.1f,
                    com.jams.relicforge.client.ClientConfig.writSound());
        }
        if (carved.isEmpty() || look == 'x') return;
        double t = Mth.clamp((now - cutAt.getOrDefault(w.id(), 0L)) / (double) CUT_MS, 0, 1);
        double ease = 1 - Math.pow(1 - t, 3), span = side * (0.7 + 0.3 * ease);
        int ring = ForgeKit.BLACK | com.jams.relicforge.core.rune.works.GlyphArt.lighten(ForgeKit.rgb(accent), (1 - ease) * 0.6);
        art(g, com.jams.relicforge.core.rune.works.GlyphArt.frame(look, x + (side - span) / 2, y + (side - span) / 2, span, ring));
        if (t < 1) {
            double cx = x + side / 2.0, cy = y + side / 2.0;
            int a = (int) ((1 - t) * 220);
            for (int i = 0; i < 12; i++) {
                double ang = i * Math.PI / 6 + t * 0.4, r0 = side * (0.3 + 0.25 * ease), r1 = r0 + side * 0.12 * (1 - t);
                line(g, cx + Math.cos(ang) * r0, cy + Math.sin(ang) * r0, cx + Math.cos(ang) * r1, cy + Math.sin(ang) * r1, 1.4f,
                        (a << 24) | ForgeKit.rgb(com.jams.relicforge.core.rune.works.GlyphArt.lighten(ForgeKit.rgb(accent), 0.5)));
            }
        }
    }

    // --- a writ's wall (design automation/inscriptions/writs-design.md) ---------------------------------

    /** Where a writ's wall sits in its widget: its blocks, the first block's corner on screen, pixels to a block. */
    private record WritBox(java.util.Set<com.jams.relicforge.core.rune.works.WritLattice.Spot> wall, double x0, double y0, double scale,
                           int minA, int minB) {
        double[] at(Hex h) {
            double[] uv = com.jams.relicforge.core.rune.works.WritLattice.uv(h);
            return new double[] {x0 + (uv[0] - minA) * scale, y0 + (uv[1] - minB) * scale};
        }
    }

    private WritBox writBox(PanelLayout.Placed p, Widget w) {
        java.util.Set<com.jams.relicforge.core.rune.works.WritLattice.Spot> wall = new java.util.LinkedHashSet<>();
        for (Object o : w.list("wall")) {
            var s = com.jams.relicforge.core.rune.works.WritPanel.spot(String.valueOf(o));
            if (s != null) wall.add(s);
        }
        int minA = 0, maxA = 0, minB = 0, maxB = 0;
        for (var s : wall) {
            minA = Math.min(minA, s.a());
            maxA = Math.max(maxA, s.a());
            minB = Math.min(minB, s.b());
            maxB = Math.max(maxB, s.b());
        }
        int wide = maxA - minA + 1, high = maxB - minB + 1;
        // P14b: zoomed (wheel) and panned (middle drag) about the fitted view; the pan is kept inside the wall.
        double scale = Math.min((p.w() - 4) / (double) wide, (p.h() - 4) / (double) high) * zooms.getOrDefault(w.id(), 1.0);
        double[] pan = pans.computeIfAbsent(w.id(), k -> new double[] {0, 0});
        double spareX = Math.max(0, wide * scale - (p.w() - 4)), spareY = Math.max(0, high * scale - (p.h() - 4));
        pan[0] = Math.max(-spareX / 2, Math.min(spareX / 2, Double.isNaN(pan[0]) ? 0 : pan[0]));
        pan[1] = Math.max(-spareY / 2, Math.min(spareY / 2, Double.isNaN(pan[1]) ? 0 : pan[1]));
        return new WritBox(wall, p.x() + (p.w() - wide * scale) / 2 - pan[0], p.y() + (p.h() - high * scale) / 2 - pan[1], scale, minA, minB);
    }

    private static Hex writDotUnder(WritBox box, double mx, double my) {
        double u = (mx - box.x0()) / box.scale() + box.minA(), v = (my - box.y0()) / box.scale() + box.minB();
        Hex h = com.jams.relicforge.core.rune.works.WritLattice.nearest(u, v);
        if (!com.jams.relicforge.core.rune.works.WritLattice.on(box.wall(), h)) return null;
        double[] at = box.at(h);
        return Math.hypot(at[0] - mx, at[1] - my) <= com.jams.relicforge.core.rune.works.WritLattice.SPACING * box.scale() * 0.42 ? h : null;
    }

    private void writ(GuiGraphics g, PanelLayout.Placed p, Widget w, int mx, int my, int accent) {
        WritBox box = writBox(p, w);
        int tile = (int) Math.floor(box.scale());
        ResourceLocation id = ResourceLocation.tryParse(w.str("block", "minecraft:stone"));
        Block block = id == null ? null : ForgeRegistries.BLOCKS.getValue(id);
        TextureAtlasSprite sprite = block == null || minecraft == null ? null
                : minecraft.getBlockRenderer().getBlockModelShaper().getParticleIcon(block.defaultBlockState());
        // The wall's blocks, each its own tile, the seams showing.
        for (var s : box.wall()) {
            int x = (int) Math.round(box.x0() + (s.a() - box.minA()) * box.scale()), y = (int) Math.round(box.y0() + (s.b() - box.minB()) * box.scale());
            g.fill(x - 1, y - 1, x + tile + 1, y + tile + 1, EDGE);
            if (sprite != null) g.blit(x, y, 0, tile, tile, sprite);
            g.fillGradient(x, y, x + tile, y + tile, ForgeKit.shade(0x30), ForgeKit.shade(0x60));
        }
        java.util.function.Function<Hex, double[]> at = box::at;
        float groove = (float) Math.max(1.4, box.scale() * 0.05);
        List<Object> carved = w.list("carved"), marks = w.list("marks");
        // A grand rubbing's stencil, faint under everything, to trace over.
        for (Object o : w.list("ghost")) {
            Stroke st = Stroke.decode(String.valueOf(o), com.jams.relicforge.core.rune.works.WritPanel.LINE_CHARS);
            if (st != null) path(g, at, st.points(), groove, ForgeKit.Panel.CHALK_FAINT, 0);
        }
        for (int i = 0; i < carved.size(); i++) {
            Stroke st = Stroke.decode(String.valueOf(carved.get(i)), com.jams.relicforge.core.rune.works.WritPanel.LINE_CHARS);
            if (st == null) continue;
            int mark = i < marks.size() && marks.get(i) instanceof Number n ? n.intValue() : 0;
            path(g, at, st.points(), groove + 0.8f, ForgeKit.Panel.GROOVE, ForgeKit.Panel.GROOVE_LIGHT);
            int c = switch (mark) {
                case com.jams.relicforge.core.rune.works.Writs.LIT -> ForgeKit.BLACK | accent;
                case com.jams.relicforge.core.rune.works.Writs.DIM -> ForgeKit.Panel.DIM;
                case com.jams.relicforge.core.rune.works.Writs.CRACKED -> ForgeKit.Panel.CRACKED;
                default -> 0;
            };
            if (c != 0) path(g, at, st.points(), Math.max(1f, groove * 0.5f), c, 0);
        }
        for (Object o : w.list("draft")) {
            Stroke st = Stroke.decode(String.valueOf(o), com.jams.relicforge.core.rune.works.WritPanel.LINE_CHARS);
            if (st != null) path(g, at, st.points(), groove, ForgeKit.Panel.CHALK, 0);
        }
        if (!sent.isEmpty() && w.id().equals(sentOn)) path(g, at, sent, groove, ForgeKit.Panel.CHALK_SENT, 0);
        Hex under = w.enabled() ? writDotUnder(box, mx, my) : null;
        double sp = com.jams.relicforge.core.rune.works.WritLattice.SPACING * box.scale();
        for (Hex h : com.jams.relicforge.core.rune.works.WritLattice.dots(box.wall())) {
            double[] d = box.at(h);
            double near = Math.hypot(d[0] - mx, d[1] - my) / (sp * 3);
            int a = (int) Mth.clamp(90 + (1 - near) * 140, 70, 240);
            int c = h.equals(under) ? accent : (a << 24) | ForgeKit.Panel.HOLE;
            int r = h.equals(under) ? 2 : 1;
            g.fill((int) d[0] - r, (int) d[1] - r, (int) d[0] + r, (int) d[1] + r, c);
        }
        if (w.id().equals(drawingOn) && !drawing.isEmpty()) {
            path(g, at, drawing, groove + 0.4f, accent, 0);
            double[] last = box.at(drawing.get(drawing.size() - 1));
            line(g, last[0], last[1], mx, my, 1.2f, ForgeKit.rgb(accent) | ForgeKit.shade(0x80));
        }
    }

    // --- a writ-language writ's cells (design automation/writ-language) --------------------------------

    /** Where a writ's cells sit in their widget: the wall's blocks, the first cell's corner on screen, pixels to a cell. */
    private record GridBox(java.util.Set<Long> cells, double x0, double y0, double cell, int minC, int minR, boolean pans) {
        double[] corner(int c, int r) {
            return new double[] {x0 + (c - minC) * cell, y0 + (r - minR) * cell};
        }

        double[] centre(int c, int r) {
            return new double[] {x0 + (c - minC + 0.5) * cell, y0 + (r - minR + 0.5) * cell};
        }
    }

    private GridBox gridBox(PanelLayout.Placed p, Widget w) {
        java.util.Set<com.jams.relicforge.core.rune.works.WritLattice.Spot> wall = new java.util.LinkedHashSet<>();
        for (Object o : w.list("wall")) {
            var s = com.jams.relicforge.core.rune.works.WritPanel.spot(String.valueOf(o));
            if (s != null) wall.add(s);
        }
        java.util.Set<Long> cells = com.jams.relicforge.core.rune.works.WritGrid.cells(wall);
        int minC = Integer.MAX_VALUE, maxC = Integer.MIN_VALUE, minR = Integer.MAX_VALUE, maxR = Integer.MIN_VALUE;
        for (long k : cells) {
            int c = com.jams.relicforge.core.rune.works.WritGrid.col(k), r = com.jams.relicforge.core.rune.works.WritGrid.row(k);
            minC = Math.min(minC, c);
            maxC = Math.max(maxC, c);
            minR = Math.min(minR, r);
            maxR = Math.max(maxR, r);
        }
        if (cells.isEmpty()) minC = maxC = minR = maxR = 0;
        int wide = maxC - minC + 1, high = maxR - minR + 1;
        int[] seal = cellOf(w.str("seal", ""));
        double[] pan = pans.computeIfAbsent(w.id(), k -> new double[] {Double.NaN, Double.NaN});
        var v = com.jams.relicforge.core.rune.works.WritView.box(p.x(), p.y(), p.w(), p.h(), wide, high,
                seal == null ? -1 : seal[0] - minC, seal == null ? -1 : seal[1] - minR, pan, zooms.getOrDefault(w.id(), 1.0));
        return new GridBox(cells, v.x0(), v.y0(), v.cell(), minC, minR, v.pans());
    }

    private static Long cellUnder(GridBox b, PanelLayout.Placed p, double mx, double my) {
        if (mx < p.x() || my < p.y() || mx >= p.x() + p.w() || my >= p.y() + p.h()) return null;
        int c = (int) Math.floor((mx - b.x0()) / b.cell()) + b.minC(), r = (int) Math.floor((my - b.y0()) / b.cell()) + b.minR();
        long k = com.jams.relicforge.core.rune.works.WritGrid.key(c, r);
        return b.cells().contains(k) ? k : null;
    }

    /** A path entry's flask: its grade (-1 for none) and how far it has cooled, in hundredths. */
    private static int[] flaskOf(String s) {
        String[] p = s.split(",");
        try {
            return p.length < 4 ? new int[] {-1, 0} : new int[] {Integer.parseInt(p[2]), (int) Math.round(Double.parseDouble(p[3]) * 100)};
        } catch (RuntimeException e) {
            return new int[] {-1, 0};
        }
    }

    private static int[] cellOf(String s) {
        String[] p = s.split(",");
        try {
            return new int[] {Integer.parseInt(p[0]), Integer.parseInt(p[1])};
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void ring(GuiGraphics g, double cx, double cy, double rad, int sides, double turn, float width, int color) {
        for (int i = 0; i < sides; i++) {
            double a0 = turn + i * Math.PI * 2 / sides, a1 = turn + (i + 1) * Math.PI * 2 / sides;
            line(g, cx + Math.cos(a0) * rad, cy + Math.sin(a0) * rad, cx + Math.cos(a1) * rad, cy + Math.sin(a1) * rad, width, color);
        }
    }

    private void writGrid(GuiGraphics g, PanelLayout.Placed p, Widget w, int mx, int my, int accent) {
        // Its own frame, and nothing drawn past it when it's panned.
        g.fill(p.x(), p.y(), p.x() + p.w(), p.y() + p.h(), ForgeKit.shade(0x40));
        g.renderOutline(p.x(), p.y(), p.w(), p.h(), BRASS_DARK);
        g.enableScissor((int) ((p.x() + 1) * uiScale), (int) ((p.y() + 1) * uiScale), (int) Math.ceil((p.x() + p.w() - 1) * uiScale),
                (int) Math.ceil((p.y() + p.h() - 1) * uiScale));
        writGridInside(g, p, w, mx, my, accent);
        g.disableScissor();
        GridBox box = gridBox(p, w);
        if (box.pans()) {
            // A hint that there's more: the grip mark in its corner.
            Component hint = Component.translatable("panel.relicforge.writ.pan");
            int hx = p.x() + p.w() - font.width(hint) - 4, hy = p.y() + p.h() - 11;
            g.fill(hx - 3, hy - 2, p.x() + p.w() - 1, p.y() + p.h() - 1, ForgeKit.Panel.HINT_BACK);
            g.drawString(font, hint, hx, hy, ForgeKit.Panel.HINT, false);
        }
    }

    private void writGridInside(GuiGraphics g, PanelLayout.Placed p, Widget w, int mx, int my, int accent) {
        GridBox box = gridBox(p, w);
        double cell = box.cell();
        ResourceLocation id = ResourceLocation.tryParse(w.str("block", "minecraft:stone"));
        Block block = id == null ? null : ForgeRegistries.BLOCKS.getValue(id);
        TextureAtlasSprite sprite = block == null || minecraft == null ? null
                : minecraft.getBlockRenderer().getBlockModelShaper().getParticleIcon(block.defaultBlockState());
        int tile = (int) Math.floor(cell * 2);
        for (long k : box.cells()) {
            int c = com.jams.relicforge.core.rune.works.WritGrid.col(k), r = com.jams.relicforge.core.rune.works.WritGrid.row(k);
            if (Math.floorMod(c, 2) != 0 || Math.floorMod(r, 2) != 0) continue;
            double[] at = box.corner(c, r);
            int x = (int) Math.round(at[0]), y = (int) Math.round(at[1]);
            // The stone being carved on, each block its own tile with dark seams, so the carver sees what each cell is cut into;
            // its cells marked faintly.
            g.fill(x - 1, y - 1, x + tile + 1, y + tile + 1, EDGE);
            if (sprite != null) g.blit(x, y, 0, tile, tile, sprite);
            g.fillGradient(x, y, x + tile, y + tile, ForgeKit.shade(0x10), ForgeKit.shade(0x38));
            g.fill(x + tile / 2, y + 2, x + tile / 2 + 1, y + tile - 2, ForgeKit.Panel.GRID);
            g.fill(x + 2, y + tile / 2, x + tile - 2, y + tile / 2 + 1, ForgeKit.Panel.GRID);
        }
        Long hover = w.enabled() ? cellUnder(box, p, mx, my) : null;
        if (hover != null) {
            double[] at = box.corner(com.jams.relicforge.core.rune.works.WritGrid.col(hover), com.jams.relicforge.core.rune.works.WritGrid.row(hover));
            g.fill((int) at[0] + 1, (int) at[1] + 1, (int) (at[0] + cell) - 1, (int) (at[1] + cell) - 1, ForgeKit.Panel.CELL);
        }
        // The quill's path last cycle, up to the step shown, under the glyphs.
        List<Object> path = w.list("path");
        float thread = (float) Math.max(1.2, cell * 0.06);
        for (int i = 0; i + 1 < path.size(); i++) {
            int[] a = cellOf(String.valueOf(path.get(i))), b = cellOf(String.valueOf(path.get(i + 1)));
            if (a == null || b == null || Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) != 1) continue; // a Gate's hop isn't drawn
            double[] pa = box.centre(a[0], a[1]), pb = box.centre(b[0], b[1]);
            // A flask carried colours the thread by its grade and how far it has cooled.
            int[] flask = flaskOf(String.valueOf(path.get(i + 1)));
            int colour = com.jams.relicforge.core.rune.works.WritPage.thread(flask[0], flask[1] / 100.0, com.jams.relicforge.core.rune.works.GlyphArt.WIRE);
            float width = (float) (thread * com.jams.relicforge.core.rune.works.WritPage.threadWidth(flask[0]));
            if (flask[0] >= 0) art(g, List.of(new com.jams.relicforge.core.rune.works.GlyphArt.Line(pa[0], pa[1], pb[0], pb[1], width * 3, colour | ForgeKit.shade(0x40))));
            art(g, List.of(new com.jams.relicforge.core.rune.works.GlyphArt.Line(pa[0], pa[1], pb[0], pb[1], width, colour | ForgeKit.shade(0xE0))));
        }
        // Bare cells the quill crossed are wiring: a red knot on each, and each cell's first beat numbered in its corner.
        java.util.Set<String> glyphCells = new java.util.HashSet<>();
        for (Object o : w.list("cells")) {
            String[] parts = String.valueOf(o).split(",", 3);
            if (parts.length >= 2) glyphCells.add(parts[0] + "," + parts[1]);
        }
        java.util.Set<String> numbered = new java.util.HashSet<>();
        for (int i = 0; i < path.size(); i++) {
            int[] a = cellOf(String.valueOf(path.get(i)));
            if (a == null || !numbered.add(a[0] + "," + a[1])) continue;
            if (!glyphCells.contains(a[0] + "," + a[1])) {
                double[] c = box.centre(a[0], a[1]);
                diamond(g, c[0], c[1], Math.max(2, cell * 0.1), ForgeKit.BLACK | com.jams.relicforge.core.rune.works.GlyphArt.WIRE);
            }
            if (cell >= 14) {
                double[] c = box.corner(a[0], a[1]);
                g.pose().pushPose();
                g.pose().translate(c[0] + 1.5, c[1] + 1.5, 0);
                g.pose().scale(0.5f, 0.5f, 1);
                g.drawString(font, Integer.toString(i + 1), 0, 0, ForgeKit.Panel.NUMBER, true);
                g.pose().popPose();
            }
        }
        float groove = (float) Math.max(1.2, cell * 0.05);
        // Each glyph's first and last dot on the page, and its colour, to join ligatures after.
        Map<Long, Stroke> strokes = new java.util.LinkedHashMap<>();
        Map<Long, double[]> ends = new java.util.HashMap<>();
        Map<Long, Integer> colours = new java.util.HashMap<>();
        java.util.Set<Long> joinable = new java.util.HashSet<>(), great = new java.util.HashSet<>();
        for (Object o : w.list("cells")) {
            String[] parts = String.valueOf(o).split(",", 4);
            if (parts.length < 4) continue;
            int[] at = cellOf(parts[0] + "," + parts[1]);
            Stroke st = Stroke.decode(parts[3], com.jams.relicforge.core.rune.works.WritPanel.LINE_CHARS);
            if (at == null || st == null) continue;
            char raw = parts[2].isEmpty() ? 'x' : parts[2].charAt(0);
            // Upper case: a great glyph, drawn across its whole block face.
            boolean big = Character.isUpperCase(raw);
            char look = Character.toLowerCase(raw);
            double span = big ? cell * 2 : cell;
            double[] c0 = box.corner(at[0], at[1]), mid = big ? new double[] {c0[0] + cell, c0[1] + cell} : box.centre(at[0], at[1]);
            if (look == 'g') {
                // A rubbing's glyph to trace: its line alone, faint, with no cartouche.
                double[] gf = com.jams.relicforge.core.rune.works.WritPage.fit(st, com.jams.relicforge.core.rune.works.GlyphArt.INSET_FIT);
                path(g, h -> {
                    double[] uv = com.jams.relicforge.core.rune.Slate.uv(h);
                    return new double[] {c0[0] + (gf[0] + uv[0] * gf[2]) * span, c0[1] + (gf[1] + uv[1] * gf[2]) * span};
                }, st.points(), Math.max(0.8f, groove * 0.6f), ForgeKit.Panel.CHALK_GHOST, 0);
                continue;
            }
            int lit = switch (look) {
                case 'x' -> ForgeFrame.MUTED;
                case 'd' -> ForgeKit.Panel.CRACKED;
                default -> ForgeKit.BLACK | accent;
            };
            // Its cartouche and the glyph as drawn on its slate (core.rune.works.GlyphArt, as the previews draw it).
            art(g, com.jams.relicforge.core.rune.works.GlyphArt.cartouche(look, st, c0[0], c0[1], span, ForgeKit.rgb(accent)));
            double[] fit = com.jams.relicforge.core.rune.works.WritPage.fit(st, com.jams.relicforge.core.rune.works.GlyphArt.INSET_FIT);
            java.util.function.Function<Hex, double[]> dot = h -> {
                double[] uv = com.jams.relicforge.core.rune.Slate.uv(h);
                return new double[] {c0[0] + (fit[0] + uv[0] * fit[2]) * span, c0[1] + (fit[1] + uv[1] * fit[2]) * span};
            };
            long key = com.jams.relicforge.core.rune.works.WritGrid.key(at[0], at[1]);
            double[] a0 = dot.apply(st.points().get(0)), a1 = dot.apply(st.points().get(st.points().size() - 1));
            strokes.put(key, st);
            ends.put(key, new double[] {a0[0], a0[1], a1[0], a1[1]});
            colours.put(key, lit);
            if (look != 'x' && look != 'd') joinable.add(key);
            if (big) great.add(key);
        }
        // Ligatures: the groove runs on from one glyph into the next, one cartouche round both.
        com.jams.relicforge.core.rune.works.WritJoins.ligatures(strokes, joinable, com.jams.relicforge.core.rune.works.WritJoins.covered(great), java.util.Set.of())
                .forEach((from, to) -> {
                    double[] x = ends.get(from), y = ends.get(to);
                    int lc = colours.get(from);
                    art(g, List.of(new com.jams.relicforge.core.rune.works.GlyphArt.Line(x[2], x[3], y[0], y[1], Math.max(0.7, cell * 0.1), ForgeKit.rgb(lc) | ForgeKit.shade(0x38)),
                            new com.jams.relicforge.core.rune.works.GlyphArt.Line(x[2], x[3], y[0], y[1], Math.max(0.7, cell * 0.034), lc)));
                    int c1 = com.jams.relicforge.core.rune.works.WritGrid.col(from), r1 = com.jams.relicforge.core.rune.works.WritGrid.row(from);
                    int c2 = com.jams.relicforge.core.rune.works.WritGrid.col(to), r2 = com.jams.relicforge.core.rune.works.WritGrid.row(to);
                    double[] lo = box.corner(Math.min(c1, c2), Math.min(r1, r2));
                    int wcells = Math.abs(c1 - c2) + 1, hcells = Math.abs(r1 - r2) + 1;
                    g.renderOutline((int) lo[0] + 1, (int) lo[1] + 1, (int) Math.round(cell * wcells) - 2, (int) Math.round(cell * hcells) - 2,
                            ForgeKit.rgb(colours.get(from)) | ForgeKit.shade(0x70));
                });
        // Where the quill stands at the step shown, where it went wrong, and the picked cell.
        if (!path.isEmpty()) {
            int[] at = cellOf(String.valueOf(path.get(path.size() - 1)));
            if (at != null) {
                double[] c = box.centre(at[0], at[1]);
                double pulse = 1.5 + Math.sin(System.currentTimeMillis() / 160.0);
                g.fill((int) (c[0] - pulse), (int) (c[1] - pulse), (int) (c[0] + pulse + 1), (int) (c[1] + pulse + 1), ForgeKit.Panel.PULSE);
            }
        }
        for (String[] mark : new String[][] {{w.str("error", ""), "E"}, {w.str("picked", ""), "P"}}) {
            int[] at = mark[0].isEmpty() ? null : cellOf(mark[0]);
            if (at == null) continue;
            double[] c = box.corner(at[0], at[1]);
            g.renderOutline((int) c[0], (int) c[1], (int) Math.round(cell), (int) Math.round(cell), mark[1].equals("E") ? ForgeKit.Panel.MARK_ERROR : ForgeKit.Panel.MARK);
        }
    }

    /** A small square stood on its corner, {@code r} from its middle to each point. */
    private static void diamond(GuiGraphics g, double cx, double cy, double r, int color) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(45));
        float s = (float) (r / Math.sqrt(2));
        g.pose().scale(s / 4, s / 4, 1);
        g.fill(-4, -4, 4, 4, color);
        g.fill(-2, -2, 2, 2, ForgeKit.light(0x60));
        g.pose().popPose();
    }

    private void path(GuiGraphics g, int[] box, List<Hex> pts, float width, int color, int lip) {
        path(g, h -> dotAt(box, h), pts, width, color, lip);
    }

    /** Lines through the dots of a stroke; {@code lip}, if set, a lit edge just below each. */
    private void path(GuiGraphics g, java.util.function.Function<Hex, double[]> dotAt, List<Hex> pts, float width, int color, int lip) {
        for (int i = 0; i + 1 < pts.size(); i++) {
            double[] a = dotAt.apply(pts.get(i)), b = dotAt.apply(pts.get(i + 1));
            if (lip != 0) line(g, a[0], a[1] + width * 0.55, b[0], b[1] + width * 0.55, 1f, lip);
            line(g, a[0], a[1], b[0], b[1], width, color);
        }
        for (Hex h : pts) {
            double[] at = dotAt.apply(h);
            int r = Math.max(1, Math.round(width / 2));
            g.fill((int) Math.round(at[0]) - r, (int) Math.round(at[1]) - r, (int) Math.round(at[0]) + r, (int) Math.round(at[1]) + r, color);
        }
    }

    /**
     * Shapes drawn smooth (core.rune.works.GlyphArt): each edge fades out over one screen pixel, so thin lines and rings
     * don't stair-step the way filled rectangles do.
     */
    /** Shapes drawn smooth (client.SmoothShapes), at the panel's own scale. */
    private void art(GuiGraphics g, List<com.jams.relicforge.core.rune.works.GlyphArt.Prim> prims) {
        com.jams.relicforge.client.SmoothShapes.draw(g, prims, uiScale);
    }

    private static void line(GuiGraphics g, double x0, double y0, double x1, double y1, float width, int color) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        if (len < 0.5) return;
        g.pose().pushPose();
        g.pose().translate(x0, y0, 0);
        g.pose().mulPose(Axis.ZP.rotation((float) Math.atan2(y1 - y0, x1 - x0)));
        // Drawn at 4x and scaled down, so thin lines stay smooth.
        g.pose().scale(0.25f, 0.25f, 1);
        int hw = Math.max(1, Math.round(width * 2));
        g.fill(0, -hw, (int) Math.round(len * 4), hw, color);
        g.pose().popPose();
    }

    private void slateDrag(double mx, double my) {
        for (PanelLayout.Placed p : placed) {
            if (!p.widget().id().equals(drawingOn)) continue;
            boolean writ = Widgets.WRIT.equals(p.widget().kind());
            Hex h = writ ? writDotUnder(writBox(p, p.widget()), mx, my) : dotUnder(slateBox(p), mx, my);
            if (h == null || drawing.isEmpty() || h.equals(drawing.get(drawing.size() - 1))) return;
            if (drawing.size() >= 2 && h.equals(drawing.get(drawing.size() - 2))) {
                drawing.remove(drawing.size() - 1);                       // backing up undoes a step
                play(SoundEvents.CALCITE_HIT, 0.7f);
            } else if (drawing.get(drawing.size() - 1).dirTo(h) >= 0
                    && drawing.size() <= (writ ? com.jams.relicforge.core.rune.works.Writs.MAX_STEPS : Stroke.MAX_STEPS)) {
                drawing.add(h);
                play(SoundEvents.CALCITE_HIT, 0.9f + drawing.size() * 0.03f);
            }
            return;
        }
    }

    /** A raised brass-edged plate (buttons, cycles), glowing toward the accent when hovered. */
    private void plate(GuiGraphics g, PanelLayout.Placed p, boolean enabled, float h, int edge, boolean lit) {
        int x = p.x(), y = p.y() + 1, w = p.w(), hh = p.h() - 2;
        g.fill(x, y, x + w, y + hh, enabled ? lerp(PLATE, PLATE_HOVER, h) : ForgeKit.Panel.PLATE_OFF);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, enabled ? ForgeKit.light(0x30) : ForgeKit.light(0x10));
        g.fill(x + 1, y + hh - 2, x + w - 1, y + hh - 1, ForgeKit.shade(0x40));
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
        // Between the arrows: each takes 4 px of margin, its glyph and a 3 px gap.
        fit(g, line, p.x() + p.w() / 2, ty, p.w() - 26, enabled ? INK : MUTED, true, true, w.id());
    }

    private void list(GuiGraphics g, PanelLayout.Placed p, Widget w, boolean enabled, int mx, int my, int accent) {
        int y = p.y();
        if (w.prop("label") != null) {
            fit(g, text(w.prop("label")), p.x(), y + 1, p.w(), MUTED, false, false, w.id() + "#label");
            y += PanelLayout.LABEL;
        }
        String sel = w.str("selected", "");
        for (Map<String, Object> o : w.options()) {
            boolean picked = sel.equals(o.get("value"));
            boolean over = enabled && mx >= p.x() && mx < p.x() + p.w() && my >= y && my < y + PanelLayout.OPTION;
            if (picked) {
                g.fill(p.x(), y, p.x() + p.w(), y + PanelLayout.OPTION - 1, ForgeKit.rgb(accent) | ForgeKit.shade(0x50));
                g.fill(p.x(), y, p.x() + 2, y + PanelLayout.OPTION - 1, accent);
            } else if (over) {
                g.fill(p.x(), y, p.x() + p.w(), y + PanelLayout.OPTION - 1, ForgeKit.light(0x20));
            }
            fit(g, text(o.get("text")), p.x() + 6, y + 4, p.w() - 10, picked ? ForgeKit.WHITE : enabled ? INK : MUTED, false, false,
                    w.id() + "#" + o.get("value"));
            y += PanelLayout.OPTION;
        }
    }

    private void slider(GuiGraphics g, PanelLayout.Placed p, Widget w, boolean enabled, float h, int accent) {
        double min = w.num("min", 0), max = w.num("max", 1);
        double v = w.id().equals(dragging) ? dragValue : w.num("value", min);
        int vw = font.width(Txt.number(v));
        fit(g, text(w.prop("label")), p.x(), p.y() + 1, p.w() - vw - 6, MUTED, false, false, w.id());
        g.drawString(font, Txt.number(v), p.x() + p.w() - vw, p.y() + 1, INK, false);
        int ty = p.y() + PanelLayout.LABEL + 7;
        g.fill(p.x(), ty, p.x() + p.w(), ty + 2, FIELD);
        int kx = p.x() + (int) ((p.w() - 6) * (max > min ? (v - min) / (max - min) : 0));
        g.fill(p.x(), ty, kx + 3, ty + 2, enabled ? accent : MUTED);
        g.fill(kx, ty - 4, kx + 6, ty + 6, enabled ? lerp(BRASS, BRASS_LIGHT, h) : BRASS_DARK);
        g.renderOutline(kx, ty - 4, 6, 10, EDGE);
    }

    private void input(GuiGraphics g, PanelLayout.Placed p, Widget w, boolean enabled, float h, long now) {
        fit(g, text(w.prop("label")), p.x(), p.y() + 1, p.w(), MUTED, false, false, w.id());
        int fy = p.y() + PanelLayout.LABEL;
        boolean focused = w.id().equals(focus);
        g.fill(p.x(), fy, p.x() + p.w(), fy + PanelLayout.FIELD - 1, FIELD);
        g.renderOutline(p.x(), fy, p.w(), PanelLayout.FIELD - 1, focused ? ForgeKit.BLACK | panel.accent() : lerp(BRASS_DARK, BRASS, h));
        String value = focused ? typed : w.str("value", "");
        String shown = font.plainSubstrByWidth(value, p.w() - 10, true);
        if (value.isEmpty() && !focused) g.drawString(font, Component.translatable("panel.relicforge.input.hint"), p.x() + 4, fy + 4, ForgeKit.Panel.INPUT_HINT, false);
        g.drawString(font, shown, p.x() + 4, fy + 4, enabled ? INK : MUTED, false);
        if (focused && (now / 400) % 2 == 0) {
            int cx = p.x() + 4 + font.width(shown);
            g.fill(cx, fy + 3, cx + 1, fy + 12, BRASS_LIGHT);
        }
    }

    private void preview(GuiGraphics g, PanelLayout.Placed p, Widget w, int mx, int my) {
        if (com.jams.relicforge.core.rune.works.WorksPanel.SCORES.equals(w.str("type", ""))) {
            scores(g, p, w.str("data", ""));
            return;
        }
        g.fill(p.x(), p.y(), p.x() + p.w(), p.y() + p.h(), ForgeKit.shade(0x50));
        g.renderOutline(p.x(), p.y(), p.w(), p.h(), BRASS_DARK);
        // A soft pool of the accent under the figure.
        int cx = p.x() + p.w() / 2, by = p.y() + p.h() - 10;
        for (int i = 0; i < 4; i++) {
            int rw = p.w() / 2 - 6 - i * 6;
            g.fill(cx - rw, by - 1 + i, cx + rw, by + i, (ForgeKit.rgb(panel.accent()) | (0x18 + i * 0x0C) << 24));
        }
        if ("map".equals(w.str("type", ""))) {
            map(g, p, w.str("data", ""));
            return;
        }
        if ("clay".equals(w.str("type", ""))) {
            clay(g, p, w.str("data", ""), cx, by, mx, my);
            return;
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

    /**
     * A writ's three score charts (design automation/writ-language, "Three scores"): for ink per item, items a minute and
     * cells used, a bar for each spread of the crew's writs, this writ's bar lit, its number under it.
     */
    private void scores(GuiGraphics g, PanelLayout.Placed p, String data) {
        var charts = com.jams.relicforge.core.rune.works.WritScore.decode(data);
        if (charts.isEmpty()) return;
        int gap = 6, cw = (p.w() - gap * (charts.size() - 1)) / charts.size();
        for (int i = 0; i < charts.size(); i++) {
            var c = charts.get(i);
            int x0 = p.x() + i * (cw + gap), top = p.y() + 2, base = p.y() + p.h() - 22;
            g.fill(x0, top, x0 + cw, base + 1, ForgeKit.shade(0x50));
            int most = 1;
            for (int b : c.bars()) most = Math.max(most, b);
            int bw = Math.max(2, (cw - 4) / c.bars().length);
            for (int b = 0; b < c.bars().length; b++) {
                int bx = x0 + 2 + b * bw, bh = c.bars()[b] == 0 ? 0 : Math.max(2, (base - top - 4) * c.bars()[b] / most);
                if (bh > 0) g.fill(bx, base - bh, bx + bw - 1, base, b == c.mine() ? ForgeKit.Panel.MINE : BRASS_DARK);
            }
            g.fill(x0, base, x0 + cw, base + 1, BRASS_DARK);
            Component label = Component.translatable("works.relicforge.score." + c.metric());
            g.drawString(font, label, x0 + (cw - font.width(label)) / 2, base + 3, MUTED, false);
            String v = com.jams.relicforge.core.rune.works.WritScore.shown(c.metric(), c.value());
            g.drawString(font, v, x0 + (cw - font.width(v)) / 2, base + 12, c.mine() >= 0 ? ForgeKit.Panel.MINE : MUTED, false);
        }
    }

    /** A Clay Art figure (cornerstone 45) turning with the mouse; data "design|rgb". */
    private void clay(GuiGraphics g, PanelLayout.Placed p, String data, int cx, int by, int mx, int my) {
        if (minecraft == null || minecraft.level == null) return;
        String[] parts = data.split("\\|");
        com.jams.relicforge.core.clay.ClayDesign d = com.jams.relicforge.core.clay.ClayDesign.byId(parts[0]);
        if (d == null) return;
        com.jams.relicforge.entity.ClayFigure f = clayPreviews.computeIfAbsent(d, k -> com.jams.relicforge.clay.ClayContent.FIGURE.get().create(minecraft.level));
        if (f == null) return;
        int tint;
        try {
            tint = parts.length > 1 ? Integer.parseInt(parts[1]) : com.jams.relicforge.core.clay.ClayPanel.CLAY_RGB;
        } catch (NumberFormatException e) {
            tint = com.jams.relicforge.core.clay.ClayPanel.CLAY_RGB;
        }
        f.previewAs(d, tint);
        float bh = Math.max(0.5f, f.getBbHeight());
        int scale = (int) Math.max(10, Math.min(48, (p.h() - 22) / bh));
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, cx, by - 2, scale, cx - mx, by - p.h() / 2f - my, f);
    }

    /**
     * An Atlas's map (cornerstone 24, core.atlas.AtlasPanel#mapData): the regions round the bearer, charted ones in ink on
     * parchment and the rest in fog, its marks as dots (the one the pen rests on ringed, a trapped one barbed, charted
     * creatures in red) and the bearer as an arrow in the middle.
     */
    private void map(GuiGraphics g, PanelLayout.Placed p, String data) {
        String[] parts = data.split("\\|", -1);
        if (parts.length < 4) return;
        int reach;
        try {
            reach = Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return;
        }
        int side = 2 * reach + 1;
        int cell = Math.max(2, Math.min((p.w() - 8) / side, (p.h() - 8) / side));
        int size = cell * side, x0 = p.x() + (p.w() - size) / 2, y0 = p.y() + (p.h() - size) / 2;
        g.fill(x0 - 2, y0 - 2, x0 + size + 2, y0 + size + 2, ForgeKit.Panel.MAP_EDGE);
        String bits = parts[1];
        for (int i = 0; i < side * side; i++) {
            int nibble = i / 4 < bits.length() ? Character.digit(bits.charAt(i / 4), 16) : 0;
            boolean charted = nibble >= 0 && (nibble & (8 >> (i % 4))) != 0;
            int cx = x0 + (i % side) * cell, cy = y0 + (i / side) * cell;
            // Parchment where it's charted, a little mottled; fog where it isn't.
            int shade = ((i * 7 + i / side * 3) % 5) * 3;
            g.fill(cx, cy, cx + cell, cy + cell, charted ? ForgeKit.BLACK | (0xD8 - shade) << 16 | (0xC8 - shade) << 8 | (0xA0 - shade) : ForgeKit.Panel.MAP_UNCHARTED);
        }
        g.renderOutline(x0 - 2, y0 - 2, size + 4, size + 4, BRASS_DARK);
        double mid = reach + 0.5;
        if (!parts[2].isEmpty()) {
            for (String m : parts[2].split(";")) {
                String[] f = m.split(",");
                if (f.length < 3) continue;
                double dx, dz;
                int kind;
                try {
                    dx = Double.parseDouble(f[0]);
                    dz = Double.parseDouble(f[1]);
                    kind = Integer.parseInt(f[2]);
                } catch (NumberFormatException e) {
                    continue;
                }
                double fx = Mth.clamp(mid + dx, 0.3, side - 0.3), fz = Mth.clamp(mid + dz, 0.3, side - 0.3);
                int px = x0 + (int) Math.round(fx * cell), py = y0 + (int) Math.round(fz * cell);
                int colour = kind == 3 ? ForgeKit.Panel.MAP_KIND3 : kind == 2 ? ForgeKit.Panel.MAP_KIND2 : ForgeKit.Panel.MAP_MARK;
                g.fill(px - 2, py - 2, px + 2, py + 2, colour);
                if (kind == 1) g.renderOutline(px - 4, py - 4, 8, 8, ForgeKit.Panel.MAP_KIND1_RING);
                if (kind == 2) {
                    g.fill(px - 4, py, px - 2, py + 1, colour);
                    g.fill(px + 2, py, px + 4, py + 1, colour);
                }
            }
        }
        // The bearer: an arrow pointing the way they face (yaw 0 faces south, +z, which is down on the map).
        double yaw = 0;
        try {
            yaw = Math.toRadians(Double.parseDouble(parts[3]));
        } catch (NumberFormatException ignored) {
        }
        int cx = x0 + (int) Math.round(mid * cell), cy = y0 + (int) Math.round(mid * cell);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        for (int k = 0; k <= 5; k++) {
            int ax = cx + (int) Math.round(fx * k), ay = cy + (int) Math.round(fz * k);
            g.fill(ax - 1, ay - 1, ax + 1, ay + 1, ForgeKit.Panel.ARROW);
        }
        g.fill(cx - 2, cy - 2, cx + 2, cy + 2, ForgeKit.Panel.ARROW_DOT);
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
            g.fill(x0, p.y(), x1, p.y() + p.h(), picked ? ForgeKit.rgb(accent) | ForgeKit.shade(0x60) : over ? ForgeKit.light(0x30) : ForgeKit.shade(0x40));
            g.renderOutline(x0, p.y(), x1 - x0, p.h(), picked ? BRASS_LIGHT : BRASS_DARK);
            // A Writ Stencil's palette: each tile a glyph's stroke, grown to fill it.
            if (tiles.get(i).get("stroke") instanceof String enc) {
                Stroke st = Stroke.decode(enc, com.jams.relicforge.core.rune.works.WritPanel.LINE_CHARS);
                if (st == null) continue;
                int side = Math.min(x1 - x0, p.h()), sx = (x0 + x1 - side) / 2, sy0 = p.y() + (p.h() - side) / 2;
                art(g, com.jams.relicforge.core.rune.works.GlyphArt.cartouche('v', st, sx, sy0, side, over ? ForgeKit.Panel.HOT : ForgeKit.rgb(accent)));
                continue;
            }
            // A seam of stitches between joined rooms.
            if (i > 0) for (int sy = p.y() + 3; sy < p.y() + p.h() - 3; sy += 4) g.fill(x0 - 2, sy, x0, sy + 2, BRASS);
            Component t = text(tiles.get(i).get("text"));
            // A tile's text may carry its own colour (rf456: an Arcana card's suit).
            int ink = tiles.get(i).get("text") instanceof Map<?, ?> tm && tm.get("c") instanceof Number c ? ForgeKit.BLACK | c.intValue() : INK;
            fit(g, t, (x0 + x1) / 2, p.y() + (p.h() - 8) / 2, x1 - x0 - 6, picked ? ForgeKit.WHITE : ink, true, true, w.id() + "#" + i);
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
            if (tip != null) {
                g.renderTooltip(font, font.split(text(tip), 200), mx, my);
                return;
            }
        }
        // Text cut short to fit shows in full under the mouse.
        for (Clipped c : clipped) {
            if (mx >= c.x0 && mx < c.x1 && my >= c.y0 && my < c.y1 && my >= bodyTop && my <= bodyBottom) {
                g.renderTooltip(font, font.split(c.full, 200), mx, my);
                return;
            }
        }
    }

    // --- fitting text (rf450) ---------------------------------------------------------------------------

    /** Text drawn shorter than it is, with the box it was drawn in, so hovering shows it whole. */
    private record Clipped(Component full, int x0, int y0, int x1, int y1) {}

    private final List<Clipped> clipped = new ArrayList<>();

    /** The smallest a label shrinks to before it's cut short instead. */
    static final float MIN_TEXT_SCALE = 0.7f;

    /**
     * Draws {@code t} within {@code maxW} pixels: as it is when it fits, else shrunk (down to {@link #MIN_TEXT_SCALE},
     * kept on the same middle line), else shrunk and cut short with an ellipsis (shown whole on hover). Every widget's text
     * goes through this so nothing spills out of its plate, whatever the language or the GUI scale.
     *
     * @param x        the left edge, or the middle when {@code centered}
     * @param y        the top of an unshrunk line
     * @param shadow   with the font's drop shadow
     * @return the width drawn
     */
    private int fit(GuiGraphics g, Component t, int x, int y, int maxW, int color, boolean centered, boolean shadow, String key) {
        int width = font.width(t);
        maxW = Math.max(8, maxW);
        if (width <= maxW) {
            g.drawString(font, t, centered ? x - width / 2 : x, y, color, shadow);
            return width;
        }
        float scale = Math.max(MIN_TEXT_SCALE, maxW / (float) width);
        Component shown = t;
        if (width * scale > maxW) {
            int room = (int) (maxW / scale) - font.width("…");
            String cut = font.plainSubstrByWidth(t.getString(), Math.max(0, room)).stripTrailing();
            shown = Component.literal(cut + "…").withStyle(t.getStyle());
        }
        float drawn = font.width(shown) * scale;
        float left = centered ? x - drawn / 2f : x;
        g.pose().pushPose();
        // Shrunk about the line's middle, so it stays centred in its plate.
        g.pose().translate(left, y + 4 * (1 - scale), 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, shown, 0, 0, color, shadow);
        g.pose().popPose();
        if (shown != t) {
            int x0 = centered ? x - maxW / 2 : x;
            clipped.add(new Clipped(t, x0, y - 4, x0 + maxW, y + 12));
        }
        return (int) Math.ceil(drawn);
    }

    // --- input ---------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        mx /= uiScale;
        my /= uiScale;
        // The middle button drags a writ's wall about.
        if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            for (PanelLayout.Placed p : placed) {
                if (!writWall(p.widget()) || mx < p.x() || my < p.y() || mx >= p.x() + p.w() || my >= p.y() + p.h()) continue;
                panning = p.widget().id();
                panFromX = mx;
                panFromY = my;
                return true;
            }
        }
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
                        UiSounds.click(0.7f, 0.25f);
                    } else {
                        confirming = null;
                        send(w, "");
                        UiSounds.click(1.0f, 0.25f);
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
                            UiSounds.click(1.2f, 0.25f);
                        }
                    }
                }
                case Widgets.TOGGLE -> {
                    send(w, Boolean.toString(!w.bool("on", false)));
                    UiSounds.click(1.1f, 0.25f);
                }
                case Widgets.SLIDER -> {
                    dragging = w.id();
                    dragValue = sliderValue(p, w, mx);
                }
                case Widgets.INPUT -> clickedInput = w.id();
                case Widgets.WRIT_GRID -> {
                    Long k = cellUnder(gridBox(p, w), p, mx, my);
                    if (k != null) {
                        send(w, com.jams.relicforge.core.rune.works.WritGrid.col(k) + "," + com.jams.relicforge.core.rune.works.WritGrid.row(k));
                        UiSounds.click(1.4f, 0.25f);
                    }
                }
                case Widgets.SLATE, Widgets.WRIT -> {
                    Hex h = Widgets.WRIT.equals(w.kind()) ? writDotUnder(writBox(p, w), mx, my) : dotUnder(slateBox(p), mx, my);
                    if (h != null) {
                        drawing.clear();
                        drawing.add(h);
                        drawingOn = w.id();
                        play(SoundEvents.CALCITE_HIT, 0.9f);
                    }
                }
                case Widgets.STRIP -> {
                    int[] xs = tileEdges(p, w.options());
                    for (int t = 0; t < w.options().size(); t++) {
                        if (mx >= xs[t] && mx < xs[t + 1]) {
                            String v = String.valueOf(w.options().get(t).get("value"));
                            if (!v.equals(w.str("selected", ""))) {
                                send(w, v);
                                UiSounds.click(1.3f, 0.25f);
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
        UiSounds.click(dir < 0 ? 0.9f : 1.15f, 0.25f);
    }

    private double sliderValue(PanelLayout.Placed p, Widget w, double mx) {
        double min = w.num("min", 0), max = w.num("max", 1), step = w.num("step", 0);
        double v = min + (max - min) * Mth.clamp((mx - p.x()) / Math.max(1, p.w() - 6), 0, 1);
        if (step > 0) v = min + Math.round((v - min) / step) * step;
        return Mth.clamp(v, min, max);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        mx /= uiScale;
        my /= uiScale;
        if (panning != null && button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            double[] pan = pans.get(panning);
            if (pan != null) {
                pan[0] -= mx - panFromX;
                pan[1] -= my - panFromY;
            }
            panFromX = mx;
            panFromY = my;
            return true;
        }
        if (drawingOn != null) {
            slateDrag(mx, my);
            return true;
        }
        if (dragging != null) {
            for (PanelLayout.Placed p : placed) if (p.widget().id().equals(dragging)) dragValue = sliderValue(p, p.widget(), mx);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        mx /= uiScale;
        my /= uiScale;
        if (panning != null && button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            panning = null;
            return true;
        }
        if (drawingOn != null) {
            Widget w = find(drawingOn);
            if (w != null && drawing.size() >= 2) {
                sent = List.copyOf(drawing);
                sentOn = w.id();
                send(w, new Stroke(sent).encode());
                if (w.bool("writ", false)) cutSentAt = Util.getMillis();
                play(SoundEvents.STONE_HIT, 1.2f);
            }
            drawing.clear();
            drawingOn = null;
            return true;
        }
        if (dragging != null) {
            Widget w = find(dragging);
            if (w != null && Math.abs(dragValue - w.num("value", 0)) > 1e-9) send(w, Txt.number(dragValue));
            dragging = null;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    /** A writ's wall: the writ-language grid or an old writ's dots (P14b: both zoom and pan). */
    private static boolean writWall(Widget w) {
        return Widgets.WRIT_GRID.equals(w.kind()) || Widgets.WRIT.equals(w.kind());
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        // P14b: the wheel over a writ's wall zooms it about the cursor.
        double vx = mx / uiScale, vy = my / uiScale;
        for (PanelLayout.Placed p : placed) {
            Widget w = p.widget();
            if (!writWall(w) || vx < p.x() || vy < p.y() || vx >= p.x() + p.w() || vy >= p.y() + p.h()) continue;
            double was = zooms.getOrDefault(w.id(), 1.0), now = Mth.clamp(was * Math.pow(1.15, delta), ZOOM_MIN, ZOOM_MAX);
            if (now == was) return true;
            double[] pan = pans.computeIfAbsent(w.id(), k -> new double[] {Double.NaN, Double.NaN});
            if (!Double.isNaN(pan[0])) {
                // Keep the point under the cursor where it is: a pan measured from the widget's corner scales with the zoom.
                double cx = Widgets.WRIT.equals(w.kind()) ? p.x() + p.w() / 2.0 : p.x() + 2, cy = Widgets.WRIT.equals(w.kind()) ? p.y() + p.h() / 2.0 : p.y() + 2;
                double k = now / was;
                pan[0] = (pan[0] + (vx - cx)) * k - (vx - cx);
                pan[1] = (pan[1] + (vy - cy)) * k - (vy - cy);
            }
            zooms.put(w.id(), now);
            return true;
        }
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

    @Override
    public void removed() {
        if (watching) ModNetwork.CHANNEL.sendToServer(new PanelWatchPacket(panel.subject(), false));
        watching = false;
        super.removed();
    }

    private void send(Widget w, String value) {
        Page p = page();
        if (p == null) return;
        ModNetwork.CHANNEL.sendToServer(new PanelActionPacket(panel.subject(), p.id(), w.id(), value));
    }

    private void play(SoundEvent sound, float pitch) {
        if (minecraft != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
    }

    private void play(SoundEvent sound, float pitch, float volume) {
        if (minecraft != null && volume > 0.01f) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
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
            c = com.jams.relicforge.client.KeyText.translatable(String.valueOf(m.get("k")), args.toArray()); // rf558: {key.*} as bound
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
        return (c & ForgeKit.BLACK) | (((c >> 16) & 0xFF) * 3 / 5) << 16 | (((c >> 8) & 0xFF) * 3 / 5) << 8 | ((c & 0xFF) * 3 / 5);
    }
}
