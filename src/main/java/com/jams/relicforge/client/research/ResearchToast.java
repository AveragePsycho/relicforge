package com.jams.relicforge.client.research;

import com.jams.relicforge.core.research.Grade;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Research (rf398): a Finding as a slip of paper sliding in: a wax seal in its grade's colour, the grade, the Ledger's
 * one-line write-up, and the title it earned if any.
 */
public final class ResearchToast implements Toast {
    private static final int W = 200, PAPER = 0xFFE9DFC6, PAPER_DARK = 0xFFC9B994, INK = 0xFF3B2F22, MUTED = 0xFF7A6A52, GOLD = 0xFFB0872E;
    private final Grade grade;
    private final Component deed;
    @Nullable
    private final Component title;
    private final boolean owed;
    private List<FormattedCharSequence> lines;

    public ResearchToast(Grade grade, Component deed, @Nullable Component title, boolean owed) {
        this.grade = grade;
        this.deed = deed;
        this.title = title;
        this.owed = owed;
    }

    @Override
    public int width() {
        return W;
    }

    @Override
    public int height() {
        return 22 + 9 * Math.max(1, lines == null ? 2 : lines.size()) + (title != null ? 10 : 0);
    }

    @Override
    public Visibility render(GuiGraphics g, ToastComponent toasts, long time) {
        Font font = toasts.getMinecraft().font;
        if (lines == null) lines = font.split(deed, W - 40).stream().limit(3).toList();
        int h = height();
        // The paper: a torn-edged slip with a darker rim.
        g.fill(0, 0, W, h, PAPER_DARK);
        g.fill(1, 1, W - 1, h - 1, PAPER);
        for (int x = 3; x < W - 3; x += 7) g.fill(x, h - 2, x + 3, h - 1, PAPER_DARK);
        g.fill(30, 4, 31, h - 4, 0x30A0502A); // the margin rule
        // The wax seal, pressed in its grade's colour.
        int c = grade.colour;
        int sx = 6, sy = 6;
        g.fill(sx + 2, sy, sx + 16, sy + 18, darker(c));
        g.fill(sx, sy + 2, sx + 18, sy + 16, darker(c));
        g.fill(sx + 3, sy + 2, sx + 15, sy + 16, c);
        g.fill(sx + 2, sy + 3, sx + 16, sy + 15, c);
        g.fill(sx + 6, sy + 6, sx + 12, sy + 12, darker(c));
        g.fill(sx + 7, sy + 7, sx + 11, sy + 11, lighter(c));
        // The grade and the write-up.
        Component head = Component.translatable("research.relicforge.toast.head", Component.translatable(grade.langKey()));
        g.drawString(font, head, 36, 5, darker(c), false);
        if (owed) g.drawString(font, Component.translatable("research.relicforge.toast.owed"), W - 6 - font.width(Component.translatable("research.relicforge.toast.owed")), 5, MUTED, false);
        int y = 16;
        for (FormattedCharSequence l : lines) {
            g.drawString(font, l, 36, y, INK, false);
            y += 9;
        }
        if (title != null) g.drawString(font, title, 36, y + 1, GOLD, false);
        return time >= 6500L * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
    }

    private static int darker(int c) {
        int r = (c >> 16 & 255) * 3 / 5, gg = (c >> 8 & 255) * 3 / 5, b = (c & 255) * 3 / 5;
        return 0xFF000000 | r << 16 | gg << 8 | b;
    }

    private static int lighter(int c) {
        int r = Math.min(255, (c >> 16 & 255) + 60), gg = Math.min(255, (c >> 8 & 255) + 60), b = Math.min(255, (c & 255) + 60);
        return 0xFF000000 | r << 16 | gg << 8 | b;
    }
}
