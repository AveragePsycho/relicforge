package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.alchemy.SealRunes;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;

import java.util.List;

/**
 * A rune seal (rf114): the Wounded rune is drawn into a flask's wax and pressed; then, with the sealed flasks in
 * the hotbar, blows knock the bearer's health down, and as it crosses the line one flask breaks its seal and is
 * drunk on its own.
 */
public final class SealRunesDemo extends Anim {
    private static final Stroke WOUNDED = Stroke.draw("dqdq", new Hex(-2, 1), 0);
    private static final int DRAW = 50, PRESS = 64, ROUND = 230;
    /** When each blow lands, and the bearer's health after it. */
    private static final int[] HITS = {90, 118, 146};
    private static final double[] AFTER = {0.72, 0.52, 0.31};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % ROUND;
        // The wax, a slate of dots, the rune drawn across it.
        int cx = x + 52, cy = y + 52, r = 44;
        Draw.disc(c, cx, cy, r + 3, 0xFF7A1A18);
        Draw.disc(c, cx, cy, r, 0xFFB0302C);
        // Zoomed in on the rune: twice a face's lattice.
        List<Hex> pts = WOUNDED.points();
        double mu = 0, mv = 0;
        for (Hex p : pts) {
            mu += Slate.uv(p)[0] / pts.size();
            mv += Slate.uv(p)[1] / pts.size();
        }
        double zoom = 2 * r * 1.9;
        for (Hex d : Slate.dots()) {
            double[] uv = Slate.uv(d);
            int dx = cx + (int) Math.round((uv[0] - mu) * zoom), dy = cy + (int) Math.round((uv[1] - mv) * zoom);
            if (Math.hypot(dx - cx, dy - cy) < r - 4) c.fill(dx - 1, dy - 1, dx + 1, dy + 1, 0xFF7A1A18);
        }
        float drawn = Math.min(1, t / DRAW) * (pts.size() - 1);
        int groove = t >= PRESS ? 0xFF5A1010 : 0xFFF2D27A;
        for (int i = 0; i + 1 < pts.size() && i < drawn; i++) {
            double[] a = Slate.uv(pts.get(i)), b = Slate.uv(pts.get(i + 1));
            double f = Math.min(1, drawn - i);
            double ax = cx + (a[0] - mu) * zoom, ay = cy + (a[1] - mv) * zoom;
            double bx = cx + (b[0] - mu) * zoom, by = cy + (b[1] - mv) * zoom;
            Draw.line(c, ax, ay, ax + (bx - ax) * f, ay + (by - ay) * f, groove, 3);
            if (i + 1 >= drawn && t < DRAW) Draw.cursor(c, (int) (ax + (bx - ax) * f), (int) (ay + (by - ay) * f), true);
        }
        if (drawn > 0) {
            double[] s0 = Slate.uv(pts.get(0));
            Draw.disc(c, cx + (s0[0] - mu) * zoom, cy + (s0[1] - mv) * zoom, 2.5, groove);
        }
        AlchemyArt.small(c, t < PRESS ? "rune.relicforge.name.wounded" : "rune.relicforge.seal.when.wounded", cx, y + 104, 0.6f,
                t < PRESS ? Draw.WARN : Draw.GOOD, Math.round(SealRunes.display("wounded", 0.4)));
        if (t >= DRAW && t < PRESS + 8) {
            Draw.pill(c, "guide.relicforge.ui.alchemy.press_seal", cx, y + 114, Draw.EMBER);
            if (t >= PRESS) Draw.sparkle(c, cx + 30, cy - 30, 5, Draw.WHITE);
        }
        // The bearer: health knocked down blow by blow; crossing the line breaks a seal.
        int px = x + 150, ground = y + 84;
        double health = 1;
        int lastHit = -1;
        for (int i = 0; i < HITS.length; i++) if (t >= HITS[i]) {
            health = AFTER[i];
            lastHit = i;
        }
        int fired = HITS[2];
        boolean drunk = t >= fired + 10;
        if (drunk) health = Math.min(1, AFTER[2] + Math.min(1, (t - fired - 10) / 20f) * 0.45);
        boolean struck = lastHit >= 0 && t - HITS[lastHit] < 6;
        Draw.player(c, px + (struck ? -2 : 0), ground, 40);
        if (struck) Draw.sparkle(c, px + 6, ground - 24, 4, Draw.BAD);
        AlchemyArt.creature(c, px + 40, ground, Draw.BAD, 0);
        int bx = x + 130, by = y + 10, bw = 100;
        Draw.box(c, bx, by, bw, 6, Draw.DEEP, Draw.FRAME);
        c.fill(bx, by, bx + (int) Math.round(health * bw), by + 6, drunk ? 0xFFE86A8A : Draw.BAD);
        int line = bx + (int) Math.round(0.4 * bw);
        c.fill(line, by - 3, line + 1, by + 9, Draw.WHITE);
        c.scaled("=40%", line - 6, by + 9, 0.55f, Draw.TEXT);
        // The hotbar, the sealed flasks in it.
        int hx = x + 128, hy = y + 98;
        for (int s = 0; s < 5; s++) Draw.slot(c, hx + s * 20, hy);
        int count = t >= fired ? 2 : 3;
        c.icon(new Icon("flask", count, "sample:" + AlchemyArt.SAMPLE_HEALTH + ":sealed", ""), hx + 41, hy + 1, 1);
        if (t >= fired && t < fired + 30) {
            float k = (t - fired) / 30f;
            int fx = (int) (hx + 49 + (px + 8 - hx - 49) * Math.min(1, k * 2)), fy = (int) (hy - Math.min(1, k * 2) * (hy - ground + 30));
            AlchemyArt.flask(c, fx, fy, AlchemyArt.HEALTH, 1 - k, false);
            AlchemyArt.mist(c, hx + 49, hy - 6, AlchemyArt.WAX, k, 8);
            Draw.pill(c, "guide.relicforge.ui.alchemy.seal_breaks", px + 20, y + 26, Draw.GOOD);
        }
    }
}
