package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * Cheating death (rf226, core.compose.MendRules), two panels on one clock. Undying: a ward goes up, a blow that
 * should kill lands, and the hearts stop at a third with a golden flash instead. Revive: a player falls, souls rise
 * over the spot, a friend's power lands there in time and they stand up with half their health.
 */
public final class ReviveDemo extends Anim {
    private static final int ROUND = 120, FOE = 0xFF6A5A70, WARD = 0xFFFFD24A, SOUL = 0xFF9FF0F0, HEART = 0xFFE0524D;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), k = (t % ROUND) / ROUND;
        int pw = (w - 6) / 2;
        String[] ids = {"undying", "revive"};
        for (int i = 0; i < 2; i++) {
            int px = x + 2 + i * (pw + 2);
            c.fill(px, y + 2, px + pw, y + h - 2, 0x18FFFFFF);
            c.fill(px, y + 2, px + pw, y + 3, 0x40F2C14E);
            Draw.centred(c, "guide.relicforge.ui.death." + ids[i], px + pw / 2, y + 6, Draw.EMBER);
            int ground = y + h - 22;
            c.fill(px + 4, ground, px + pw - 4, ground + 1, Draw.FRAME);
            if (i == 0) undying(c, px, pw, ground, k, t);
            else revive(c, px, pw, ground, k, t);
            c.tip(px, y + 2, pw, h - 4, "guide.relicforge.ui.death." + ids[i] + ".tip");
        }
    }

    /** The ward shimmers; the killing blow lands; the hearts hold at a third and a golden burst goes up. */
    private static void undying(Canvas c, int px, int pw, int ground, float k, float t) {
        int me = px + pw / 2 - 14, foe = px + pw / 2 + 22;
        boolean warded = k > 0.08f && k < 0.5f, struck = k >= 0.5f && k < 0.58f;
        Draw.player(c, me, ground, 24);
        if (warded) Draw.dashedRing(c, me, ground - 12, 12, 14, Draw.alpha(WARD, 0.8), t * 0.5f);
        // The foe swings: a big blow.
        int swing = k > 0.42f && k < 0.58f ? -6 : 0;
        c.fill(foe - 5 + swing, ground - 16, foe + 5 + swing, ground - 4, FOE);
        c.fill(foe - 4 + swing, ground - 22, foe + 4 + swing, ground - 16, 0xFF8A7A90);
        c.fill(foe - 3 + swing, ground - 4, foe - 1 + swing, ground, 0xFF5A4A60);
        c.fill(foe + 1 + swing, ground - 4, foe + 3 + swing, ground, 0xFF5A4A60);
        if (struck) c.fill(me - 5, ground - 26, me + 5, ground - 22, Draw.BAD);
        // Ten hearts' worth as a bar: full, then the blow that should empty it stops at a third.
        double health = k < 0.5f ? 1 : k < 0.55f ? 1 - (k - 0.5) / 0.05 * 0.7 : Math.min(1, 0.3 + (k - 0.75) * 0.5 * (k > 0.75f ? 1 : 0));
        Draw.bar(c, px + 10, ground + 5, pw - 20, 4, health, HEART);
        if (k >= 0.55f && k < 0.8f) {
            double f = (k - 0.55) / 0.25;
            for (int j = 0; j < 8; j++) {
                double a = j * Math.PI / 4 + f;
                int sx = (int) (me + Math.cos(a) * (6 + f * 14)), sy = (int) (ground - 12 + Math.sin(a) * (6 + f * 14));
                c.fill(sx, sy, sx + 2, sy + 2, Draw.alpha(WARD, 1 - f));
            }
            Draw.pill(c, "guide.relicforge.ui.death.held", px + pw / 2, ground - 50, WARD);
        }
    }

    /** A player lies where they fell, souls rising; a friend's power lands on the spot and they get up. */
    private static void revive(Canvas c, int px, int pw, int ground, float k, float t) {
        int spot = px + pw / 2 + 16, friend = px + 14;
        boolean up = k >= 0.62f;
        Draw.player(c, friend, ground, 24);
        if (!up) {
            // Fallen: lying flat.
            c.fill(spot - 12, ground - 4, spot - 8, ground, 0xFFC69680);
            c.fill(spot - 8, ground - 4, spot, ground, 0xFF3FA9B5);
            c.fill(spot, ground - 4, spot + 8, ground, 0xFF3A3A8A);
            for (int j = 0; j < 3; j++) {
                double rise = ((t * 0.6 + j * 13) % 30) / 30.0;
                int sx = spot - 6 + j * 6 + (int) (Math.sin(t * 0.2 + j) * 2), sy = (int) (ground - 8 - rise * 30);
                c.fill(sx, sy, sx + 2, sy + 3, Draw.alpha(SOUL, 1 - rise));
            }
            // The window: a minute to reach them.
            int left = 60 - (int) (k / 0.62f * 18);
            Draw.centred(c, "=" + Draw.clock(left), spot, ground + 4, Draw.WARN);
        } else {
            // Standing again, with a few souls settling back into them.
            double f = Math.min(1, (k - 0.62) / 0.12);
            Draw.player(c, spot, ground, 24);
            if (f < 1) for (int j = 0; j < 3; j++) c.fill(spot - 4 + j * 4, (int) (ground - 30 + f * 16), spot - 2 + j * 4,
                    (int) (ground - 27 + f * 16), Draw.alpha(SOUL, 1 - f));
            Draw.bar(c, spot - 12, ground + 5, 24, 4, 0.5, HEART);
        }
        // The friend's power flies to the spot and opens a ring there.
        if (k > 0.4f && k < 0.55f) {
            double f = (k - 0.4) / 0.15;
            int bx = (int) (friend + 6 + (spot - friend - 6) * f);
            Draw.disc(c, bx, ground - 14 + f * 10, 2.5, SOUL);
        }
        if (k >= 0.55f && k < 0.75f) {
            double f = (k - 0.55) / 0.2;
            Draw.ring(c, spot, ground - 2, 4 + f * 14, Draw.alpha(SOUL, 1 - f), 1);
        }
        if (up && k < 0.9f) Draw.pill(c, "guide.relicforge.ui.death.risen", px + pw / 2, ground - 50, Draw.GOOD);
    }
}
