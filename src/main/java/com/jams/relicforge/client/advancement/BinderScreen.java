package com.jams.relicforge.client.advancement;

import com.jams.relicforge.client.UiSounds;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Document family. The advancements screen as a coffee-stained ring binder (2026-10-20; design in project files advancements/).
 *
 * <p>It's vanilla's AdvancementsScreen with its listener callbacks shadowed: every root, task, progress and tab change
 * is passed to vanilla as usual (so tab clicks, other mods' tabs and the seen-advancements packet all behave), and
 * also recorded here. While one of Relic Forge's dividers is selected the whole window is drawn here instead: the
 * divider's paper, coffee rings and doodles that build up as the divider fills, pencil and ink lines, frames as index
 * cards, stamps and gold seals, the board with its rings, and a sticky-note hover with tally-mark progress. Other
 * tabs draw as vanilla, with our dividers painted over their grey tabs. The layout is vanilla's (same window, inner
 * area, tab positions and widget grid), so nothing here needs vanilla's private state. With more tabs than vanilla
 * fits on one page (it pages them), the binder steps aside and the screen is plain vanilla.
 */
public class BinderScreen extends AdvancementsScreen {
    private static final int MAX_TABS = 26;

    private final BinderBook book = BinderBook.load();
    /** Every root in vanilla's tab order (the index is its tab position). */
    private final List<Advancement> roots = new ArrayList<>();
    /** Our dividers' pages, by root. */
    private final Map<Advancement, Page> pages = new HashMap<>();
    private final Map<Advancement, AdvancementProgress> progress = new HashMap<>();
    @Nullable private Advancement selected;
    private boolean scrolling, opened, replaying;

    public BinderScreen(ClientAdvancements advancements) {
        super(advancements);
    }

    /** One divider: its nodes, their extents on vanilla's widget grid, and its scroll. */
    private static final class Page {
        final Advancement root;
        final int divider;
        final List<Advancement> nodes = new ArrayList<>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        double scrollX, scrollY;
        boolean centered;
        /** Seeded spots for stains, doodles and margin notes, as fractions of the page's extent. */
        final float[][] stains = new float[6][], doodles = new float[4][], notes = new float[2][];

        Page(Advancement root, int divider) {
            this.root = root;
            this.divider = divider;
            Random r = new Random(root.getId().toString().hashCode());
            for (int i = 0; i < stains.length; i++) stains[i] = new float[] {r.nextFloat(), r.nextFloat(), r.nextInt(5), 0.55f + r.nextFloat() * 0.35f};
            for (int i = 0; i < doodles.length; i++) doodles[i] = new float[] {r.nextFloat(), r.nextFloat(), r.nextInt(4)};
            for (int i = 0; i < notes.length; i++) notes[i] = new float[] {r.nextFloat(), r.nextFloat()};
            add(root);
        }

        void add(Advancement a) {
            DisplayInfo d = a.getDisplay();
            if (d == null || nodes.contains(a)) return;
            nodes.add(a);
            int x = x(a), y = y(a);
            minX = Math.min(minX, x); maxX = Math.max(maxX, x + 28);
            minY = Math.min(minY, y); maxY = Math.max(maxY, y + 27);
        }

        static int x(Advancement a) { return Mth.floor(a.getDisplay().getX() * 28.0F); }
        static int y(Advancement a) { return Mth.floor(a.getDisplay().getY() * 27.0F); }

        void centre() {
            if (centered) return;
            scrollX = 117 - (maxX + minX) / 2.0;
            scrollY = 56 - (maxY + minY) / 2.0;
            centered = true;
        }

        void scroll(double dx, double dy) {
            if (maxX - minX > 234) scrollX = Mth.clamp(scrollX + dx, -(maxX - 234), 0.0);
            if (maxY - minY > 113) scrollY = Mth.clamp(scrollY + dy, -(maxY - 113), 0.0);
        }
    }

    // --- vanilla's listener, shadowed ---------------------------------------------------------------------------------

    @Override
    protected void init() {
        roots.clear();
        pages.clear();
        progress.clear();
        selected = null;
        // super.init() replays the selected tab too (on every resize), which isn't a page being turned.
        replaying = true;
        try {
            super.init();
        } finally {
            replaying = false;
        }
        if (!opened) {
            opened = true;
            if (ours() != null) play(SoundEvents.ARMOR_EQUIP_CHAIN, 1.7f, 0.5f);
            UiSounds.page(0.9f, 0.8f);
        }
    }

    @Override
    public void onAddAdvancementRoot(Advancement root) {
        super.onAddAdvancementRoot(root);
        if (root.getDisplay() == null) return;
        roots.add(root);
        book.divider(root).ifPresent(d -> pages.put(root, new Page(root, BinderBook.index(d))));
    }

    @Override
    public void onAddAdvancementTask(Advancement a) {
        super.onAddAdvancementTask(a);
        Page p = pageOf(a);
        if (p != null) p.add(a);
    }

    @Override
    public void onUpdateAdvancementProgress(Advancement a, AdvancementProgress p) {
        super.onUpdateAdvancementProgress(a, p);
        progress.put(a, p);
    }

