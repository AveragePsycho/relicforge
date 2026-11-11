package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * A Stitch (Nether/End expansion 4.2): a Strand's bundle runs across the dark, an island hangs off its side with a
 * patch of its room on it, and on that a tear held shut by six staples. Held, the staples come out one by one; the
 * last lets the tear open, a figure steps through and it draws shut behind them. No words on it: the caption says how
 * things are.
 */
public final class SeamStitchDemo extends Anim {
    private static final int PERIOD = 240;
    private static final int FIBRE = 0xFFC9B45A, FIBRE_DARK = 0xFF8C7C3A, BIND = 0xFFEDEBDD, STONE = 0xFFDCD9A0,
            STONE_DARK = 0xFFA9A672, CARPET = 0xFFB59A48, GLOW = 0xFFFFF3B0, STAPLE = 0xFF6E6250;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        c.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFF0C0A12);
        float t = time(partial), ph = t % PERIOD;
        // The far web, faint behind.
        for (int i = 0; i < 3; i++) {
            int ly = y + 18 + i * 22;
            c.fill(x + 2, ly, x + w - 2, ly + 2, Draw.alpha(0xFF3C4654, 0.35));
        }
        // The Strand: a bundle with a stepped twist and bindings.
        int sy = y + 70;
        for (int sx = x + 2; sx < x + w - 2; sx += 6) {
            int k = (sx - x) / 6;
            boolean bind = k % 7 == 0;
            int top = bind ? sy - 2 : sy, bot = bind ? sy + 20 : sy + 18;
            c.fill(sx, top, Math.min(sx + 6, x + w - 2), bot, bind ? BIND : (k & 1) == 0 ? FIBRE : FIBRE_DARK);
            if (!bind) c.fill(sx + (k % 3) * 2, sy + 3, sx + (k % 3) * 2 + 2, sy + 15, FIBRE_DARK);
        }
        // The island hung off its near side, flush with the top, a patch of the Lobby on it.
        int ix0 = x + w / 2 - 44, ix1 = x + w / 2 + 44, iy = sy + 20;
        c.fill(ix0, iy, ix1, iy + 6, CARPET);
        for (int r = 0; r < 5; r++) c.fill(ix0 + 6 + r * 7, iy + 6 + r * 5, ix1 - 6 - r * 7, iy + 11 + r * 5, r % 2 == 0 ? STONE : STONE_DARK);
        // The tear and its staples.
        int cx = x + w / 2, ty0 = iy - 30, ty1 = iy;
        int picked = ph < 30 ? 0 : Math.min(6, (int) ((ph - 30) / 14));
        boolean open = ph >= 30 + 6 * 14 && ph < 200;
        float openness = !open ? 0 : Math.min(1, (ph - 114) / 12f) * (ph > 190 ? Math.max(0, (200 - ph) / 10f) : 1);
        int half = 2 + (int) (6 * openness);
        c.fill(cx - half, ty0, cx + half, ty1, Draw.alpha(GLOW, 0.35 + 0.55 * openness));
        c.fill(cx - 1, ty0, cx + 1, ty1, GLOW);
        for (int i = 0; i < 6; i++) {
            int yy = ty0 + 3 + i * 5;
            if (i < picked) {
                // Each one out leaves a spark where it was, for a moment.
                float since = ph - (30 + (i + 1) * 14);
                if (since >= 0 && since < 8) Draw.sparkle(c, cx + 5, yy, 2, GLOW);
                continue;
            }
            c.fill(cx - 5, yy, cx + 5, yy + 2, STAPLE);
        }
        // Someone holds it, then steps through.
        if (ph < 130) {
            Draw.player(c, cx - 22, iy, 24);
        } else if (ph < 170) {
            float f = (ph - 130) / 40f;
            int px = cx - 22 + (int) (f * 22);
            Draw.player(c, px, iy, Math.max(6, (int) (24 * (1 - f * 0.8))));
        } else if (ph < 180) {
            Draw.sparkle(c, cx, iy - 14, 4, GLOW);
        }
        c.icon(Icon.of("strand_fibre"), x + w - 26, y + h - 26, 1);
    }
}
