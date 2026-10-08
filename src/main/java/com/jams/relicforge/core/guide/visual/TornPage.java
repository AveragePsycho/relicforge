package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * A page someone tore out of the guide and someone else tucked back in: damp, yellowed, a ragged edge, a few
 * pencilled lines (one crossed out), a water stain. Nothing on it says where it's from, only that whoever wrote
 * it had been somewhere with a hum. Now and then the whole page dips, as if the light it's read by flickered.
 */
public final class TornPage extends Anim {
    private static final int PAPER = 0xFFD8C98E, PAPER_DARK = 0xFFB8A66A, STAIN = 0x30705A20, PENCIL = 0xFF4A4338,
            FAINT = 0xFF8A7E5E;
    private static final String[] LINES = {"hum", "carpet", "doors", "stairs", "still"};
    /** How far each line is indented and tilted (its drop over the line), for a hand that wasn't steady. */
    private static final int[] INDENT = {6, 14, 4, 10, 8};
    private static final int[] DROP = {1, 0, 2, 1, 0};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int px = x + 34, py = y + 6, pw = w - 68, ph = h - 12;
        // The page, its torn top edge and a dog-eared corner.
        c.fill(px + 3, py + 4, px + pw + 3, py + ph + 3, 0x50000000);
        c.fill(px, py + 4, px + pw, py + ph, PAPER);
        for (int i = 0; i < pw; i += 3) {
            int bite = (int) (Math.abs(Math.sin(i * 0.9) * 3 + Math.sin(i * 0.23) * 2));
            c.fill(px + i, py + bite, px + Math.min(pw, i + 3), py + 4, PAPER);
        }
        for (int i = 0; i < 10; i++) c.fill(px + pw - 10 + i, py + ph - 10 + (9 - i), px + pw, py + ph - 9 + (9 - i), 0xFF17131D);
        for (int i = 0; i < 10; i++) c.fill(px + pw - 10 + i, py + ph - 10 + (9 - i), px + pw - 10 + i + 1, py + ph, PAPER_DARK);
        // A water stain bleeding in from the left, and faint ruled lines.
        for (int r = 0; r < 4; r++) Draw.disc(c, px + 18 + r * 3, py + ph - 26 + r, 16 - r * 3, STAIN);
        for (int ly = py + 16; ly < py + ph - 6; ly += 15) c.fill(px + 6, ly + 10, px + pw - 6, ly + 11, 0x28506080);
        // The pencilled lines.
        for (int i = 0; i < LINES.length; i++) {
            int lx = px + INDENT[i], ly = py + 14 + i * 15;
            String key = "guide.relicforge.ui.torn." + LINES[i];
            int lw = c.width(key);
            float fit = Math.min(1, (pw - 10 - INDENT[i]) / (float) lw);
            int ink = i == 3 ? FAINT : PENCIL;
            c.scaled(key, lx, ly + DROP[i] * 0.5f, fit, ink);
            if (i == 3) c.fill(lx - 1, ly + 4, lx + (int) (lw * fit) + 1, ly + 5, PENCIL);
        }
        // The light it's read by flickers, rarely.
        float k = t % 97;
        if (k < 3 || (k > 5 && k < 6)) c.fill(x, y, x + w, y + h, 0x70000000);
    }
}
