package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.party.CrewRules;

/**
 * Downed in a Crew (rf558, party.CrewDowned): a killing blow drops a player to a crawl with the bleed-out clock running;
 * a mate walks up, holds use on them (the pick-up ring fills) and they stand at a third of their health. The numbers are
 * {@link CrewRules}'.
 */
public final class DownedDemo extends Anim {
    private static final int ROUND = 200, FOE = 0xFF6A5A70, HEART = 0xFFE0524D, MATE_SHIRT = 0xFF6BAE4A;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float k = cycle(partial, ROUND), t = time(partial);
        c.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0x18FFFFFF);
        c.fill(x + 2, y + 2, x + w - 2, y + 3, 0x40F2C14E);
        Draw.centred(c, "guide.relicforge.ui.downed.title", x + w / 2, y + 6, Draw.EMBER);
        int ground = y + h - 26, me = x + w / 2 + 10, foe = me + 40;
        c.fill(x + 8, ground, x + w - 8, ground + 1, Draw.FRAME);

        boolean down = k >= 0.14f && k < 0.72f, up = k >= 0.72f;
        // The blow that should have killed.
        if (k < 0.2f) {
            int swing = k > 0.08f && k < 0.16f ? -6 : 0;
            c.fill(foe - 5 + swing, ground - 16, foe + 5 + swing, ground - 4, FOE);
            c.fill(foe - 4 + swing, ground - 22, foe + 4 + swing, ground - 16, 0xFF8A7A90);
            c.fill(foe - 3 + swing, ground - 4, foe - 1 + swing, ground, 0xFF5A4A60);
            c.fill(foe + 1 + swing, ground - 4, foe + 3 + swing, ground, 0xFF5A4A60);
        }
        if (down) {
            // Crawling: flat on the ground, dragging forward a little.
            int crawl = (int) (Math.sin(t * 0.15) * 1.5);
            c.fill(me - 12 + crawl, ground - 4, me - 8 + crawl, ground, 0xFFC69680);
            c.fill(me - 8 + crawl, ground - 4, me + crawl, ground, 0xFF3FA9B5);
            c.fill(me + crawl, ground - 4, me + 8 + crawl, ground, 0xFF3A3A8A);
            if (((int) t / 6) % 2 == 0) c.fill(me - 2, ground + 1, me + 1, ground + 2, Draw.alpha(HEART, 0.8));
            // The bleed-out clock, running down until the pick-up starts.
            float held = Math.min(k, 0.44f);
            int left = CrewRules.DOWNED_TICKS / 20 - (int) ((held - 0.14f) / 0.58f * 12);
            Draw.centred(c, "=" + Draw.clock(left), me, ground - 18, k < 0.44f ? Draw.BAD : Draw.MUTED);
            Draw.bar(c, me - 16, ground + 5, 32, 3, 1 - (held - 0.14f) / 0.58f * 0.6f, Draw.BAD);
        } else {
            Draw.player(c, me, ground, 24);
            double health = up ? 0.3 : 1;
            Draw.bar(c, me - 16, ground + 5, 32, 3, health, HEART);
        }

        // The mate comes over and holds use.
        int mate = (int) (x + 18 + Math.min(1, Math.max(0, (k - 0.2f) / 0.2f)) * (me - 26 - x - 18));
        mateFigure(c, mate, ground);
        if (k >= 0.44f && k < 0.72f) {
            double f = (k - 0.44) / 0.28;
            Draw.mouse(c, mate - 22, ground - 44, ((int) t / 4) % 2 == 0);
            // The pick-up ring at the crosshair, filling over the hold.
            int cx = me, cy = ground - 30;
            for (int i = 0; i < 24; i++) {
                double a = -Math.PI / 2 + i / 24.0 * Math.PI * 2;
                int col = i / 24.0 <= f ? Draw.GOOD : 0x60FFFFFF;
                int px = (int) Math.round(cx + Math.cos(a) * 8), py = (int) Math.round(cy + Math.sin(a) * 8);
                c.fill(px, py, px + 2, py + 2, col);
            }
            Draw.centred(c, "guide.relicforge.ui.downed.hold", cx, ground - 50, Draw.TEXT, CrewRules.REVIVE_TICKS / 20);
        }
        if (up && k < 0.92f) Draw.pill(c, "guide.relicforge.ui.downed.up", x + w / 2, y + 22, Draw.GOOD);
        if (down && k < 0.3f) Draw.pill(c, "guide.relicforge.ui.downed.down", x + w / 2, y + 22, Draw.BAD);
        c.tip(x + 2, y + 2, w - 4, h - 4, "guide.relicforge.ui.downed.tip", (int) CrewRules.DOWNED_RANGE);
    }

    /** A Crew-mate: a player figure in green. */
    private static void mateFigure(Canvas c, int x, int ground) {
        Draw.player(c, x, ground, 24);
        c.fill(x - 3, ground - 18, x + 3, ground - 9, MATE_SHIRT);
    }
}
