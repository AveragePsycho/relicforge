package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Canvas;

/**
 * A Hive in cut-away (rf318): the Heart in the middle with its Works standing over it (the Apex spire, a Siphon, a
 * Foundry), veins creeping out as it feeds, cocoons swelling where its victims fell, and the Hive Lord pacing by the
 * Heart inside a dashed ward ring, which breaks when the Lord falls. Every part names itself under the mouse.
 */
public final class HiveMap extends Anim {
    private static final int PERIOD = 240;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        BlightArt.backdrop(c, x + 2, y + 2, w - 4, h - 4);
        float t = time(partial), ph = t % PERIOD;
        int ground = y + h - 22, cx = x + w / 2;
        BlightArt.ground(c, x + 2, x + w - 2, ground, y + h - 2);
        // Veins reach further as it feeds, then the loop starts over.
        int reach = 30 + (int) (Math.min(1, ph / 160.0) * (w / 2 - 50));
        BlightArt.vein(c, cx - 12, cx - 12 - reach, ground + 1, t);
        BlightArt.vein(c, cx + 12, cx + 12 + reach, ground + 1, t);
        c.tip(cx - 12 - reach, ground - 2, reach, 6, "guide.relicforge.ui.hive.veins");
        c.tip(cx + 12, ground - 2, reach, 6, "guide.relicforge.ui.hive.veins");

        // The Apex over the Heart.
        int apexH = 54 + (int) (Math.sin(t * 0.03) * 2);
        for (int i = 0; i < apexH; i++) {
            int half = Math.max(1, 6 - i / 10);
            c.fill(cx - half, ground - 12 - i, cx + half, ground - 11 - i, i % 9 == 0 ? BlightArt.SHEEN : BlightArt.CHITIN);
        }
        c.fill(cx - 1, ground - 12 - apexH, cx + 1, ground - 6 - apexH, BlightArt.TEAL);
        c.tip(cx - 6, ground - 12 - apexH, 12, apexH, "guide.relicforge.ui.hive.apex");
        BlightArt.heart(c, cx, ground, t);
        c.tip(cx - 10, ground - 12, 20, 12, "guide.relicforge.ui.hive.heart");

        // A Siphon (a pump that nods) and a Foundry (a hall that prints creatures).
        int sx = cx - 58, nod = (int) (Math.sin(t * 0.12) * 4);
        c.fill(sx - 2, ground - 22, sx + 2, ground, BlightArt.CHITIN);
        c.fill(sx - 12, ground - 24 + nod, sx + 12, ground - 21 - nod, BlightArt.SHEEN);
        c.fill(sx + 10, ground - 22 - nod, sx + 13, ground - 12 - nod, BlightArt.CHITIN);
        c.tip(sx - 12, ground - 28, 26, 28, "guide.relicforge.ui.hive.siphon");
        int fx = cx + 40;
        c.fill(fx, ground - 20, fx + 30, ground, BlightArt.CHITIN);
        c.fill(fx + 2, ground - 22, fx + 28, ground - 20, BlightArt.SHEEN);
        c.fill(fx + 11, ground - 12, fx + 19, ground, 0xFF0A060C);
        float print = (t % 80) / 80f;
        if (print > 0.6f) BlightArt.creature(c, fx + 15 + (int) ((print - 0.6f) * 60), ground, 1, 1, t);
        else c.fill(fx + 12, ground - 6, fx + 18, ground - 5, Draw.alpha(BlightArt.TEAL, print / 0.6));
        c.tip(fx, ground - 22, 30, 22, "guide.relicforge.ui.hive.foundry");

        // Cocoons where victims fell.
        for (int i = 0; i < 2; i++) {
            int kx = i == 0 ? x + 24 : x + w - 26;
            BlightArt.cocoon(c, kx, ground, ((t + i * 60) % 120) / 120.0);
            c.tip(kx - 5, ground - 14, 10, 14, "guide.relicforge.ui.hive.cocoon");
        }

        // The Hive Lord pacing by the Heart; while it lives the Heart is warded.
        boolean lordDown = ph > 180;
        int lx = cx - 26 + (int) (Math.sin(t * 0.05) * 6);
        if (!lordDown) {
            Draw.dashedRing(c, cx, ground - 6, 18, 10, BlightArt.TEAL, t * 0.4f);
            BlightArt.creature(c, lx, ground, 1, Math.cos(t * 0.05) > 0 ? 1 : -1, t);
            c.fill(lx - 4, ground - 21, lx + 4, ground - 19, 0xFFB76BFF);
            c.tip(lx - 10, ground - 22, 20, 22, "guide.relicforge.ui.hive.lord");
            BlightArt.tag(c, "guide.relicforge.ui.hive.warded", cx, y + 4, BlightArt.TEAL, null);
        } else {
            BlightArt.tag(c, "guide.relicforge.ui.hive.open", cx, y + 4, Draw.GOOD, null);
        }
        c.text("guide.relicforge.ui.hive.heart.short", cx - c.width("guide.relicforge.ui.hive.heart.short") / 2, ground + 6, Draw.TEXT);
    }
}
