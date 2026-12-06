package com.jams.relicforge.client.pocket;

import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.pocket.PocketFacets;
import com.jams.relicforge.core.pocket.PocketFacets.Facet;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.PickerConfirmPacket;
import com.jams.relicforge.network.PickerOpenPacket;
import com.jams.relicforge.pocket.PocketSpend;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * Instrument family. The pile picker (design P7 B / P8 A / P10 B, mockup h_pile_picker): a station, the Hearth or a fusion wants
 * something the Pocket holds, and the player says exactly which piles it comes from. Kept piles are listed but never
 * offered. "Auto pick" takes from the biggest unkept piles; "Remember for this station" lets the station do that on
 * its own next time.
 */
public class PickerScreen extends Screen {
    private static final int W = 236, ROWS = 6, ROW_H = 20, LIST_Y = 34;
    private static final float SMALL = 0.75f;

    private final String context;
    private final int need;
    private final boolean rememberable;
    private boolean remember;
    private final List<Row> rows = new ArrayList<>();
    private int scroll;
    private boolean answered;
    private Screen back;
    private int left, top, height_;

    private static final class Row {
        final ItemStack stack;
        final long count;
        final boolean kept;
        final String detail;
        long chosen;

        Row(PickerOpenPacket.Entry e) {
            stack = e.stack();
            count = e.count();
            kept = e.kept();
            PocketFacets f = Facets.of(stack, kept);
            List<PocketFacets.Part> parts = new ArrayList<>(f.of(Facet.AFFINITY));
            parts.addAll(f.of(Facet.ELEMENT));
            detail = parts.stream().map(PocketFacets.Part::label).collect(Collectors.joining(" · "));
        }
    }

    public static void open(PickerOpenPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        PickerScreen s = new PickerScreen(msg);
        // Opened over a container (the Hearth, the Pocket itself): go back to it after, as it is still open.
        if (mc.screen instanceof AbstractContainerScreen<?> c && mc.player != null && c.getMenu() == mc.player.containerMenu) s.back = c;
        mc.setScreen(s);
    }

    private PickerScreen(PickerOpenPacket msg) {
        super(Component.translatable("screen.relicforge.pocket.picker", stationName(msg.context())));
        context = msg.context();
        need = msg.need();
        rememberable = msg.rememberable();
        remember = msg.remembered();
        for (PickerOpenPacket.Entry e : msg.entries()) rows.add(new Row(e));
        // Spendable piles first, biggest first; Kept ones at the bottom, greyed.
        rows.sort(Comparator.comparing((Row r) -> r.kept).thenComparingLong(r -> -r.count));
    }

    /** "Tempered upgrade", "Forge flux", "Fusing (Rare)"... */
    public static Component stationName(String context) {
        if (context.startsWith(PocketSpend.FUSE + ":")) {
            String r = context.substring(PocketSpend.FUSE.length() + 1);
            return Component.translatable("pocket.relicforge.station.fuse", Component.translatable("rarity.relicforge." + r));
        }
        return Component.translatable("pocket.relicforge.station." + context);
    }

    @Override
    protected void init() {
        height_ = LIST_Y + ROWS * ROW_H + (rememberable ? 46 : 32);
        left = (width - W) / 2;
        top = (height - height_) / 2;
    }

    private long chosen() {
        long n = 0;
        for (Row r : rows) n += r.chosen;
        return n;
    }

    private boolean ready() {
        long c = chosen();
        return need > 0 ? c == need : c > 0;
    }

    /** Lowest-ranked, then biggest, unkept piles first, on top of what is already chosen (the same rule a remembered station uses). */
    private void autoPick() {
        if (need <= 0) return;
        long have = chosen();
        List<Row> order = new ArrayList<>(rows);
        order.removeIf(r -> r.kept);
        // Lowest-ranked shards first, then the biggest piles: the same order a remembered station uses.
        order.sort(Comparator.comparingInt((Row r) -> com.jams.relicforge.item.RelicShardItem.rarity(r.stack).map(Enum::ordinal).orElse(0))
                .thenComparingLong(r -> -r.count));
        for (Row r : order) {
            if (have >= need) break;
            long more = Math.min(r.count - r.chosen, need - have);
            if (more <= 0) continue;
            r.chosen += more;
            have += more;
        }
    }

    private void bump(Row r, long by) {
        if (r.kept) return;
        long room = need > 0 ? need - chosen() : Long.MAX_VALUE;
        if (by > 0) by = Math.min(by, room);
        r.chosen = Math.max(0, Math.min(r.count, r.chosen + by));
    }

    // --- layout ----------------------------------------------------------------------------------

    private int rowY(int i) {
        return top + LIST_Y + (i - scroll) * ROW_H;
    }

    private int[] minus(int i) {
        return new int[] {left + W - 62, rowY(i) + 5, 10, 10};
    }

    private int[] plus(int i) {
        return new int[] {left + W - 22, rowY(i) + 5, 10, 10};
    }

    private int buttonsY() {
        return top + LIST_Y + ROWS * ROW_H + 8;
    }

