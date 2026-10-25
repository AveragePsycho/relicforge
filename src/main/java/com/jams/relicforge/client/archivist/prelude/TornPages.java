package com.jams.relicforge.client.archivist.prelude;

import com.jams.relicforge.core.archivist.Journal;
import com.jams.relicforge.core.archivist.JournalText;
import com.jams.relicforge.core.ui.ForgeFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * A torn journal page read (rf418): its entry, as the Ledger draws it, on a page of its own (P4, audit 2026-10-25; it
 * used to be printed into chat). Parchment on the forge's walnut, closed with Esc or a click.
 */
public final class TornPages {
    private TornPages() {}

    public static void read(int n) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        String title = JournalText.title(I18n.get("archivist.relicforge.journal." + n + ".title"), n);
        List<String> lines = new ArrayList<>();
        for (int i = 1; i <= Journal.lines(n); i++)
            lines.add(JournalText.line(I18n.get("archivist.relicforge.journal." + n + ".line." + i), n, i));
        mc.setScreen(new PageScreen(title, lines));
    }

    /** The page: a title over its lines, each wrapped to the paper, on a walnut frame. */
    static final class PageScreen extends Screen {
        private static final int PAPER = 0xFFE8DCC0, PAPER_DARK = 0xFFD4C4A0, INK = 0xFF3A2A1A, TITLE = 0xFF6A3A12;
        private static final int W = 240;
        private final String title;
        private final List<String> lines;

        PageScreen(String title, List<String> lines) {
            super(Component.literal(title));
            this.title = title;
            this.lines = lines;
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            renderBackground(g);
            int wrap = W - 28;
            List<FormattedCharSequence> body = new ArrayList<>();
            for (String l : lines) {
                body.addAll(font.split(Component.literal(l), wrap));
                body.add(FormattedCharSequence.EMPTY);
            }
            if (!body.isEmpty()) body.remove(body.size() - 1);
            int h = 40 + body.size() * 10;
            int x = width / 2 - W / 2, y = Math.max(6, height / 2 - h / 2);
            ForgeFrame.window(g::fill, x - 8, y - 8, W + 16, h + 16, 0x70A6E5L);
            g.fill(x, y, x + W, y + h, PAPER);
            // A torn bottom edge: the paper's darker underside showing in a ragged line.
            for (int i = 0; i < W; i += 3) {
                int d = (i * 7 + 3) % 5;
                g.fill(x + i, y + h - 1 - d, x + Math.min(W, i + 3), y + h, PAPER_DARK);
            }
            g.drawString(font, Component.literal(title), width / 2 - font.width(Component.literal(title)) / 2, y + 10, TITLE, false);
            g.fill(x + 14, y + 22, x + W - 14, y + 23, 0x406A3A12);
            int ly = y + 30;
            for (FormattedCharSequence l : body) {
                g.drawString(font, l, x + 14, ly, INK, false);
                ly += 10;
            }
            super.render(g, mouseX, mouseY, partialTick);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            onClose();
            return true;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
