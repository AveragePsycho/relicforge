package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * The relic panel left of the hotbar, drawn twice size: the selected relic in its gold frame, Mana
 * and Stamina with their numbers. A cast spends Mana (a pale trail shows what went), it refills;
 * a sprint drains Stamina below a fifth and the frame flashes red; a toggle lights a green pip.
 */
public final class CoreHudDemo extends Anim {
    private static final int ROUND = 160, SLOT = 22, BAR_H = 11, GLYPH = 9, BAR_W = 76;
    private static final String[] MANA_ICON = {"..#..", ".###.", "##.##", "#####", "##.##", ".###.", "..#.."};
    private static final String[] STAMINA_ICON = {"...##", "..##.", ".##..", "#####", "..##.", ".##..", "##..."};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float r = time(partial) % ROUND;
        // Mana: a cast at 20 spends 45; it refills. Stamina: a sprint from 70 drains it to 15, then back.
        double mana = r < 20 ? 120 : Math.min(120, 75 + (r - 30) * 0.9);
        if (r >= 20 && r < 30) mana = 75;
        double manaTrail = r >= 20 && r < 55 ? Math.max(mana, 120 - (r - 20) * 1.3) : mana;
        double stam = r < 70 ? 100 : r < 110 ? 100 - (r - 70) * 2.1 : Math.min(100, 16 + (r - 110) * 1.8);
        boolean toggled = r > 120;
        // Twice size, the way you'd see it up close.
        float s = 2;
        int px = x + (int) ((w - (SLOT + 2 + GLYPH + BAR_W) * s) / 2), py = y + 34;
        Canvas z = new Scaled(c, px, py, s);
        z.fill(0, 0, SLOT, SLOT, 0xFF0B0B10);
        z.fill(1, 1, SLOT - 1, SLOT - 1, 0xFF6A5420);
        z.fill(2, 2, SLOT - 2, SLOT - 2, 0xD0141218);
        z.fill(1, 1, SLOT - 1, 2, 0xFFFFD24A);
        z.fill(1, 1, 2, SLOT - 1, 0xFFE0B040);
        c.icon(Icon.relic("rare"), px + (int) (3 * s), py + (int) (3 * s), s);
        if (toggled) z.fill(2, -4, 5, -1, 0xFF55FF77);
        bar(z, SLOT + 2, 0, mana / 120, manaTrail / 120, 0xFF6FB4FF, 0xFF2A5FE0, 0xFFB9D8FF, MANA_ICON, false);
        bar(z, SLOT + 2, BAR_H, stam / 100, stam / 100, 0xFFFFE07A, 0xFFD9921E, 0xFFFFF0C4, STAMINA_ICON, stam < 20 && (ticks / 5) % 2 == 0);
        // The numbers, at normal size so they stay crisp.
        int bx = px + (int) ((SLOT + 2 + GLYPH) * s);
        Draw.centred(c, "=" + (int) mana + " / 120", bx + (int) (BAR_W * s / 2), py + 6, Draw.WHITE);
        Draw.centred(c, "=" + (int) stam + " / 100", bx + (int) (BAR_W * s / 2), py + 6 + (int) (BAR_H * s), Draw.WHITE);
        // Callouts.
        c.text("guide.relicforge.ui.selected", px - 4, py - 22, Draw.EMBER);
        c.text("guide.relicforge.ui.mana", bx, py - 12, 0xFF6FB4FF);
        c.text("guide.relicforge.ui.stamina", bx + c.width("guide.relicforge.ui.mana") + 10, py - 12, 0xFFFFE07A);
        String event = r < 20 ? "" : r < 55 ? "guide.relicforge.ui.hud.cast" : r < 70 ? "" : r < 110 ? "guide.relicforge.ui.hud.sprint"
                : toggled ? "guide.relicforge.ui.hud.toggle" : "";
        if (!event.isEmpty()) Draw.pill(c, event, x + w / 2, y + h - 14, Draw.TEXT);
    }

    private static void bar(Canvas z, int x, int y, double fill, double trail, int top, int bottom, int trailCol, String[] glyph, boolean low) {
        z.fill(x, y, x + GLYPH + 1, y + BAR_H, 0xFF0B0B10);
        z.fill(x + 1, y + 1, x + GLYPH, y + BAR_H - 1, 0xE0181820);
        for (int r = 0; r < glyph.length; r++)
            for (int k = 0; k < glyph[r].length(); k++)
                if (glyph[r].charAt(k) == '#') z.fill(x + 2 + k, y + 2 + r, x + 3 + k, y + 3 + r, top);
        int bx = x + GLYPH;
        z.fill(bx, y, bx + BAR_W, y + BAR_H, low ? 0xFFB02828 : 0xFF0B0B10);
        int ix = bx + 1, iy = y + 1, iw = BAR_W - 2, ih = BAR_H - 2;
        z.fill(ix, iy, ix + iw, iy + ih, 0xE0181820);
        int tw = (int) Math.round(iw * trail), fw = (int) Math.round(iw * fill);
        if (tw > fw) z.fill(ix + fw, iy, ix + tw, iy + ih, trailCol & 0xB0FFFFFF);
        for (int k = 0; k < ih; k++) z.fill(ix, iy + k, ix + fw, iy + k + 1, Draw.lerp(top, bottom, k / (double) (ih - 1)));
        if (fw < iw && fw > 0) z.fill(ix + fw - 1, iy, ix + fw, iy + ih, Draw.WHITE);
    }

    /** Draws fills scaled up about an origin, for pixel art at twice size. */
    private record Scaled(Canvas c, int ox, int oy, float s) implements Canvas {
        @Override
        public void fill(int x0, int y0, int x1, int y1, int argb) {
            c.fill(ox + Math.round(x0 * s), oy + Math.round(y0 * s), ox + Math.round(x1 * s), oy + Math.round(y1 * s), argb);
        }

        @Override
        public int text(String key, int x, int y, int argb, Object... args) {
            return c.text(key, ox + Math.round(x * s), oy + Math.round(y * s), argb, args);
        }

        @Override
        public int width(String key, Object... args) {
            return c.width(key, args);
        }

        @Override
        public void scaled(String key, float x, float y, float scale, int argb, Object... args) {
            c.scaled(key, ox + x * s, oy + y * s, scale * s, argb, args);
        }

        @Override
        public int paragraph(String key, int x, int y, int w, int argb) {
            return c.paragraph(key, ox + Math.round(x * s), oy + Math.round(y * s), w, argb);
        }

        @Override
        public void icon(com.jams.relicforge.core.guide.Icon icon, int x, int y, float scale) {
            c.icon(icon, ox + Math.round(x * s), oy + Math.round(y * s), scale * s);
        }

        @Override
        public void tip(int x, int y, int w, int h, String key, Object... args) {
            c.tip(ox + Math.round(x * s), oy + Math.round(y * s), Math.round(w * s), Math.round(h * s), key, args);
        }
    }
}
