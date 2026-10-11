package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The four resources beside Mana and Stamina (rf238), as the HUD draws them over the bars (client.CoreHudOverlay):
 * slim strips in each one's colour with its initial on the cap, drawn bigger. Rage climbs as blows land and drains
 * when the fight stops; Heat rises with each cast, overheats at the top (the strip flashes while it vents); Souls
 * gather one pip per kill and are spent three at a time; Charges are a relic's own three pips, spent and
 * trickling back. Hover a strip for what fills and empties it.
 */
public final class ResourceStrips extends Anim {
    private static final int ROUND = 200, STRIP_H = 9, GLYPH = 9, BAR_W = 70;
    private static final String[] IDS = {"rage", "heat", "souls", "charges"};
    private static final int[] COLOURS = {0xE0362C, 0xFF8A2B, 0x5FE3E8, 0xF2E6B8};
    private static final int[] MAX = {100, 100, 10, 3};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float r = time(partial) % ROUND;
        float s = 1.5f;
        int left = x + 6, top = y + 8;
        for (int i = 0; i < 4; i++) {
            int sy = top + i * 28;
            double value = value(i, r);
            boolean venting = i == 1 && r >= 100 && r < 150;
            strip(c, left, sy, s, IDS[i], COLOURS[i], value, MAX[i], venting && ((int) r / 4) % 2 == 0);
            int tx = left + (int) ((GLYPH + BAR_W + 4) * s);
            c.text("relicforge.resource." + IDS[i], tx, sy, 0xFF000000 | COLOURS[i]);
            c.text("guide.relicforge.ui.resource." + IDS[i], tx, sy + 10, Draw.MUTED);
            String event = event(i, r);
            if (!event.isEmpty()) {
                int ew = c.width("relicforge.resource." + IDS[i]);
                c.text(event, tx + ew + 6, sy, Draw.TEXT);
            }
            c.tip(left, sy - 2, w - 12, 26, "guide.relicforge.ui.resource." + IDS[i] + ".tip");
        }
    }

    /** What the resource {@code i} holds at {@code r} ticks into the round. */
    private static double value(int i, float r) {
        return switch (i) {
            // Rage: hits from 10 to 130 build it to about 90, then it drains 4 a second after the fight.
            case 0 -> r < 10 ? 0 : r < 130 ? Math.min(92, (int) ((r - 10) / 12) * 9.2) : Math.max(0, 92 - (r - 130) * 1.4);
            // Heat: a cast every 20 ticks adds 25; at 100 it overheats and vents back down.
            case 1 -> r < 100 ? Math.min(100, (int) (r / 20) * 25 + 25 * Math.min(1, (r % 20) / 3)) : r < 150 ? 100 - (r - 100) * 2 : 0;
            // Souls: a kill every 25 ticks, then three are spent at 150.
            case 2 -> {
                int kills = (int) Math.min(6, r / 25);
                yield r >= 150 ? kills - 3 : kills;
            }
            // Charges: spent at 20, 40 and 60, then one back every 40 ticks.
            default -> {
                double v = 3 - (r >= 20 ? 1 : 0) - (r >= 40 ? 1 : 0) - (r >= 60 ? 1 : 0);
                if (r >= 60) v = Math.min(3, (r - 60) / 40.0);
                yield v;
            }
        };
    }

    /** A short note on what just happened to resource {@code i}, or "" for nothing. */
    private static String event(int i, float r) {
        return switch (i) {
            case 0 -> r >= 10 && r < 130 ? "guide.relicforge.ui.resource.rage.hit" : r >= 140 && r < 190 ? "guide.relicforge.ui.resource.rage.drain" : "";
            case 1 -> r >= 100 && r < 150 ? "guide.relicforge.ui.resource.heat.vent" : "";
            case 2 -> r >= 150 && r < 175 ? "guide.relicforge.ui.resource.souls.spend" : r >= 25 && r < 150 && r % 25 < 10 ? "guide.relicforge.ui.resource.souls.kill" : "";
            default -> r >= 20 && r < 70 ? "guide.relicforge.ui.resource.charges.spend" : "";
        };
    }

    private static void strip(Canvas c, int x, int y, float s, String id, int rgb, double value, int max, boolean flash) {
        int topCol = 0xFF000000 | lighten(rgb, 0.35f), bottom = 0xFF000000 | darken(rgb, 0.25f);
        int cap = (int) (GLYPH * s), bw = (int) (BAR_W * s), sh = (int) (STRIP_H * s);
        c.fill(x, y, x + cap + 1, y + sh, 0xFF0B0B10);
        c.fill(x + 1, y + 1, x + cap, y + sh - 1, 0xE0181820);
        String initial = "=" + Character.toUpperCase(id.charAt(0));
        c.text(initial, x + (cap + 1 - c.width(initial)) / 2, y + (sh - 8) / 2, 0xFF000000 | rgb);
        int bx = x + cap;
        c.fill(bx, y, bx + bw, y + sh, flash ? 0xFFE06020 : 0xFF0B0B10);
        int ix = bx + 1, iy = y + 1, iw = bw - 2, ih = sh - 2;
        c.fill(ix, iy, ix + iw, iy + ih, 0xE0181820);
        if (max <= 10) {
            int whole = (int) Math.floor(value + 0.01);
            double part = value - whole;
            for (int i = 0; i < max; i++) {
                int p0 = ix + iw * i / max, p1 = ix + iw * (i + 1) / max - (i < max - 1 ? 1 : 0);
                if (i < whole) {
                    for (int k = 0; k < ih; k++) c.fill(p0, iy + k, p1, iy + k + 1, Draw.lerp(topCol, bottom, k / (double) (ih - 1)));
                    c.fill(p0, iy, p1, iy + 1, 0x60FFFFFF);
                } else if (i == whole && part > 0.01) {
                    c.fill(p0, iy + ih - Math.max(1, (int) Math.round(ih * part)), p1, iy + ih, (bottom & 0x00FFFFFF) | 0x90000000);
                }
            }
            return;
        }
        int fw = (int) Math.round(iw * Math.max(0, Math.min(1, value / max)));
        if (fw > 0) {
            for (int k = 0; k < ih; k++) c.fill(ix, iy + k, ix + fw, iy + k + 1, Draw.lerp(topCol, bottom, k / (double) (ih - 1)));
            c.fill(ix, iy, ix + fw, iy + 1, 0x60FFFFFF);
            if (fw < iw) c.fill(ix + fw - 1, iy, ix + fw, iy + ih, Draw.WHITE);
        }
        String text = "=" + (int) Math.floor(Math.max(0, value) + 0.01);
        c.text(text, ix + iw - c.width(text) - 2, iy + (ih - 8) / 2, Draw.WHITE);
    }

    private static int lighten(int rgb, float t) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        return ((int) (r + (255 - r) * t) << 16) | ((int) (g + (255 - g) * t) << 8) | (int) (b + (255 - b) * t);
    }

    private static int darken(int rgb, float t) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        return ((int) (r * (1 - t)) << 16) | ((int) (g * (1 - t)) << 8) | (int) (b * (1 - t));
    }
}