    private int[] autoButton() {
        return new int[] {left + 10, buttonsY(), 64, 14};
    }

    private int[] useButton() {
        return new int[] {left + W - 140, buttonsY(), 64, 14};
    }

    private int[] cancelButton() {
        return new int[] {left + W - 72, buttonsY(), 62, 14};
    }

    private int[] rememberBox() {
        return new int[] {left + 10, buttonsY() + 20, 9, 9};
    }

    private int maxScroll() {
        return Math.max(0, rows.size() - ROWS);
    }

    // --- drawing ---------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        ForgeFrame.window(g::fill, left, top, W, height_, 0x5EED);
        int tw = font.width(title);
        g.drawCenteredString(font, title, left + W / 2, top + 8, ForgeFrame.VALUE);
        ForgeFrame.rule(g::fill, left + 8, left + W / 2 - tw / 2 - 6, top + 11);
        ForgeFrame.rule(g::fill, left + W / 2 + tw / 2 + 6, left + W - 8, top + 11);
        long c = chosen();
        Component tally = need > 0 ? Component.translatable("screen.relicforge.pocket.picker.chosen", c, need)
                : Component.translatable("screen.relicforge.pocket.picker.chosen_any", c);
        small(g, tally.getString(), left + 12, top + 22, ready() ? ForgeFrame.GOOD : ForgeFrame.INK);
        String hint = Component.translatable("screen.relicforge.pocket.picker.hint").getString();
        small(g, hint, left + W - 12 - (int) (font.width(hint) * SMALL), top + 22, ForgeFrame.MUTED);