    @Override
    public void onSelectedTabChanged(@Nullable Advancement tab) {
        super.onSelectedTabChanged(tab);
        if (opened && !replaying && tab != null && tab != selected) UiSounds.page(1.0f + (float) Math.random() * 0.15f, 0.8f);
        selected = tab;
    }

    @Override
    public void onAdvancementsCleared() {
        super.onAdvancementsCleared();
        roots.clear();
        pages.clear();
        progress.clear();
        selected = null;
    }

    @Nullable
    private Page pageOf(Advancement a) {
        while (a != null && a.getParent() != null) a = a.getParent();
        return pages.get(a);
    }

    /** The selected divider, or null when a vanilla or other mod's tab is selected (or the binder steps aside). */
    @Nullable
    private Page ours() {
        return roots.size() > MAX_TABS || selected == null ? null : pages.get(selected);
    }

    private boolean done(Advancement a) {
        AdvancementProgress p = progress.get(a);
        return p != null && p.isDone();
    }

    private boolean shown(Advancement a) {
        return !a.getDisplay().isHidden() || done(a);
    }

    // --- input --------------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        Page page = ours();
        if (page == null) return super.mouseDragged(mx, my, button, dx, dy);
        if (button != 0) {
            scrolling = false;
            return false;
        }
        if (!scrolling) scrolling = true;
        else page.scroll(dx, dy);
        return true;
    }

    // --- drawing ------------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        Page page = ours();
        int wx = (width - 252) / 2, wy = (height - 140) / 2;
        if (page == null) {
            super.render(g, mx, my, partial);
            if (roots.size() <= MAX_TABS && !pages.isEmpty()) {
                // Our dividers over vanilla's grey tabs, then the tab tooltip again (the dividers covered it).
                for (int i = 0; i < roots.size(); i++) {
                    Page p = pages.get(roots.get(i));
                    if (p == null) continue;
                    BinderArt.dividerTab(g, i, p.divider, wx, wy, false);
                    BinderArt.tabIcon(g, i, wx, wy, roots.get(i).getDisplay().getIcon());
                }
                tabTooltip(g, mx, my, wx, wy);
            }
            return;
        }
        renderBackground(g);
        page.centre();
        for (int i = 0; i < roots.size(); i++) {
            Page p = pages.get(roots.get(i));
            if (p != null && p != page) BinderArt.dividerTab(g, i, p.divider, wx, wy, false);
        }
        drawPage(g, page, wx + 9, wy + 18);
        BinderArt.board(g, wx, wy);
        int filed = 0, shownCount = 0;
        for (Advancement a : page.nodes) {
            if (!shown(a)) continue;
            shownCount++;
            if (done(a)) filed++;
        }
        BinderArt.label(g, font, wx, wy, Component.translatable("binder.relicforge.label",
                        Component.translatable("binder.relicforge.divider." + BinderBook.DIVIDERS.get(page.divider))).getString().toUpperCase(java.util.Locale.ROOT),
                Component.translatable("binder.relicforge.filed", filed, shownCount).getString());
        for (int i = 0; i < roots.size(); i++) {
            Advancement r = roots.get(i);
            Page p = pages.get(r);
            if (p == page) BinderArt.dividerTab(g, i, p.divider, wx, wy, true);
            else if (p == null) BinderArt.vanillaTab(g, i, wx, wy, false);
        }
        for (int i = 0; i < roots.size(); i++) BinderArt.tabIcon(g, i, wx, wy, roots.get(i).getDisplay().getIcon());
        if (!hoverNote(g, page, wx + 9, wy + 18, mx, my)) tabTooltip(g, mx, my, wx, wy);
    }

    private void tabTooltip(GuiGraphics g, int mx, int my, int wx, int wy) {
        for (int i = 0; i < roots.size(); i++) {
            if (BinderArt.overTab(i, wx, wy, mx, my)) {
                g.renderTooltip(font, roots.get(i).getDisplay().getTitle(), mx, my);
                return;
            }
        }
    }

    /** The page inside the window's inner area (234x113 at ix, iy): paper, aging, lines, frames. */
    private void drawPage(GuiGraphics g, Page page, int ix, int iy) {
        int sx = Mth.floor(page.scrollX), sy = Mth.floor(page.scrollY);
        g.enableScissor(ix, iy, ix + 234, iy + 113);
        BinderArt.paper(g, page.divider, ix, iy, sx, sy);
        int ox = ix + sx, oy = iy + sy;
        // Fixed rules some papers have: a red margin on lined paper, a column rule on the ledger.
        if (page.divider == 1) {
            g.fill(ox + page.minX - 12, iy, ox + page.minX - 11, iy + 113, BinderArt.MARGIN_RED);
            g.fill(ox + page.minX - 10, iy, ox + page.minX - 9, iy + 113, BinderArt.MARGIN_RED_FAINT);
        } else if (page.divider == 5) {
            g.fill(ox + page.minX - 8, iy, ox + page.minX - 7, iy + 113, BinderArt.MARGIN_GREEN);
            g.fill(ox + page.minX - 6, iy, ox + page.minX - 5, iy + 113, BinderArt.MARGIN_GREEN);
        }
        // The binder ages with the divider: stains, doodles and margin notes appear as its pages are filed.
        int total = 0, filed = 0;
        for (Advancement a : page.nodes) {
            if (!shown(a)) continue;
            total++;
            if (done(a)) filed++;
        }
        float f = total == 0 ? 0 : filed / (float) total;
        int w = page.maxX - page.minX + 48, h = page.maxY - page.minY + 40;
        int stains = Math.round(f * page.stains.length), doodles = Math.round(f * page.doodles.length);
        for (int i = 0; i < stains; i++) {
            float[] s = page.stains[i];
            BinderArt.stain(g, (int) s[2], ox + page.minX - 24 + (int) (s[0] * w), oy + page.minY - 20 + (int) (s[1] * h), s[3]);
        }
        for (int i = 0; i < doodles; i++) {
            float[] d = page.doodles[i];
            BinderArt.doodle(g, (int) d[2], ox + page.minX - 24 + (int) (d[0] * w), oy + page.minY - 16 + (int) (d[1] * h));
        }
        String divider = BinderBook.DIVIDERS.get(page.divider);
        for (int i = 0; i < page.notes.length; i++) {
            if (f < (i == 0 ? 0.3f : 0.7f)) continue;
            float[] n = page.notes[i];
            g.drawString(font, Component.translatable("binder.relicforge.note." + divider + "." + i),
                    ox + page.minX - 20 + (int) (n[0] * (w - 40)), oy + page.minY - 10 + (int) (n[1] * h), BinderArt.MARGIN_NOTE, false);
        }
        // Lines (vanilla's geometry: out of the parent's right side, down the elbow, into the child), then frames.
        for (Advancement a : page.nodes) {
            if (!shown(a)) continue;
            Advancement parent = a.getParent();
            while (parent != null && (parent.getDisplay() == null || !page.nodes.contains(parent))) parent = parent.getParent();
            if (parent == null || !shown(parent)) continue;
            int px = Page.x(parent), py = Page.y(parent), cx = Page.x(a), cy = Page.y(a);
            int i0 = ox + px + 13, elbow = ox + px + 26 + 4, k = oy + py + 13, l = ox + cx + 13, i1 = oy + cy + 13;
            boolean d = done(a);
            BinderArt.hLine(g, elbow, i0, k, d);
            BinderArt.hLine(g, l, elbow, i1, d);
            BinderArt.vLine(g, elbow, i1, k, d);
        }
        for (Advancement a : page.nodes) {
            if (!shown(a)) continue;
            int x = ox + Page.x(a), y = oy + Page.y(a);
            boolean d = done(a), red = !d && book.redacted(a);
            BinderArt.frame(g, a.getDisplay().getFrame(), red, d, x + 3, y);
            if (!red) BinderArt.icon(g, a.getDisplay().getIcon(), x + 8, y + 5, d);
            // Secrets step 9: an Incidents page's line in House Script under it, pencil once earned, blacked out before.
            int[] line = IncidentGlyphs.of(a.getId().getPath());
            if (line != null) IncidentGlyphs.draw(g, line, x + 16, y + 27, d ? BinderArt.PENCIL : BinderArt.DARK_INK);
        }
        g.disableScissor();
    }

    /** The sticky note over the hovered page, if any. */
    private boolean hoverNote(GuiGraphics g, Page page, int ix, int iy, int mx, int my) {
        if (mx <= ix || mx >= ix + 234 || my <= iy || my >= iy + 113) return false;
        int ox = ix + Mth.floor(page.scrollX), oy = iy + Mth.floor(page.scrollY);
        for (Advancement a : page.nodes) {
            if (!shown(a)) continue;
            int x = ox + Page.x(a), y = oy + Page.y(a);
            if (mx < x || mx > x + 26 || my < y || my > y + 26) continue;
            boolean d = done(a), red = !d && book.redacted(a);
            DisplayInfo info = a.getDisplay();
            FormattedCharSequence title = (red ? Component.translatable("binder.relicforge.redacted.title") : info.getTitle()).getVisualOrderText();
            List<FormattedCharSequence> desc = font.split(red ? Component.translatable("binder.relicforge.redacted") : info.getDescription(), 150);
            String footer = null;
            int got = 0, of = 0;
            AdvancementProgress p = progress.get(a);
            if (d) footer = Component.translatable("binder.relicforge.filed_note").getString();
            else if (p != null && p.getProgressText() != null) {
                footer = p.getProgressText();
                String[] parts = footer.split("/");
                try {
                    got = Integer.parseInt(parts[0].trim());
                    of = Integer.parseInt(parts[1].trim());
                } catch (RuntimeException ignored) {
                    of = 0;
                }
            }
            BinderArt.note(g, font, x + 30, y, width, height, title, desc, footer, got, of, d);
            return true;
        }
        return false;
    }

    private void play(net.minecraft.sounds.SoundEvent sound, float pitch, float volume) {
        if (minecraft != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    /** Plan 08, house rule 5: the world keeps running behind the binder, in single player as in multiplayer. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
