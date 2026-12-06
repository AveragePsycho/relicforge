package com.jams.relicforge.client.pocket;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.pocket.PocketFacets;
import com.jams.relicforge.core.pocket.PocketFacets.Facet;
import com.jams.relicforge.core.pocket.PocketQuery;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.menu.PocketMenu;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.PocketActionPacket;
import com.jams.relicforge.pocket.Drawer;
import com.jams.relicforge.pocket.PocketSpend;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * Instrument family. The Sub-space Pocket (design: subspace-storage/subspace-pocket-design.md, mockups round 2). Six drawer tabs; relics
 * and artifacts are looked at in the rift, a starry pane with a carousel and a card, with a cabinet grid as a toggle
 * whose hovered cell glides the rift to that piece; everything else is read off the ledger, a parchment register.
 * One search box filters every drawer by name or by any part (chips from the suggestions, or the typed grammar).
 */
public class PocketScreen extends AbstractContainerScreen<PocketMenu> {
    // Layout, from the window's top left.
    private static final int TAB_Y = 19, TAB_H = 14, ROW_Y = 38, ROW_H = 11;
    private static final int SEARCH_X = 10, SEARCH_W = 130, ROOM_X = 146, ROOM_W = 44;
    private static final int TOGGLE_X = 196, STOW_X = 268, STOW_W = 40, OPTIONS_X = 312, OPTIONS_W = 25;
    private static final int PANE_X = 10, PANE_Y = 55, PANE_W = 327, PANE_H = 90;
    private static final int CAB_COLS = 7, CAB_ROWS = 5, LEDGER_ROW = 12, LEDGER_HEAD = 10;
    private static final int GRID_COLS = 18;

    private static final int VIOLET = ForgeKit.Pocket.VIOLET, VIOLET_LIGHT = ForgeKit.Pocket.VIOLET_LIGHT, PARCH = ForgeKit.Pocket.PARCH, PARCH_DARK = ForgeKit.Pocket.PARCH_DARK,
            INK_DARK = ForgeKit.Pocket.INK_DARK, INK_SOFT = ForgeKit.Pocket.INK_SOFT;
    private static final float SMALL = 0.75f, TINY = 0.5f;

    /** Which view each drawer shows: false the rift (or ledger), true the cabinet grid. Kept for the session. */
    private static final EnumMap<Drawer, Boolean> CABINET = new EnumMap<>(Drawer.class);
    private static Drawer lastDrawer = Drawer.SHARDS;

    private Drawer drawer = lastDrawer;
    private EditBox search;
    private final List<PocketQuery.Chip> chips = new ArrayList<>();
    private List<ClientPocket.Pile> shown = List.of();
    private final Map<Drawer, Integer> matches = new EnumMap<>(Drawer.class);
    private int seenVersion = -1;
    private String seenQuery = "";

    // The rift: the focused piece, and where the carousel is on its way to it.
    private int focus;
    private float turn;
    private long lastFrame;
    // Cabinet and ledger scrolling, in rows.
    private int scroll;
    private boolean options;
    private int sortColumn; // 0 rarity, 1 affinity / name, 2 count
    private Rarity fuseRarity;

    private final long seed = System.identityHashCode(this);
    private float[][] stars;

    public PocketScreen(PocketMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = PocketMenu.WIDTH;
        imageHeight = PocketMenu.HEIGHT;
        inventoryLabelY = 10_000; // drawn by renderLabels as nothing
    }