        g.fill(left + 8, top + LIST_Y - 1, left + W - 8, top + LIST_Y + ROWS * ROW_H + 1, ForgeFrame.FIELD);
        if (rows.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("screen.relicforge.pocket.picker.none"), left + W / 2,
                    top + LIST_Y + ROWS * ROW_H / 2 - 4, ForgeFrame.MUTED);
        }
        Row hovered = null;
        for (int i = scroll; i < Math.min(rows.size(), scroll + ROWS); i++) {
            Row r = rows.get(i);
            int y = rowY(i);
            boolean over = in(mx, my, left + 8, y, W - 16, ROW_H);
            if (r.chosen > 0) g.fill(left + 9, y, left + W - 9, y + ROW_H, ForgeKit.Pocket.CHOSEN);
            else if (over && !r.kept) g.fill(left + 9, y, left + W - 9, y + ROW_H, ForgeKit.light(0x18));
            if (i > scroll) g.fill(left + 12, y, left + W - 12, y + 1, ForgeKit.Pocket.RULE);
            g.renderItem(r.stack, left + 12, y + 2);
            if (r.kept) g.fill(left + 12, y + 2, left + 28, y + 18, ForgeKit.Pocket.KEPT);
            String name = font.plainSubstrByWidth(r.stack.getHoverName().getString(), W - 120);
            g.drawString(font, name, left + 32, y + 2, r.kept ? ForgeFrame.MUTED : ForgeFrame.INK, false);
            String sub = r.kept ? Component.translatable("screen.relicforge.pocket.picker.kept").getString()
                    : r.detail.isEmpty() ? "" : r.detail;
            small(g, font.plainSubstrByWidth(sub, (int) ((W - 120) / SMALL)), left + 32, y + 12, r.kept ? ForgeKit.Pocket.INK_SOFT : ForgeFrame.MUTED);
            String have = "×" + r.count;
            small(g, have, left + W - 70 - (int) (font.width(have) * SMALL), y + 7, ForgeFrame.MUTED);
            if (r.kept) {
                PocketScreen.padlock(g, left + W - 38, y + 5, ForgeFrame.BRASS, true);
            } else {
                stepper(g, minus(i), "-", mx, my, r.chosen > 0);
                stepper(g, plus(i), "+", mx, my, r.chosen < r.count && (need <= 0 || c < need));
                String n = Long.toString(r.chosen);
                g.drawCenteredString(font, n, left + W - 37, y + 6, r.chosen > 0 ? ForgeFrame.VALUE : ForgeFrame.MUTED);
            }
            if (in(mx, my, left + 12, y + 2, 16, 16)) hovered = r;
        }
        if (maxScroll() > 0) {
            int h = ROWS * ROW_H, th = Math.max(10, h * ROWS / rows.size());
            int ty = top + LIST_Y + (h - th) * scroll / maxScroll();
            g.fill(left + W - 7, top + LIST_Y, left + W - 5, top + LIST_Y + h, ForgeKit.shade(0x40));
            g.fill(left + W - 7, ty, left + W - 5, ty + th, ForgeFrame.BRASS);
        }

        if (need > 0) button(g, autoButton(), Component.translatable("screen.relicforge.pocket.picker.auto"), mx, my, true);
        button(g, useButton(), Component.translatable("screen.relicforge.pocket.picker.use"), mx, my, ready());
        button(g, cancelButton(), Component.translatable("screen.relicforge.pocket.picker.cancel"), mx, my, true);
        if (rememberable) {
            int[] b = rememberBox();
            boolean over = in(mx, my, b[0], b[1], 160, b[3]);
            g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.BRASS_DARK);
            g.fill(b[0] + 1, b[1] + 1, b[0] + b[2] - 1, b[1] + b[3] - 1, ForgeFrame.FIELD);
            if (remember) g.fill(b[0] + 2, b[1] + 2, b[0] + b[2] - 2, b[1] + b[3] - 2, ForgeKit.Pocket.VIOLET);
            g.drawString(font, Component.translatable("screen.relicforge.pocket.picker.remember"), b[0] + 13, b[1] + 1,
                    over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.INK, false);
            if (over) g.renderTooltip(font, font.split(Component.translatable("screen.relicforge.pocket.picker.remember_tip"), 200), mx, my);
        }
        if (hovered != null) g.renderTooltip(font, hovered.stack, mx, my);
        super.render(g, mx, my, pt);
    }

    private void stepper(GuiGraphics g, int[] r, String s, int mx, int my, boolean live) {
        boolean over = live && in(mx, my, r);
        g.fill(r[0] - 1, r[1] - 1, r[0] + r[2] + 1, r[1] + r[3] + 1, over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.BRASS_DARK);
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], over ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        g.drawCenteredString(font, s, r[0] + r[2] / 2 + 1, r[1] + 1, live ? ForgeFrame.INK : ForgeKit.Pocket.OFF_TEXT);
    }

    private void button(GuiGraphics g, int[] r, Component text, int mx, int my, boolean live) {
        boolean over = live && in(mx, my, r);
        g.fill(r[0] - 1, r[1] - 1, r[0] + r[2] + 1, r[1] + r[3] + 1, over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.BRASS_DARK);
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], over ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        g.fill(r[0], r[1], r[0] + r[2], r[1] + 1, ForgeKit.light(0x30));
        g.drawCenteredString(font, text, r[0] + r[2] / 2, r[1] + 3, !live ? ForgeKit.Pocket.OFF : over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.INK);
    }

    private void small(GuiGraphics g, String s, int x, int y, int argb) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(SMALL, SMALL, 1);
        g.drawString(font, s, 0, 0, argb, false);
        g.pose().popPose();
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static boolean in(double mx, double my, int[] r) {
        return in(mx, my, r[0], r[1], r[2], r[3]);
    }

    // --- input -----------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        long step = hasShiftDown() ? 10 : 1;
        for (int i = scroll; i < Math.min(rows.size(), scroll + ROWS); i++) {
            Row r = rows.get(i);
            if (r.kept) continue;
            if (in(mx, my, minus(i))) {
                bump(r, -step);
                UiSounds.click(0.9f, 0.25f);
                return true;
            }
            if (in(mx, my, plus(i))) {
                bump(r, step);
                UiSounds.click(1.1f, 0.25f);
                return true;
            }
            // Clicking the row itself: left takes as much of this pile as fits, right clears it.
            if (in(mx, my, left + 8, rowY(i), W - 80, ROW_H)) {
                if (button == 1) r.chosen = 0;
                else bump(r, r.count);
                UiSounds.click(1f, 0.25f);
                return true;
            }
        }
        if (need > 0 && in(mx, my, autoButton())) {
            autoPick();
            UiSounds.click(1f, 0.25f);
            return true;
        }
        if (ready() && in(mx, my, useButton())) {
            UiSounds.click(1f, 0.25f);
            answer(true);
            return true;
        }
        if (in(mx, my, cancelButton())) {
            UiSounds.click(0.8f, 0.25f);
            answer(false);
            return true;
        }
        if (rememberable) {
            int[] b = rememberBox();
            if (in(mx, my, b[0], b[1], 160, b[3])) {
                remember = !remember;
                UiSounds.click(remember ? 1.05f : 0.85f, 0.25f);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        scroll = Mth.clamp(scroll - (int) Math.signum(delta), 0, maxScroll());
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && ready()) {
            answer(true);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    /** Sends the picks (or nothing, for Cancel) and closes. The server clears what it was waiting on either way. */
    private void answer(boolean use) {
        if (answered) return;
        answered = true;
        List<ItemStack> keys = new ArrayList<>();
        List<Long> counts = new ArrayList<>();
        if (use) {
            for (Row r : rows) {
                if (r.chosen <= 0) continue;
                keys.add(r.stack);
                counts.add(r.chosen);
            }
        }
        ModNetwork.CHANNEL.sendToServer(new PickerConfirmPacket(context, keys, counts, remember));
        Minecraft mc = Minecraft.getInstance();
        boolean stillOpen = back instanceof AbstractContainerScreen<?> c && mc.player != null && c.getMenu() == mc.player.containerMenu;
        mc.setScreen(stillOpen ? back : null);
    }

    @Override
    public void onClose() {
        answer(false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** The fusing context for shards of {@code r}. */
    public static String fuseContext(Rarity r) {
        return PocketSpend.FUSE + ":" + r.id();
    }
}
