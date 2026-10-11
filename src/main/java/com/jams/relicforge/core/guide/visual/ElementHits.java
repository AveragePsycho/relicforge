package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

import java.util.ArrayList;
import java.util.List;

/**
 * rf255: what the elements written as data do when they strike, besides hurt. On the left a creature takes one element's
 * hit after another (it is lifted by wind, rung by sound, stripped by metal, lit by radiance, swallowed by shadow); on the
 * right the elements with a hit of their own, the one showing lit (or the one under the mouse), and under them what it does.
 */
public final class ElementHits extends Anim {
    private static final int EACH = 60;

    /** The rolling elements with a hit of their own, in the wheel's order. */
    static List<String> elements() {
        List<String> out = new ArrayList<>();
        for (String e : ElementWheel.elements()) if (!ElementBook.hit(e).isEmpty()) out.add(e);
        return out;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        List<String> elements = elements();
        if (elements.isEmpty()) return;
        float t = time(partial);
        int lit = (int) (t / EACH) % elements.size();
        int lx = x + 128, rowH = 13, top = y + 6;
        for (int i = 0; i < elements.size(); i++) {
            if (c.hovering(lx - 2, top + i * rowH - 2, x + w - lx, rowH)) lit = i;
        }
        String me = elements.get(lit);
        int colour = ElementWheel.colour(me);
        float phase = (t % EACH) / EACH;

        // The stage.
        int sx = x + 4, sw = 112, ground = y + h - 18, fx = sx + sw / 2;
        Draw.box(c, sx, y + 4, sw, h - 12, 0xFF15121C, 0xFF2A2436);
        c.fill(sx + 1, ground, sx + sw - 1, ground + 1, 0xFF3A3448);
        stage(new Inside(c, sx + 1, y + 5, sx + sw - 1, y + h - 9), ElementBook.hit(me).cue(), fx, ground, colour, phase);

        // The elements.
        for (int i = 0; i < elements.size(); i++) {
            String e = elements.get(i);
            int ry = top + i * rowH;
            boolean on = i == lit;
            if (on) c.fill(lx - 2, ry - 2, x + w - 2, ry + rowH - 3, Draw.alpha(ElementWheel.colour(e), 0.18));
            c.fill(lx, ry + 2, lx + 5, ry + 7, ElementWheel.colour(e));
            c.text(ElementBook.guideKey(e), lx + 8, ry, on ? Draw.TEXT : Draw.MUTED);
        }
        int py = top + elements.size() * rowH + 4;
        String what = me.indexOf(':') < 0 ? "guide.relicforge.ui.element.hit." + me : "guide.relicforge.ui.element.hit.other";
        c.paragraph(what, lx, py, x + w - lx - 2, colour);
    }