    @Override
    protected void init() {
        super.init();
        search = new EditBox(font, leftPos + SEARCH_X + 12, topPos + ROW_Y + 2, SEARCH_W - 14, 9, Component.translatable("screen.relicforge.pocket.search"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setTextColor(ForgeFrame.INK);
        search.setResponder(s -> refilter());
        addWidget(search);
        java.util.Random r = new java.util.Random(seed);
        stars = new float[110][];
        for (int i = 0; i < stars.length; i++) stars[i] = new float[] {r.nextFloat(), r.nextFloat(), r.nextFloat() * 6.28f, 0.3f + r.nextFloat() * 0.7f};
        lastFrame = System.currentTimeMillis();
    }

    /** Whether the search box has the keys (the Pocket key then types instead of closing). */
    public boolean typing() {
        return search != null && search.isFocused();
    }

    private boolean cabinet() {
        return CABINET.getOrDefault(drawer, false);
    }

    // --- filtering ---------------------------------------------------------------------------

    private PocketQuery query() {
        return PocketQuery.of(chips, search == null ? "" : search.getValue());
    }

    private void refilter() {
        PocketQuery q = query();
        matches.clear();
        List<ClientPocket.Pile> out = new ArrayList<>();
        for (ClientPocket.Pile p : ClientPocket.piles()) {
            if (!q.matches(p.facets())) continue;
            matches.merge(p.drawer(), 1, Integer::sum);
            if (p.drawer() == drawer) out.add(p);
        }
        Comparator<ClientPocket.Pile> order;
        if (drawer.rift()) {
            order = Comparator.comparingInt((ClientPocket.Pile p) -> -p.facets().rarity()).thenComparingInt(p -> -p.facets().level())
                    .thenComparing(p -> p.facets().name());
        } else {
            order = switch (sortColumn) {
                case 1 -> Comparator.comparing((ClientPocket.Pile p) -> partsLabel(p)).thenComparingLong(p -> -p.count());
                case 2 -> Comparator.comparingLong((ClientPocket.Pile p) -> -p.count());
                default -> Comparator.comparingInt((ClientPocket.Pile p) -> p.facets().rarity()).thenComparingLong(p -> -p.count());
            };
        }
        out.sort(order);
        // Keep the focused piece in view when the list changes under it. If it's gone (taken out),
        // stay at the same place so its neighbour slides in, instead of jumping back to the first;
        // a new search still starts from the top.
        ItemStack was = focus < shown.size() ? shown.get(focus).stack() : ItemStack.EMPTY;
        shown = out;
        int kept = -1;
        for (int i = 0; i < out.size(); i++) if (ItemStack.isSameItemSameTags(out.get(i).stack(), was)) kept = i;
        String key = chips + "|" + (search == null ? "" : search.getValue());
        boolean sameQuery = key.equals(seenQuery);
        focus = kept >= 0 ? kept : sameQuery ? Mth.clamp(focus, 0, Math.max(0, out.size() - 1)) : 0;
        turn = Mth.clamp(turn, 0, Math.max(0, out.size() - 1));
        scroll = Mth.clamp(scroll, 0, maxScroll());
        seenQuery = key;
    }

    private static String partsLabel(ClientPocket.Pile p) {
        StringBuilder sb = new StringBuilder();
        for (PocketFacets.Part part : p.facets().of(Facet.AFFINITY)) sb.append(part.label()).append(' ');
        return sb.isEmpty() ? "~" + p.facets().name() : sb.toString();
    }

    private void setDrawer(Drawer d) {
        drawer = d;
        lastDrawer = d;
        scroll = 0;
        focus = 0;
        turn = 0;
        options = false;
        refilter();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        search.tick();
        if (seenVersion != ClientPocket.version()) {
            seenVersion = ClientPocket.version();
            refilter();
        }
    }

    // --- drawing -----------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = System.currentTimeMillis();
        float dt = Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        turn += (focus - turn) * Math.min(1, dt * 10); // the carousel eases onto its focus
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        renderOverlay(g, mouseX, mouseY);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        ForgeFrame.window(g::fill, x, y, imageWidth, imageHeight, seed);
        Component t = title;
        int tw = font.width(t);
        ForgeFrame.rule(g::fill, x + 8, x + imageWidth / 2 - tw / 2 - 6, y + 10);
        ForgeFrame.rule(g::fill, x + imageWidth / 2 + tw / 2 + 6, x + imageWidth - 8, y + 10);
        g.drawCenteredString(font, t, x + imageWidth / 2, y + 7, ForgeFrame.VALUE);
        drawTabs(g, mouseX, mouseY);
        drawRow(g, mouseX, mouseY);
        if (drawer.rift()) {
            if (cabinet()) drawCabinet(g, mouseX, mouseY);
            else drawRift(g, mouseX, mouseY, x + PANE_X, PANE_W - 135);
        } else if (cabinet()) {
            drawGrid(g, mouseX, mouseY);
        } else {
            drawLedger(g, mouseX, mouseY);
        }
        ForgeFrame.rule(g::fill, x + 8, x + imageWidth - 8, y + PANE_Y + PANE_H + 4);
        for (int i = 0; i < 36; i++) {
            var s = menu.slots.get(i);
            int sx = x + s.x - 1, sy = y + s.y - 1;
            g.fill(sx, sy, sx + 18, sy + 18, ForgeKit.Pocket.SLOT_EDGE);
            g.fill(sx + 1, sy + 1, sx + 17, sy + 17, ForgeKit.Pocket.SLOT);
        }
    }

    private void drawTabs(GuiGraphics g, int mx, int my) {
        Drawer[] all = Drawer.values();
        int w = (imageWidth - 20 - 15) / all.length;
        boolean filtering = !query().isEmpty();
        for (int i = 0; i < all.length; i++) {
            Drawer d = all[i];
            int x = leftPos + 10 + i * (w + 3), y = topPos + TAB_Y;
            boolean sel = d == drawer, over = in(mx, my, x, y, w, TAB_H);
            int n = matches.getOrDefault(d, 0);
            g.fill(x - 1, y - 1, x + w + 1, y + TAB_H + (sel ? 1 : 0), sel ? ForgeFrame.BRASS_LIGHT : over ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
            g.fill(x, y, x + w, y + TAB_H, sel || over ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
            g.fill(x, y, x + w, y + 1, ForgeKit.light(0x30));
            int c = sel ? ForgeFrame.VALUE : filtering && n == 0 ? ForgeKit.Pocket.OFF : ForgeFrame.INK;
            g.drawCenteredString(font, Component.translatable("pocket.relicforge.drawer." + d.id()), x + w / 2, y + 3, c);
            if (ClientPocket.stows(d)) g.fill(x + 2, y + 2, x + 4, y + 4, VIOLET_LIGHT); // auto-stow is on
            if (filtering && n > 0) small(g, String.valueOf(n), x + w - 2 - (int) (font.width(String.valueOf(n)) * TINY), y + 2, TINY, ForgeFrame.MUTED);
        }
    }

    private void drawRow(GuiGraphics g, int mx, int my) {
        int x = leftPos, y = topPos + ROW_Y;
        // Search field, with its chips before the text.
        boolean active = search.isFocused() || !chips.isEmpty() || !search.getValue().isEmpty();
        g.fill(x + SEARCH_X - 1, y - 1, x + SEARCH_X + SEARCH_W + 1, y + ROW_H + 1, active ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
        g.fill(x + SEARCH_X, y, x + SEARCH_X + SEARCH_W, y + ROW_H, ForgeFrame.FIELD);
        magnifier(g, x + SEARCH_X + 2, y + 2);
        int cx = x + SEARCH_X + 12;
        for (PocketQuery.Chip c : chips) {
            String label = c.label() + " x";
            int w = (int) (font.width(label) * TINY) + 6;
            g.fill(cx, y + 2, cx + w, y + 9, facetColor(c));
            small(g, label, cx + 3, y + 3, TINY, ForgeKit.Pocket.TAG_INK);
            cx += w + 2;
        }
        search.setX(cx);
        search.setWidth(Math.max(10, x + SEARCH_X + SEARCH_W - cx - 2));
        if (search.getValue().isEmpty() && chips.isEmpty() && !search.isFocused()) {
            String hint = font.plainSubstrByWidth(Component.translatable("screen.relicforge.pocket.search_hint").getString(),
                    (int) ((x + SEARCH_X + SEARCH_W - cx - 3) / TINY));
            small(g, hint, cx, y + 3, TINY, ForgeFrame.MUTED);
        } else {
            search.render(g, mx, my, 0);
        }
        // Room.
        String room = String.format(Locale.ROOT, "%,d / %,d", ClientPocket.total(), ClientPocket.capacity());
        small(g, room, x + ROOM_X, y - 1, TINY, ForgeFrame.MUTED);
        double share = ClientPocket.capacity() <= 0 ? 0 : ClientPocket.total() / (double) ClientPocket.capacity();
        ForgeFrame.bar(g::fill, x + ROOM_X, y + 6, ROOM_W, 3, share, VIOLET_LIGHT, VIOLET);
        // View toggle.
        String a = Component.translatable(drawer.rift() ? "screen.relicforge.pocket.rift" : "screen.relicforge.pocket.ledger").getString();
        String b = Component.translatable("screen.relicforge.pocket.cabinet").getString();
        int[] ra = toggleRect(0), rb = toggleRect(1);
        toggle(g, ra, a, !cabinet(), in(mx, my, ra));
        toggle(g, rb, b, cabinet(), in(mx, my, rb));
        plate(g, new int[] {x + STOW_X, y, STOW_W, ROW_H}, Component.translatable("screen.relicforge.pocket.stow_all"),
                in(mx, my, x + STOW_X, y, STOW_W, ROW_H), VIOLET);
        plate(g, new int[] {x + OPTIONS_X, y, OPTIONS_W, ROW_H}, Component.literal("..."), options || in(mx, my, x + OPTIONS_X, y, OPTIONS_W, ROW_H), 0);
    }

    /** The two view toggles split the room between the room bar and Stow all evenly, whatever their labels. */
    private int[] toggleRect(int i) {
        int x = leftPos + TOGGLE_X, y = topPos + ROW_Y, w = (STOW_X - TOGGLE_X - 6) / 2;
        return i == 0 ? new int[] {x, y, w, ROW_H} : new int[] {x + w + 2, y, w, ROW_H};
    }

    private void toggle(GuiGraphics g, int[] r, String s, boolean on, boolean over) {
        g.fill(r[0] - 1, r[1] - 1, r[0] + r[2] + 1, r[1] + r[3] + 1, on ? ForgeFrame.BRASS_LIGHT : over ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], on ? ForgeFrame.PLATE_HOVER : ForgeFrame.FIELD);
        float scale = Math.min(SMALL, (r[2] - 4) / (float) Math.max(1, font.width(s)));
        small(g, s, r[0] + (int) ((r[2] - font.width(s) * scale) / 2), r[1] + (int) ((ROW_H - 8 * scale) / 2), scale, on ? ForgeFrame.VALUE : ForgeFrame.MUTED);
    }

    // --- the rift ----------------------------------------------------------------------------

    /** The starry pane: deep violet to black, a glow behind {@code (gx, gy)}, twinkling stars. */
    private void riftPane(GuiGraphics g, int px, int py, int pw, int ph, int gx, int gy) {
        g.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, ForgeFrame.BRASS_DARK);
        g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, ForgeFrame.BRASS);
        for (int j = 0; j < ph; j += 2) {
            float t = Math.abs(j - ph / 2f) / (ph / 2f);
            g.fill(px, py + j, px + pw, py + Math.min(ph, j + 2), ForgeFrame.mix(ForgeKit.Pocket.VOID_TOP, ForgeKit.Pocket.VOID_BOTTOM, t));
        }
        for (int r = 46; r > 4; r -= 6) {
            int a = (int) (26 * (1 - r / 50f) + 4);
            ellipse(g, gx, gy, r * 1.5f, r, (a << 24) | ForgeKit.Pocket.GLOW, px, py, px + pw, py + ph);
        }
        float time = (System.currentTimeMillis() % 100_000) / 1000f;
        for (float[] s : stars) {
            int sx = px + (int) (s[0] * pw), sy = py + (int) (s[1] * ph);
            int a = (int) (255 * s[3] * (0.55f + 0.45f * Mth.sin(time * 1.3f + s[2])));
            g.fill(sx, sy, sx + 1, sy + 1, (Mth.clamp(a, 20, 255) << 24) | ForgeKit.Pocket.STAR);
        }
    }

    /** A filled ellipse in rows, clipped to a box. */
    private static void ellipse(GuiGraphics g, int cx, int cy, float rx, float ry, int argb, int x0, int y0, int x1, int y1) {
        for (int dy = (int) -ry; dy <= ry; dy += 2) {
            float f = 1 - (dy * dy) / (ry * ry);
            if (f <= 0) continue;
            int half = (int) (rx * Math.sqrt(f));
            int a = Math.max(x0, cx - half), b = Math.min(x1, cx + half), y = cy + dy;
            if (y < y0 || y + 2 > y1 || b <= a) continue;
            g.fill(a, y, b, y + 2, argb);
        }
    }

    private static void ring(GuiGraphics g, float cx, float cy, float rx, float ry, int argb) {
        for (int a = 0; a < 360; a += 8) {
            double r = Math.toRadians(a);
            int x = (int) (cx + Math.cos(r) * rx), y = (int) (cy + Math.sin(r) * ry);
            g.fill(x, y, x + 1, y + 1, argb);
        }
    }

    /** The carousel and the card. {@code width} is how much of the pane the carousel gets. */
    private void drawRift(GuiGraphics g, int mx, int my, int px, int width) {
        int py = topPos + PANE_Y, cx = px + width / 2, cy = py + 40;
        riftPane(g, px, py, cabinet() ? PANE_W - (px - leftPos - PANE_X) : PANE_W, PANE_H, cx, cy);
        if (shown.isEmpty()) {
            g.drawCenteredString(font, Component.translatable(query().isEmpty() ? "screen.relicforge.pocket.empty_rift"
                    : "screen.relicforge.pocket.no_match"), cx + (cabinet() ? 0 : 60), cy - 4, ForgeKit.Pocket.VOID_TEXT);
            return;
        }
        int spacing = cabinet() ? 26 : 30;
        // The carousel stays inside its own part of the pane (in the cabinet view it is narrow, beside the grid).
        g.enableScissor(px, py, px + width, py + PANE_H);
        // Far ones first, so nearer ones draw over them.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) if (Math.abs(i - turn) < (cabinet() ? 2.2f : 3.6f)) order.add(i);
        order.sort(Comparator.comparingDouble(i -> -Math.abs(i - turn)));
        for (int i : order) {
            float d = i - turn, ad = Math.abs(d);
            float scale = Mth.lerp(Math.min(1, ad), 2f, 1.1f) - Math.max(0, ad - 1) * 0.25f;
            float x = cx + d * spacing + Math.signum(d) * Math.max(0, ad - 1) * -4, y = cy + ad * 3;
            ClientPocket.Pile p = shown.get(i);
            ring(g, x, y + 8 * scale - 1, 10 * scale, 2.6f * scale, ForgeKit.rgb(rarityColor(p)) | ((int) (220 / (1 + ad)) << 24));
            g.pose().pushPose();
            g.pose().translate(x, y, 100 - ad * 10);
            g.pose().scale(scale, scale, 1);
            g.renderItem(p.stack(), -8, -8);
            g.pose().popPose();
        }
        // Fog at the carousel's ends, over the far pieces.
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        for (int k = 0; k < 14; k++) {
            int a = (int) (200 * (1 - k / 14f));
            g.fill(px + k * 2, py, px + k * 2 + 2, py + PANE_H, (a << 24) | ForgeKit.Pocket.VIGNETTE);
            g.fill(px + width - k * 2 - 2, py, px + width - k * 2, py + PANE_H, (a << 24) | ForgeKit.Pocket.VIGNETTE);
        }
        ClientPocket.Pile f = shown.get(focus);
        if (!cabinet()) {
            marquee(g, f.stack().getHoverName().getString(), px + 16, py + 64, width - 32, 1f, rarityColor(f), true, true);
            small(g, (focus + 1) + " / " + shown.size(), cx - (int) (font.width((focus + 1) + " / " + shown.size()) * TINY / 2), py + 77, TINY, ForgeKit.Pocket.VOID_TEXT);
            chevron(g, px + 4, cy - 4, true, in(mx, my, px, cy - 12, 14, 24) ? ForgeFrame.BRASS_LIGHT : VIOLET_LIGHT);
            chevron(g, px + width - 9, cy - 4, false, in(mx, my, px + width - 14, cy - 12, 14, 24) ? ForgeFrame.BRASS_LIGHT : VIOLET_LIGHT);
        }
        g.pose().popPose();
        g.disableScissor();
        drawCard(g, mx, my, f, px + width + 2, py + 5, PANE_W - (px - leftPos - PANE_X) - width - 8);
    }

    private static void chevron(GuiGraphics g, int x, int y, boolean left, int c) {
        for (int i = 0; i < 5; i++) {
            int xx = x + (left ? i : 4 - i);
            g.fill(xx, y + 4 - i, xx + 1, y + 5 - i, c);
            g.fill(xx, y + 4 + i, xx + 1, y + 5 + i, c);
        }
    }

    private int[] takeButton(int kx, int ky) {
        return new int[] {kx + 4, ky + 66, 38, 11};
    }

    private int[] equipButton(int kx, int ky) {
        return new int[] {kx + 46, ky + 66, 38, 11};
    }

    private int[] keepButton(int kx, int ky, int kw) {
        return new int[] {kx + kw - 13, ky + 66, 10, 11};
    }

    /** The glass card: name, rank and level, what it's made of, its elements, and Take / Equip / Kept. */
    private void drawCard(GuiGraphics g, int mx, int my, ClientPocket.Pile p, int kx, int ky, int kw) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 210);
        g.fill(kx - 1, ky - 1, kx + kw + 1, ky + 80, ForgeKit.Pocket.KEY_EDGE);
        g.fill(kx, ky, kx + kw, ky + 79, ForgeKit.Pocket.KEY_PANEL);
        marquee(g, p.stack().getHoverName().getString(), kx + 3, ky + 3, kw - 6, 1f, rarityColor(p), true, false);
        PocketFacets f = p.facets();
        String rank = f.rarity() >= 0 ? Component.translatable("rarity.relicforge." + Rarity.values()[f.rarity()].id()).getString() : "";
        if (f.level() > 0) rank += "  " + Component.translatable("screen.relicforge.pocket.level", f.level()).getString();
        small(g, rank, kx + 3, ky + 13, SMALL, ForgeFrame.MUTED);
        int y = ky + 22;
        List<Facet[]> rows = p.drawer() == Drawer.RELICS
                ? List.of(new Facet[] {Facet.DELIVERY, Facet.FORM}, new Facet[] {Facet.PAYLOAD}, new Facet[] {Facet.MOTIF}, new Facet[] {Facet.MODIFIER})
                : List.of(new Facet[] {Facet.MATERIAL}, new Facet[] {Facet.AFFIX}, new Facet[] {Facet.SET});
        for (Facet[] row : rows) {
            List<String> parts = new ArrayList<>();
            for (Facet fc : row) for (PocketFacets.Part part : f.of(fc)) parts.add(part.label());
            if (parts.isEmpty() || y > ky + 50) continue;
            String label = Component.translatable("screen.relicforge.pocket.facet." + row[0].id()).getString();
            small(g, label, kx + 3, y, TINY, ForgeFrame.MUTED);
            String v = String.join(row[0] == Facet.DELIVERY ? " > " : ", ", parts);
            int room = (int) ((kw - 36) / TINY);
            small(g, font.plainSubstrByWidth(v, room), kx + 34, y, TINY, ForgeFrame.INK);
            y += 6;
        }
        int ex = kx + 3;
        for (PocketFacets.Part e : f.of(Facet.ELEMENT)) {
            int w = (int) (font.width(e.label()) * TINY) + 6;
            if (ex + w > kx + kw - 3) break;
            g.fill(ex, y + 1, ex + w, y + 8, elementColor(e.id()));
            g.fill(ex, y + 7, ex + w, y + 8, ForgeKit.shade(0x40));
            small(g, e.label(), ex + 3, y + 2, TINY, ForgeKit.Pocket.TAG_INK);
            ex += w + 3;
        }
        int[] take = takeButton(kx, ky), equip = equipButton(kx, ky), keep = keepButton(kx, ky, kw);
        plate(g, take, Component.translatable("screen.relicforge.pocket.take"), in(mx, my, take), VIOLET);
        plate(g, equip, Component.translatable("screen.relicforge.pocket.equip"), in(mx, my, equip), ForgeFrame.BRASS);
        padlock(g, keep[0] + 2, keep[1] + 2, p.kept() ? ForgeFrame.BRASS_LIGHT : in(mx, my, keep) ? ForgeFrame.BRASS : ForgeKit.BRASS_DARK, p.kept());
        g.pose().popPose();
    }

    private int cardX() {
        return cabinet() ? leftPos + PANE_X + CAB_COLS * 18 + 6 + 74 : leftPos + PANE_X + PANE_W - 135 + 2;
    }

    private int cardW() {
        return cabinet() ? PANE_W - CAB_COLS * 18 - 6 - 74 - 6 : 135 - 8;
    }

    // --- the cabinet (relics and artifacts) ---------------------------------------------------

    private void drawCabinet(GuiGraphics g, int mx, int my) {
        int gx = leftPos + PANE_X, gy = topPos + PANE_Y;
        g.fill(gx - 1, gy - 1, gx + CAB_COLS * 18 + 1, gy + CAB_ROWS * 18 + 1, ForgeFrame.BRASS_DARK);
        int hover = cabinetIndex(mx, my);
        if (hover >= 0) focus = hover; // the rift glides to what you hover
        for (int k = 0; k < CAB_COLS * CAB_ROWS; k++) {
            int i = k + scroll * CAB_COLS;
            int x = gx + (k % CAB_COLS) * 18, y = gy + (k / CAB_COLS) * 18;
            g.fill(x, y, x + 18, y + 18, ForgeKit.Pocket.SLOT_EDGE_DARK);
            g.fill(x + 1, y + 1, x + 17, y + 17, ForgeKit.Pocket.SLOT);
            if (i >= shown.size()) continue;
            ClientPocket.Pile p = shown.get(i);
            if (i == focus) {
                g.fill(x, y, x + 18, y + 18, ForgeFrame.BRASS_LIGHT);
                g.fill(x + 1, y + 1, x + 17, y + 17, ForgeFrame.PLATE);
            }
            g.renderItem(p.stack(), x + 1, y + 1);
            pip(g, x, y, rarityColor(p));
            if (p.kept()) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                padlock(g, x + 12, y + 1, ForgeFrame.BRASS_LIGHT, true);
                g.pose().popPose();
            }
        }
        scrollbar(g, gx + CAB_COLS * 18 + 2, gy, CAB_ROWS * 18, scroll, maxScroll());
        int rx = gx + CAB_COLS * 18 + 6;
        drawRift(g, mx, my, rx, 74);
    }

    private int cabinetIndex(double mx, double my) {
        int gx = leftPos + PANE_X, gy = topPos + PANE_Y;
        if (mx < gx || my < gy || mx >= gx + CAB_COLS * 18 || my >= gy + CAB_ROWS * 18) return -1;
        int i = ((int) (my - gy) / 18 + scroll) * CAB_COLS + (int) (mx - gx) / 18;
        return i < shown.size() ? i : -1;
    }

    // --- the cabinet (everything else): a plain grid with counts ----------------------------

    private void drawGrid(GuiGraphics g, int mx, int my) {
        int gx = leftPos + PANE_X, gy = topPos + PANE_Y;
        g.fill(gx - 1, gy - 1, gx + GRID_COLS * 18 + 1, gy + CAB_ROWS * 18 + 1, ForgeFrame.BRASS_DARK);
        for (int k = 0; k < GRID_COLS * CAB_ROWS; k++) {
            int i = k + scroll * GRID_COLS;
            int x = gx + (k % GRID_COLS) * 18, y = gy + (k / GRID_COLS) * 18;
            g.fill(x, y, x + 18, y + 18, ForgeKit.Pocket.SLOT_EDGE_DARK);
            g.fill(x + 1, y + 1, x + 17, y + 17, ForgeKit.Pocket.SLOT);
            if (i >= shown.size()) continue;
            ClientPocket.Pile p = shown.get(i);
            if (in(mx, my, x, y, 18, 18)) g.fill(x + 1, y + 1, x + 17, y + 17, ForgeKit.light(0x40));
            g.renderItem(p.stack(), x + 1, y + 1);
            if (p.facets().rarity() >= 0) pip(g, x, y, rarityColor(p));
            count(g, p.count(), x + 1, y + 1);
        }
        scrollbar(g, gx + GRID_COLS * 18 + 2, gy, CAB_ROWS * 18, scroll, maxScroll());
    }

    private int gridIndex(double mx, double my) {
        int gx = leftPos + PANE_X, gy = topPos + PANE_Y;
        if (mx < gx || my < gy || mx >= gx + GRID_COLS * 18 || my >= gy + CAB_ROWS * 18) return -1;
        int i = ((int) (my - gy) / 18 + scroll) * GRID_COLS + (int) (mx - gx) / 18;
        return i < shown.size() ? i : -1;
    }

    /** A stack count as the game draws one; past 999 it shortens (1.2k), past 99 it halves in size. */
    private void count(GuiGraphics g, long n, int x, int y) {
        if (n <= 1) return;
        String s = n >= 10_000 ? (n / 1000) + "k" : n >= 1000 ? String.format(Locale.ROOT, "%.1fk", n / 1000.0) : String.valueOf(n);
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        if (s.length() <= 2) {
            g.drawString(font, s, x + 17 - font.width(s), y + 9, ForgeKit.WHITE, true);
        } else {
            small(g, s, x + 17 - (int) Math.ceil(font.width(s) * TINY), y + 12, TINY, ForgeKit.WHITE);
        }
        g.pose().popPose();
    }

    // --- the ledger --------------------------------------------------------------------------

    private int ledgerRows() {
        return (PANE_H - LEDGER_HEAD) / LEDGER_ROW;
    }

    private int maxScroll() {
        if (drawer.rift()) return cabinet() ? Math.max(0, (shown.size() + CAB_COLS - 1) / CAB_COLS - CAB_ROWS) : 0;
        if (cabinet()) return Math.max(0, (shown.size() + GRID_COLS - 1) / GRID_COLS - CAB_ROWS);
        return Math.max(0, shown.size() - ledgerRows());
    }

    private int[] fuseButton() {
        return new int[] {leftPos + PANE_X + PANE_W - 76, topPos + PANE_Y + 1, 70, 8};
    }

    private void drawLedger(GuiGraphics g, int mx, int my) {
        int px = leftPos + PANE_X, py = topPos + PANE_Y, pw = PANE_W;
        g.fill(px - 1, py - 1, px + pw + 1, py + PANE_H + 1, ForgeFrame.BRASS_DARK);
        g.fill(px, py, px + pw, py + PANE_H, PARCH);
        for (int i = 0; i < 6; i++) g.fill(px, py + PANE_H - 6 + i, px + pw, py + PANE_H - 5 + i, ForgeFrame.mix(PARCH, PARCH_DARK, i / 5.0));
        g.fill(px, py, px + pw, py + LEDGER_HEAD, PARCH_DARK);
        String[] heads = {"rarity", drawer == Drawer.SHARDS ? "affinity" : "name", "count"};
        int[] hx = {22, 110, 214};
        for (int i = 0; i < 3; i++) {
            String h = Component.translatable("screen.relicforge.pocket.col." + heads[i]).getString() + (sortColumn == i ? " v" : "");
            small(g, h, px + hx[i], py + 3, TINY, sortColumn == i ? INK_DARK : INK_SOFT);
        }
        small(g, Component.translatable("screen.relicforge.pocket.col.take").getString(), px + 262, py + 3, TINY, INK_SOFT);
        if (drawer == Drawer.SHARDS) {
            Rarity r = fuseRarity();
            int[] fb = fuseButton();
            boolean on = r != null;
            g.fill(fb[0] - 1, fb[1] - 1, fb[0] + fb[2] + 1, fb[1] + fb[3] + 1, on && in(mx, my, fb) ? ForgeFrame.BRASS_LIGHT : ForgeFrame.BRASS_DARK);
            g.fill(fb[0], fb[1], fb[0] + fb[2], fb[1] + fb[3], on ? ForgeFrame.PLATE : ForgeKit.Pocket.TAB_OFF);
            String label = r == null ? Component.translatable("screen.relicforge.pocket.fuse_none").getString()
                    : Component.translatable("screen.relicforge.pocket.fuse", Component.translatable("rarity.relicforge." + r.id())).getString();
            small(g, label, fb[0] + 3, fb[1] + 2, TINY, on ? ForgeFrame.INK : ForgeKit.Pocket.TAB_OFF_TEXT);
        }
        if (shown.isEmpty()) {
            g.drawCenteredString(font, Component.translatable(query().isEmpty() ? "screen.relicforge.pocket.empty_ledger"
                    : "screen.relicforge.pocket.no_match"), px + pw / 2, py + 40, INK_SOFT);
            return;
        }
        for (int r = 0; r < ledgerRows(); r++) {
            int i = r + scroll;
            if (i >= shown.size()) break;
            ClientPocket.Pile p = shown.get(i);
            int ry = py + LEDGER_HEAD + 1 + r * LEDGER_ROW;
            boolean over = in(mx, my, px, ry, pw, LEDGER_ROW);
            if (r % 2 == 1) g.fill(px, ry, px + pw, ry + LEDGER_ROW, ForgeKit.shade(0x10));
            if (over) g.fill(px, ry, px + pw, ry + LEDGER_ROW, ForgeKit.Pocket.ROW_HOVER);
            g.pose().pushPose();
            g.pose().translate(px + 3, ry, 0);
            g.pose().scale(0.75f, 0.75f, 1);
            g.renderItem(p.stack(), 0, 0);
            g.pose().popPose();
            int rc = p.facets().rarity();
            if (rc >= 0) {
                Rarity rar = Rarity.values()[rc];
                g.fill(px + 18, ry + 3, px + 20, ry + 9, rarityColor(p));
                String rn = Component.translatable("rarity.relicforge." + rar.id()).getString();
                g.drawString(font, rn, px + 22, ry + 2, ForgeFrame.mix(rarityColor(p), ForgeKit.BLACK, 0.45), false);
                if (drawer == Drawer.SHARDS) {
                    // The rank is already written beside it, so "Uncommon Relic Shard" reads as "Relic Shard", kept out of the affinity column.
                    String sn = p.stack().getHoverName().getString();
                    if (sn.startsWith(rn + " ")) sn = sn.substring(rn.length() + 1);
                    int sx = px + 24 + font.width(rn);
                    marquee(g, sn, sx, ry + 4, px + 106 - sx, TINY, INK_SOFT, false, false);
                }
            }
            int ax = px + 110;
            if (drawer == Drawer.SHARDS) {
                List<PocketFacets.Part> aff = p.facets().of(Facet.AFFINITY);
                if (aff.isEmpty()) small(g, Component.translatable("screen.relicforge.pocket.no_affinity").getString(), ax + 1, ry + 4, TINY, ForgeKit.Pocket.NONE);
                for (PocketFacets.Part a : aff) {
                    int w = (int) (font.width(a.label()) * TINY) + 6;
                    if (ax + w > px + 205) break;
                    g.fill(ax, ry + 2, ax + w, ry + 10, elementColor(a.id()));
                    g.fill(ax, ry + 9, ax + w, ry + 10, ForgeKit.shade(0x40));
                    small(g, a.label(), ax + 3, ry + 4, TINY, ForgeKit.Pocket.TAG_INK);
                    ax += w + 3;
                }
            } else {
                int nx = rc >= 0 ? ax : px + 22;
                marquee(g, p.stack().getHoverName().getString(), nx, ry + 2, px + 206 - nx, 1f, INK_DARK, false, false);
            }
            String c = "x" + String.format(Locale.ROOT, "%,d", p.count());
            g.drawString(font, c, px + 250 - font.width(c), ry + 2, INK_DARK, false);
            int[] amounts = {1, 10, 64};
            for (int j = 0; j < 3; j++) {
                int[] b = takeRect(ry, j);
                boolean ob = in(mx, my, b);
                g.fill(b[0] - 1, b[1] - 1, b[0] + b[2] + 1, b[1] + b[3] + 1, ob ? ForgeFrame.BRASS_LIGHT : ForgeFrame.BRASS_DARK);
                g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], ob ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
                String s = String.valueOf(amounts[j]);
                small(g, s, b[0] + b[2] / 2 - (int) (font.width(s) * TINY / 2), b[1] + 2, TINY, ForgeFrame.INK);
            }
            int[] k = keepRect(ry);
            padlock(g, k[0] + 1, k[1] + 1, p.kept() ? ForgeKit.Pocket.LOCK_KEPT : in(mx, my, k) ? ForgeKit.Pocket.LOCK_HOVER : ForgeKit.Pocket.LOCK, p.kept());
        }
        scrollbar(g, px + pw - 3, py + LEDGER_HEAD + 1, PANE_H - LEDGER_HEAD - 3, scroll, maxScroll());
    }

    private int[] takeRect(int ry, int j) {
        return new int[] {leftPos + PANE_X + 258 + j * 16, ry + 2, 13, 8};
    }

    private int[] keepRect(int ry) {
        return new int[] {leftPos + PANE_X + PANE_W - 14, ry + 1, 9, 10};
    }

    private int ledgerIndex(double mx, double my) {
        int px = leftPos + PANE_X, py = topPos + PANE_Y + LEDGER_HEAD + 1;
        if (mx < px || mx >= px + PANE_W || my < py || my >= py + ledgerRows() * LEDGER_ROW) return -1;
        int i = (int) (my - py) / LEDGER_ROW + scroll;
        return i < shown.size() ? i : -1;
    }

    /** The rarity Fuse would use: the chosen one if it still has ten unkept shards, else the commonest that does. */
    private Rarity fuseRarity() {
        Map<Rarity, Long> have = new EnumMap<>(Rarity.class);
        for (ClientPocket.Pile p : ClientPocket.piles()) {
            if (p.kept()) continue;
            RelicShardItem.rarity(p.stack()).ifPresent(r -> have.merge(r, p.count(), Long::sum));
        }
        if (fuseRarity != null && have.getOrDefault(fuseRarity, 0L) >= 10) return fuseRarity;
        for (Rarity r : Rarity.values()) if (have.getOrDefault(r, 0L) >= 10) return r;
        return null;
    }

    private void cycleFuse() {
        Map<Rarity, Long> have = new EnumMap<>(Rarity.class);
        for (ClientPocket.Pile p : ClientPocket.piles()) {
            if (!p.kept()) RelicShardItem.rarity(p.stack()).ifPresent(r -> have.merge(r, p.count(), Long::sum));
        }
        Rarity cur = fuseRarity();
        if (cur == null) return;
        for (int k = 1; k <= Rarity.values().length; k++) {
            Rarity r = Rarity.values()[(cur.ordinal() + k) % Rarity.values().length];
            if (have.getOrDefault(r, 0L) >= 10) {
                fuseRarity = r;
                return;
            }
        }
    }

    // --- overlays: suggestions, options, tooltips -------------------------------------------

    private List<PocketQuery.Suggestion> suggestions() {
        String t = search.getValue().trim();
        if (!search.isFocused() || t.isEmpty() || t.contains(" ")) return List.of();
        List<PocketFacets> all = new ArrayList<>();
        for (ClientPocket.Pile p : ClientPocket.piles()) all.add(p.facets());
        return PocketQuery.suggest(t, all, 6);
    }

    private int[] suggestionRect(int i) {
        return new int[] {leftPos + SEARCH_X, topPos + ROW_Y + 13 + 10 + i * 10, SEARCH_W + 40, 10};
    }

    private void renderOverlay(GuiGraphics g, int mx, int my) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        List<PocketQuery.Suggestion> sugg = suggestions();
        if (!sugg.isEmpty()) {
            int sx = leftPos + SEARCH_X, sy = topPos + ROW_Y + 13, sw = SEARCH_W + 40;
            int h = 12 + sugg.size() * 10 + 12;
            g.fill(sx - 1, sy - 1, sx + sw + 1, sy + h + 1, ForgeFrame.BRASS);
            g.fill(sx, sy, sx + sw, sy + h, ForgeKit.Pocket.TIP);
            small(g, Component.translatable("screen.relicforge.pocket.match_as", search.getValue().trim()).getString(), sx + 4, sy + 3, TINY, ForgeFrame.MUTED);
            for (int i = 0; i < sugg.size(); i++) {
                PocketQuery.Suggestion s = sugg.get(i);
                int[] r = suggestionRect(i);
                if (in(mx, my, r)) {
                    g.fill(r[0], r[1] - 1, r[0] + r[2], r[1] + 9, ForgeFrame.PLATE_HOVER);
                    g.fill(r[0], r[1] - 1, r[0] + 1, r[1] + 9, ForgeFrame.BRASS_LIGHT);
                }
                small(g, Component.translatable("screen.relicforge.pocket.facet." + s.chip().facet().id()).getString(), r[0] + 4, r[1] + 2, TINY, ForgeFrame.MUTED);
                g.drawString(font, font.plainSubstrByWidth(s.chip().label(), r[2] - 80), r[0] + 40, r[1], facetColor(s.chip()) | ForgeKit.BLACK);
                String hits = Component.translatable("screen.relicforge.pocket.hits", s.hits()).getString();
                small(g, hits, r[0] + r[2] - 4 - (int) (font.width(hits) * TINY), r[1] + 2, TINY, ForgeFrame.MUTED);
            }
            int gy = sy + 12 + sugg.size() * 10 + 1;
            ForgeFrame.rule(g::fill, sx + 4, sx + sw - 4, gy);
            small(g, Component.translatable("screen.relicforge.pocket.grammar").getString(), sx + 4, gy + 4, TINY, ForgeFrame.MUTED);
        }
        if (options) drawOptions(g, mx, my);
        g.pose().popPose();
    }

    private int[] optionsBox() {
        return new int[] {leftPos + PANE_X + PANE_W - 170, topPos + PANE_Y, 170, PANE_H};
    }

    private int[] optionRow(int i) {
        int[] b = optionsBox();
        return new int[] {b[0] + 4, b[1] + 14 + i * 9, b[2] - 8, 9};
    }

    /** The options panel: which drawers auto-stow, and which stations may pick from the Pocket on their own. */
    private void drawOptions(GuiGraphics g, int mx, int my) {
        int[] b = optionsBox();
        g.fill(b[0] - 1, b[1] - 1, b[0] + b[2] + 1, b[1] + b[3] + 1, ForgeFrame.BRASS);
        ForgeFrame.window(g::fill, b[0], b[1], b[2], b[3], seed + 1);
        small(g, Component.translatable("screen.relicforge.pocket.options.stow").getString(), b[0] + 6, b[1] + 6, SMALL, ForgeFrame.VALUE);
        int i = 0;
        for (Drawer d : Drawer.values()) {
            int[] r = optionRow(i++);
            check(g, r, Component.translatable("pocket.relicforge.drawer." + d.id()).getString(), ClientPocket.stows(d), in(mx, my, r), 0);
        }
        int[] r0 = optionRow(i);
        small(g, Component.translatable("screen.relicforge.pocket.options.stations").getString(), b[0] + 6, r0[1] + 2, SMALL, ForgeFrame.VALUE);
        for (int k = 0; k < PocketSpend.REMEMBERABLE.size(); k++) {
            String st = PocketSpend.REMEMBERABLE.get(k);
            int[] r = optionRow(i + 1 + k);
            check(g, r, Component.translatable("pocket.relicforge.station." + st).getString(), ClientPocket.remembers(st), in(mx, my, r), 0);
        }
    }

    private void check(GuiGraphics g, int[] r, String label, boolean on, boolean over, int unused) {
        if (over) g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], ForgeKit.light(0x20));
        g.fill(r[0] + 2, r[1] + 1, r[0] + 9, r[1] + 8, ForgeFrame.BRASS_DARK);
        g.fill(r[0] + 3, r[1] + 2, r[0] + 8, r[1] + 7, on ? ForgeFrame.GOOD : ForgeFrame.FIELD);
        small(g, label, r[0] + 12, r[1] + 2, SMALL, ForgeFrame.INK);
    }

    @Override
    protected void renderTooltip(GuiGraphics g, int mx, int my) {
        super.renderTooltip(g, mx, my);
        if (!menu.getCarried().isEmpty() || options || !suggestions().isEmpty()) return;
        ClientPocket.Pile p = hoveredPile(mx, my);
        if (p != null) {
            List<Component> tip = new ArrayList<>(getTooltipFromContainerItem(p.stack()));
            tip.add(Component.translatable("screen.relicforge.pocket.tip.count", String.format(Locale.ROOT, "%,d", p.count())).withStyle(ChatFormatting.LIGHT_PURPLE));
            if (p.kept()) tip.add(Component.translatable("screen.relicforge.pocket.tip.kept").withStyle(ChatFormatting.GOLD));
            tip.add(Component.translatable(drawer.rift() ? "screen.relicforge.pocket.tip.piece" : "screen.relicforge.pocket.tip.pile").withStyle(ChatFormatting.DARK_GRAY));
            g.renderComponentTooltip(font, tip, mx, my);
            return;
        }
        Drawer[] all = Drawer.values();
        int w = (imageWidth - 20 - 15) / all.length;
        for (int i = 0; i < all.length; i++) {
            if (in(mx, my, leftPos + 10 + i * (w + 3), topPos + TAB_Y, w, TAB_H)) {
                g.renderComponentTooltip(font, List.of(Component.translatable("pocket.relicforge.drawer." + all[i].id()),
                        Component.translatable(ClientPocket.stows(all[i]) ? "screen.relicforge.pocket.tip.stows" : "screen.relicforge.pocket.tip.no_stow")
                                .withStyle(ChatFormatting.GRAY)), mx, my);
                return;
            }
        }
        if (drawer == Drawer.SHARDS && !cabinet() && in(mx, my, fuseButton())) {
            g.renderComponentTooltip(font, List.of(Component.translatable("screen.relicforge.pocket.tip.fuse").withStyle(ChatFormatting.GRAY)), mx, my);
        }
    }

    /** The pile under the mouse in the cabinet, grid, ledger or the rift's focused piece. */
    private ClientPocket.Pile hoveredPile(double mx, double my) {
        int i = -1;
        if (drawer.rift() && cabinet()) i = cabinetIndex(mx, my);
        else if (drawer.rift()) {
            int cx = leftPos + PANE_X + (PANE_W - 135) / 2, cy = topPos + PANE_Y + 40;
            if (!shown.isEmpty() && Math.abs(mx - cx) < 16 && Math.abs(my - cy) < 16) i = focus;
        } else if (cabinet()) i = gridIndex(mx, my);
        else {
            i = ledgerIndex(mx, my);
            if (i >= 0 && mx >= leftPos + PANE_X + 255) i = -1; // the buttons have no item tooltip
        }
        return i >= 0 && i < shown.size() ? shown.get(i) : null;
    }

    // --- input -------------------------------------------------------------------------------

    private void send(PocketMenu.Action a, ItemStack key, int n, boolean flag, String text) {
        ModNetwork.CHANNEL.sendToServer(PocketActionPacket.of(a, key, n, flag, text));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        // Suggestions first: they float over everything.
        List<PocketQuery.Suggestion> sugg = suggestions();
        for (int i = 0; i < sugg.size(); i++) {
            if (in(mx, my, suggestionRect(i))) {
                chips.add(sugg.get(i).chip());
                search.setValue("");
                refilter();
                UiSounds.click(1f, 0.25f);
                return true;
            }
        }
        if (options) {
            int i = 0;
            for (Drawer d : Drawer.values()) {
                if (in(mx, my, optionRow(i++))) {
                    send(PocketMenu.Action.AUTO_STOW, ItemStack.EMPTY, d.ordinal(), !ClientPocket.stows(d), "");
                    UiSounds.click(1f, 0.25f);
                    return true;
                }
            }
            for (int k = 0; k < PocketSpend.REMEMBERABLE.size(); k++) {
                String st = PocketSpend.REMEMBERABLE.get(k);
                if (in(mx, my, optionRow(i + 1 + k))) {
                    send(PocketMenu.Action.REMEMBER, ItemStack.EMPTY, 0, !ClientPocket.remembers(st), st);
                    UiSounds.click(1f, 0.25f);
                    return true;
                }
            }
            if (in(mx, my, optionsBox())) return true;
            options = false;
            if (!in(mx, my, leftPos + OPTIONS_X, topPos + ROW_Y, OPTIONS_W, ROW_H)) return true;
        }
        // Chips: click one to drop it.
        int cx = leftPos + SEARCH_X + 12;
        for (int i = 0; i < chips.size(); i++) {
            int w = (int) (font.width(chips.get(i).label() + " x") * TINY) + 6;
            if (in(mx, my, cx, topPos + ROW_Y + 2, w, 7)) {
                chips.remove(i);
                refilter();
                UiSounds.click(1f, 0.25f);
                return true;
            }
            cx += w + 2;
        }
        if (in(mx, my, leftPos + SEARCH_X, topPos + ROW_Y, SEARCH_W, ROW_H)) {
            search.setFocused(true);
            setFocused(search);
            if (button == 1) search.setValue("");
            UiSounds.click(1.2f, 0.2f);
            return search.mouseClicked(Math.max(mx, search.getX()), my, 0) || true;
        }
        search.setFocused(false);
        // Tabs: left picks, right toggles that drawer's auto-stow.
        Drawer[] all = Drawer.values();
        int tw = (imageWidth - 20 - 15) / all.length;
        for (int i = 0; i < all.length; i++) {
            if (in(mx, my, leftPos + 10 + i * (tw + 3), topPos + TAB_Y, tw, TAB_H)) {
                if (button == 1) send(PocketMenu.Action.AUTO_STOW, ItemStack.EMPTY, all[i].ordinal(), !ClientPocket.stows(all[i]), "");
                else setDrawer(all[i]);
                UiSounds.click(1f, 0.25f);
                return true;
            }
        }
        if (in(mx, my, toggleRect(0)) || in(mx, my, toggleRect(1))) {
            CABINET.put(drawer, in(mx, my, toggleRect(1)));
            scroll = 0;
            refilter();
            UiSounds.click(1f, 0.25f);
            return true;
        }
        if (in(mx, my, leftPos + STOW_X, topPos + ROW_Y, STOW_W, ROW_H)) {
            send(PocketMenu.Action.STOW_ALL, ItemStack.EMPTY, 0, false, "");
            UiSounds.click(1f, 0.25f);
            return true;
        }
        if (in(mx, my, leftPos + OPTIONS_X, topPos + ROW_Y, OPTIONS_W, ROW_H)) {
            options = !options;
            UiSounds.click(1f, 0.25f);
            return true;
        }
        if (in(mx, my, leftPos + PANE_X, topPos + PANE_Y, PANE_W, PANE_H) && paneClick(mx, my, button)) return true;
        return super.mouseClicked(mx, my, button);
    }

    /** A click in the pane. Carrying something: it goes into the Pocket. Otherwise per view. */
    private boolean paneClick(double mx, double my, int button) {
        ItemStack carried = menu.getCarried();
        if (!carried.isEmpty()) {
            send(PocketMenu.Action.INSERT_CARRIED, ItemStack.EMPTY, button == 1 ? 1 : -1, false, "");
            return true;
        }
        boolean shift = Screen.hasShiftDown();
        if (drawer.rift()) {
            if (!shown.isEmpty()) {
                ClientPocket.Pile f = shown.get(Mth.clamp(focus, 0, shown.size() - 1));
                int kx = cardX(), ky = topPos + PANE_Y + 5, kw = cardW();
                if (in(mx, my, takeButton(kx, ky))) {
                    send(PocketMenu.Action.TAKE, f.stack(), 1, false, "");
                    return true;
                }
                if (in(mx, my, equipButton(kx, ky))) {
                    send(PocketMenu.Action.EQUIP, f.stack(), 1, false, "");
                    return true;
                }
                if (in(mx, my, keepButton(kx, ky, kw))) {
                    send(PocketMenu.Action.KEEP, f.stack(), 0, !f.kept(), "");
                    return true;
                }
            }
            if (cabinet()) {
                int i = cabinetIndex(mx, my);
                if (i >= 0) {
                    send(shift ? PocketMenu.Action.TAKE : PocketMenu.Action.TAKE_TO_CURSOR, shown.get(i).stack(), 1, false, "");
                    return true;
                }
                return true;
            }
            int width = PANE_W - 135, px = leftPos + PANE_X, cy = topPos + PANE_Y + 40;
            if (in(mx, my, px, cy - 12, 14, 24)) {
                focus = Math.max(0, focus - 1);
                return true;
            }
            if (in(mx, my, px + width - 14, cy - 12, 14, 24)) {
                focus = Math.min(shown.size() - 1, focus + 1);
                return true;
            }
            if (!shown.isEmpty() && mx < px + width) {
                // A click on a neighbour turns to it; on the focused one, takes it.
                float d = (float) (mx - (px + width / 2f)) / 30f;
                int target = Math.round(turn + d);
                if (target == focus && Math.abs(my - cy) < 16) {
                    send(shift ? PocketMenu.Action.TAKE : PocketMenu.Action.TAKE_TO_CURSOR, shown.get(focus).stack(), 1, false, "");
                } else {
                    focus = Mth.clamp(target, 0, shown.size() - 1);
                }
            }
            return true;
        }
        if (cabinet()) {
            int i = gridIndex(mx, my);
            if (i >= 0) {
                ItemStack s = shown.get(i).stack();
                int n = button == 1 ? 1 : -1;
                send(shift ? PocketMenu.Action.TAKE : PocketMenu.Action.TAKE_TO_CURSOR, s, n, false, "");
            }
            return true;
        }
        if (drawer == Drawer.SHARDS && in(mx, my, fuseButton())) {
            if (button == 1) cycleFuse();
            else if (fuseRarity() != null) {
                ModNetwork.CHANNEL.sendToServer(PocketActionPacket.pick(PocketSpend.FUSE + ":" + fuseRarity().id()));
            }
            return true;
        }
        int py = topPos + PANE_Y;
        if (my < py + LEDGER_HEAD) {
            int px = leftPos + PANE_X;
            int col = mx < px + 110 ? 0 : mx < px + 214 ? 1 : 2;
            sortColumn = col;
            refilter();
            return true;
        }
        int i = ledgerIndex(mx, my);
        if (i < 0) return true;
        ClientPocket.Pile p = shown.get(i);
        int ry = py + LEDGER_HEAD + 1 + (i - scroll) * LEDGER_ROW;
        int[] amounts = {1, 10, 64};
        for (int j = 0; j < 3; j++) {
            if (in(mx, my, takeRect(ry, j))) {
                send(PocketMenu.Action.TAKE, p.stack(), amounts[j], false, "");
                return true;
            }
        }
        if (in(mx, my, keepRect(ry))) {
            send(PocketMenu.Action.KEEP, p.stack(), 0, !p.kept(), "");
            return true;
        }
        send(shift ? PocketMenu.Action.TAKE : PocketMenu.Action.TAKE_TO_CURSOR, p.stack(), button == 1 ? 1 : -1, false, "");
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (in(mx, my, leftPos + PANE_X, topPos + PANE_Y, PANE_W, PANE_H)) {
            if (drawer.rift() && !cabinet()) {
                focus = Mth.clamp(focus - (int) Math.signum(delta), 0, Math.max(0, shown.size() - 1));
            } else {
                scroll = Mth.clamp(scroll - (int) Math.signum(delta), 0, maxScroll());
            }
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (search.isFocused()) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                search.setFocused(false);
                return true;
            }
            if (key == GLFW.GLFW_KEY_BACKSPACE && search.getValue().isEmpty() && !chips.isEmpty()) {
                chips.remove(chips.size() - 1);
                refilter();
                return true;
            }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                List<PocketQuery.Suggestion> s = suggestions();
                if (!s.isEmpty()) {
                    chips.add(s.get(0).chip());
                    search.setValue("");
                    refilter();
                }
                return true;
            }
            search.keyPressed(key, scan, mods);
            return true; // typing never closes the screen or drops items
        }
        if (drawer.rift() && !cabinet()) {
            if (key == GLFW.GLFW_KEY_LEFT) {
                focus = Math.max(0, focus - 1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_RIGHT) {
                focus = Math.min(Math.max(0, shown.size() - 1), focus + 1);
                return true;
            }
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (search.isFocused()) return search.charTyped(c, mods);
        return super.charTyped(c, mods);
    }

    // --- bits --------------------------------------------------------------------------------

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static boolean in(double mx, double my, int[] r) {
        return in(mx, my, r[0], r[1], r[2], r[3]);
    }

    private void small(GuiGraphics g, String s, int x, int y, float scale, int argb) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, s, 0, 0, argb, false);
        g.pose().popPose();
    }

    /**
     * Draws a name in maxW; one too long for it slides back and forth like a banner (resting at each end) so all of it can be read.
     * Centered text that fits is centered in maxW.
     */
    private void marquee(GuiGraphics g, String s, int x, int y, int maxW, float scale, int argb, boolean shadow, boolean center) {
        float w = font.width(s) * scale;
        float over = w - maxW, off = 0;
        if (over <= 0) {
            g.pose().pushPose();
            g.pose().translate(center ? x + (maxW - w) / 2 : x, y, 0);
            g.pose().scale(scale, scale, 1);
            g.drawString(font, s, 0, 0, argb, shadow);
            g.pose().popPose();
            return;
        }
        long rest = 1200, slide = (long) (over / 20f * 1000) + 1; // 20 gui pixels a second
        long t = Util.getMillis() % (2 * (rest + slide));
        if (t < rest) off = 0;
        else if (t < rest + slide) off = over * (t - rest) / slide;
        else if (t < 2 * rest + slide) off = over;
        else off = over * (1 - (t - 2 * rest - slide) / (float) slide);
        g.enableScissor(x, y - 1, x + maxW, y + (int) Math.ceil(9 * scale) + 1);
        g.pose().pushPose();
        g.pose().translate(x - Math.round(off / scale) * scale, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, s, 0, 0, argb, shadow);
        g.pose().popPose();
        g.disableScissor();
    }

    private void plate(GuiGraphics g, int[] r, Component text, boolean over, int accent) {
        g.fill(r[0] - 1, r[1] - 1, r[0] + r[2] + 1, r[1] + r[3] + 1, over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.BRASS_DARK);
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], over ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        g.fill(r[0], r[1], r[0] + r[2], r[1] + 1, ForgeKit.light(0x30));
        if (accent != 0) g.fill(r[0], r[1] + r[3] - 1, r[0] + r[2], r[1] + r[3], accent);
        String s = text.getString();
        small(g, s, r[0] + r[2] / 2 - (int) (font.width(s) * SMALL / 2), r[1] + (r[3] - 6) / 2, SMALL, over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.INK);
    }

    private static void magnifier(GuiGraphics g, int x, int y) {
        int c = ForgeFrame.MUTED;
        g.fill(x + 1, y, x + 5, y + 1, c);
        g.fill(x + 1, y + 4, x + 5, y + 5, c);
        g.fill(x, y + 1, x + 1, y + 4, c);
        g.fill(x + 5, y + 1, x + 6, y + 4, c);
        g.fill(x + 5, y + 5, x + 7, y + 7, c);
    }

    /** A little padlock; shut when Kept. */
    static void padlock(GuiGraphics g, int x, int y, int c, boolean shut) {
        g.fill(x + 1, y, x + 4, y + 1, c);
        g.fill(x, y + 1, x + 1, y + 3, c);
        if (shut) g.fill(x + 4, y + 1, x + 5, y + 3, c);
        g.fill(x - 1, y + 3, x + 6, y + 8, c);
        g.fill(x + 2, y + 4, x + 3, y + 6, ForgeKit.Pocket.TAG_INK);
    }

    private static void pip(GuiGraphics g, int x, int y, int c) {
        g.fill(x + 1, y + 1, x + 4, y + 2, c);
        g.fill(x + 1, y + 2, x + 2, y + 4, c);
    }

    private static void scrollbar(GuiGraphics g, int x, int y, int h, int at, int max) {
        if (max <= 0) return;
        g.fill(x, y, x + 2, y + h, ForgeKit.shade(0x40));
        int th = Math.max(8, h * 4 / (max + 4));
        int ty = y + (h - th) * at / max;
        g.fill(x, ty, x + 2, ty + th, ForgeFrame.BRASS);
    }

    static int rarityColor(ClientPocket.Pile p) {
        int r = p.facets().rarity();
        if (r < 0) return ForgeFrame.INK;
        // rf558: the rank above Mythic in its own pale gold (only Mythic piles are read for it).
        if (r == Rarity.MYTHIC.ordinal()) return ForgeKit.BLACK | com.jams.relicforge.client.RankColours.of(p.stack(), RelicItem.color(Rarity.MYTHIC).getColor());
        Integer c = RelicItem.color(Rarity.values()[r]).getColor();
        return c == null ? ForgeFrame.INK : ForgeKit.BLACK | c;
    }

    static int elementColor(String id) {
        String e = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        return switch (e) {
            case "fire" -> ForgeKit.Pocket.FIRE;
            case "ice" -> ForgeKit.Pocket.ICE;
            case "water" -> ForgeKit.Pocket.WATER;
            case "void" -> ForgeKit.Pocket.VIOLET;
            case "earth" -> ForgeKit.Pocket.EARTH;
            case "blood" -> ForgeKit.Pocket.BLOOD;
            case "psychic" -> ForgeKit.Pocket.PSYCHIC;
            case "corrosive" -> ForgeKit.Pocket.CORROSIVE;
            case "lightning" -> ForgeKit.Pocket.LIGHTNING;
            case "radiance" -> ForgeKit.Pocket.RADIANCE;
            case "shadow" -> ForgeKit.Pocket.SHADOW;
            case "necrotic" -> ForgeKit.Pocket.NECROTIC;
            case "verdant" -> ForgeKit.Pocket.VERDANT;
            case "metal" -> ForgeKit.Pocket.METAL;
            case "force" -> ForgeKit.Pocket.FORCE;
            case "sound" -> ForgeKit.Pocket.SOUND;
            case "spatial" -> ForgeKit.Pocket.SPATIAL;
            case "wind" -> ForgeKit.Pocket.WIND;
            default -> ForgeKit.Pocket.ELEMENT;
        };
    }

    private static int facetColor(PocketQuery.Chip c) {
        return c.facet() == Facet.AFFINITY || c.facet() == Facet.ELEMENT ? elementColor(c.id()) : ForgeKit.Pocket.FACET;
    }
}