    /** One creature (a stick player) taking the hit, {@code phase} 0..1 through it. */
    private static void stage(Canvas c, String cue, int fx, int ground, int colour, float phase) {
        double hit = Math.min(1, phase * 4); // the first quarter is the blow landing
        switch (cue) {
            case "gust" -> {
                // Lifted on a spiral of air, then let down.
                double lift = Math.sin(Math.min(1, phase * 1.6) * Math.PI) * 22;
                int fy = (int) Math.round(ground - lift);
                for (int i = 0; i < 10; i++) {
                    double a = phase * Math.PI * 6 + i * 0.7;
                    double r = 10 + (i % 3) * 2;
                    double px = fx + Math.cos(a) * r, py = ground - 2 - i * 4 - lift * 0.5;
                    Draw.disc(c, px, py, Math.sin(a) > 0 ? 1.6 : 1.1, Draw.alpha(colour, Math.sin(a) > 0 ? 0.9 : 0.45));
                }
                Draw.ring(c, fx, ground, 6 + hit * 16, Draw.alpha(colour, 1 - hit), 1);
                Draw.player(c, fx, fy, 32);
            }
            case "peal" -> {
                // Rings of sound roll out from its chest; it reels, stars round its head.
                int chest = ground - 20;
                for (int k = 0; k < 3; k++) {
                    double p = (phase * 2 + k / 3.0) % 1;
                    Draw.ring(c, fx, chest, 6 + p * 40, Draw.alpha(colour, 1 - p), 1);
                }
                int sway = phase < 0.5 ? (int) Math.round(Math.sin(phase * 40) * 2) : 0;
                Draw.player(c, fx + sway, ground, 32);
                if (phase < 0.5) {
                    for (int k = 0; k < 3; k++) {
                        double a = phase * 12 + k * 2.1;
                        Draw.sparkle(c, (int) (fx + Math.cos(a) * 7), (int) (ground - 36 + Math.sin(a) * 2), 2, Draw.WARN);
                    }
                }
            }
            case "shrapnel" -> {
                // Splinters spray off flat; plates of armour fall away.
                Draw.player(c, fx, ground, 32);
                int mid = ground - 16;
                for (int i = 0; i < 12; i++) {
                    double a = i * Math.PI * 2 / 12 + 0.2;
                    double d = 4 + hit * 34 + (i % 2) * 4;
                    double px = fx + Math.cos(a) * d, py = mid + Math.sin(a) * d * 0.35;
                    c.fill((int) px - 1, (int) py, (int) px + 2, (int) py + 1, Draw.alpha(colour, 1 - hit * 0.6));
                }
                // armour plates dropping, grey
                double fall = Math.min(1, phase * 2) * 14;
                c.fill(fx - 4, (int) (ground - 24 + fall), fx - 1, (int) (ground - 20 + fall), Draw.alpha(0xFFB8BEC6, 1 - phase));
                c.fill(fx + 1, (int) (ground - 22 + fall * 1.2), fx + 4, (int) (ground - 18 + fall * 1.2), Draw.alpha(0xFFB8BEC6, 1 - phase));
            }
            case "flare" -> {
                // A shaft of light falls on it; a halo hangs over its head and it keeps shining.
                double shaft = phase < 0.35 ? 1 : Math.max(0, 1 - (phase - 0.35) * 3);
                c.fill(fx - 7, ground - 90, fx + 7, ground, Draw.alpha(colour, 0.35 * shaft));
                c.fill(fx - 3, ground - 90, fx + 3, ground, Draw.alpha(0xFFFFFFFF, 0.4 * shaft));
                Draw.player(c, fx, ground, 32);
                Draw.ring(c, fx, ground - 36, 5, Draw.alpha(colour, 0.9), 1);
                Draw.ring(c, fx, ground - 16, 11 + Math.sin(phase * 20) * 0.8, Draw.alpha(colour, 0.5), 1); // glowing
            }
            case "shroud" -> {
                // Dark smoke closes in round it and clings.
                Draw.player(c, fx, ground, 32);
                for (int i = 0; i < 14; i++) {
                    double a = i * Math.PI * 2 / 14 + phase * 2;
                    double d = 30 * (1 - hit) + 11 + (i % 3);
                    double px = fx + Math.cos(a) * d, py = ground - 16 + Math.sin(a) * d * 1.2;
                    Draw.disc(c, px, py, 2.6, Draw.alpha(0xFF1A1424, 0.7));
                    Draw.disc(c, px, py, 1.2, Draw.alpha(colour, 0.6));
                }
            }
            default -> {
                Draw.player(c, fx, ground, 32);
                Draw.ring(c, fx, ground - 16, 4 + hit * 14, Draw.alpha(colour, 1 - hit), 2);
            }
        }
    }

    /** The page's canvas, with fills trimmed to the stage (rings and smoke that roll past its edge are cut off there). */
    private record Inside(Canvas c, int x0, int y0, int x1, int y1) implements Canvas {
        @Override public void fill(int ax, int ay, int bx, int by, int argb) {
            int l = Math.max(ax, x0), t = Math.max(ay, y0), r = Math.min(bx, x1), b = Math.min(by, y1);
            if (l < r && t < b) c.fill(l, t, r, b, argb);
        }
        @Override public int text(String key, int x, int y, int argb, Object... args) { return c.text(key, x, y, argb, args); }
        @Override public int width(String key, Object... args) { return c.width(key, args); }
        @Override public void scaled(String key, float x, float y, float scale, int argb, Object... args) { c.scaled(key, x, y, scale, argb, args); }
        @Override public int paragraph(String key, int x, int y, int w, int argb) { return c.paragraph(key, x, y, w, argb); }
        @Override public void icon(com.jams.relicforge.core.guide.Icon icon, int x, int y, float scale) { c.icon(icon, x, y, scale); }
        @Override public void tip(int x, int y, int w, int h, String key, Object... args) { c.tip(x, y, w, h, key, args); }
    }
}
