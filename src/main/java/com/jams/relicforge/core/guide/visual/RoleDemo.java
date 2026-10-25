package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The three ways a relic is used, side by side on one clock: cast (the key lights, a bolt flies and lands),
 * reactive (the relic answers by itself: when you're struck, when your blow lands, or on its own pulse) and
 * passive (always on: a second jump in mid-air, no key at all).
 */
public final class RoleDemo extends Anim {
    private static final String[] ROLES = {"active", "reactive", "passive"};
    private static final int PERIOD = 80, FOE = 0xFF6A5A70, BOLT = 0xFFFF6A2B, BURST = 0xFF5FD4E0;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), k = (t % PERIOD) / PERIOD;
        int pw = (w - 8) / 3;
        for (int i = 0; i < 3; i++) {
            int px = x + 2 + i * (pw + 2);
            c.fill(px, y + 2, px + pw, y + h - 2, 0x18FFFFFF);
            c.fill(px, y + 2, px + pw, y + 3, 0x40F2C14E);
            Draw.centred(c, "relicforge.role." + ROLES[i], px + pw / 2, y + 6, Draw.EMBER);
            int ground = y + h - 26;
            c.fill(px + 4, ground, px + pw - 4, ground + 1, Draw.FRAME);
            switch (i) {
                case 0 -> cast(c, px, pw, ground, k, t);
                case 1 -> reactive(c, px, pw, ground, k, t);
                default -> passive(c, px, pw, ground, k, t);
            }
            Draw.centred(c, "guide.relicforge.ui.roles." + ROLES[i], px + pw / 2, y + h - 18, Draw.MUTED);
            c.tip(px, y + 2, pw, h - 4, "guide.relicforge.ui.roles." + ROLES[i] + ".tip");
        }
    }

    /** The key lights, the bolt flies, the target flinches. */
    private static void cast(Canvas c, int px, int pw, int ground, float k, float t) {
        int me = px + 14, foe = px + pw - 14;
        Draw.player(c, me, ground, 24);
        boolean pressed = k < 0.12f;
        Draw.key(c, "guide.relicforge.ui.key.cast", me - 7, ground - 48, pressed);
        double fly = (k - 0.1) / 0.35;
        boolean hit = fly >= 1 && k < 0.7;
        foe(c, foe, ground, hit);
        if (fly > 0 && fly < 1) {
            int bx = (int) (me + 6 + (foe - me - 10) * fly), by = ground - 14;
            for (int j = 1; j < 5; j++) c.fill(bx - j * 3, by, bx - j * 3 + 2, by + 2, Draw.alpha(BOLT, 0.7 - j * 0.15));
            Draw.disc(c, bx, by + 1, 2.5, BOLT);
        }
        if (hit) for (int j = 0; j < 5; j++) {
            double a = j * 1.3 + t * 0.4, r = 4 + (k - 0.45) * 30;
            c.fill((int) (foe + Math.cos(a) * r), (int) (ground - 12 + Math.sin(a) * r), (int) (foe + Math.cos(a) * r) + 2,
                    (int) (ground - 12 + Math.sin(a) * r) + 2, Draw.alpha(BOLT, 1 - (k - 0.45) * 3));
        }
    }

    /**
     * The reactive panel takes turns with three triggers (rf253): a creature walks in and strikes, and the relic
     * answers with a burst that throws it back; you strike it yourself and your blow sets the relic off; or it
     * pulses by itself every few seconds while a foe is about.
     */
    private static void reactive(Canvas c, int px, int pw, int ground, float k, float t) {
        switch ((int) (t / PERIOD) % 3) {
            case 1 -> onHit(c, px, pw, ground, k);
            case 2 -> pulsing(c, px, pw, ground, k);
            default -> struck(c, px, pw, ground, k);
        }
    }

    private static void struck(Canvas c, int px, int pw, int ground, float k) {
        int me = px + pw / 2 - 8;
        double approach = Math.min(1, k / 0.35);
        double thrown = k > 0.45 ? Math.min(1, (k - 0.45) / 0.15) : 0;
        int start = px + pw - 10, end = me + 11;
        int foe = (int) (start + (end - start) * approach + thrown * 22);
        boolean struck = k > 0.35 && k < 0.45;
        Draw.player(c, me, ground, 24);
        if (struck) c.fill(me - 4, ground - 24, me + 4, ground - 22, Draw.BAD);
        foe(c, Math.min(px + pw - 8, foe), ground, thrown > 0 && k < 0.65);
        if (k > 0.4 && k < 0.7) {
            double r = (k - 0.4) / 0.3 * 26;
            Draw.ring(c, me, ground - 12, r, Draw.alpha(BURST, 1 - (k - 0.4) / 0.3), 2);
            Draw.pill(c, "relicforge.trigger.struck", px + pw / 2, ground - 44, BURST);
        }
    }

    /** You swing at the creature; the blow lands and the relic answers it with a flash at the target. */
    private static void onHit(Canvas c, int px, int pw, int ground, float k) {
        int me = px + pw / 2 - 12, foe = me + 16;
        Draw.player(c, me, ground, 24);
        boolean swing = k > 0.3 && k < 0.4;
        // The arm out on the swing.
        if (swing) c.fill(me + 2, ground - 17, me + 9, ground - 15, 0xFFC69680);
        boolean hit = k > 0.38 && k < 0.6;
        foe(c, foe, ground, hit);
        if (k > 0.38 && k < 0.7) {
            double f = (k - 0.38) / 0.32;
            for (int j = 0; j < 6; j++) {
                double a = j * Math.PI / 3 + f * 2;
                int sx = (int) (foe + Math.cos(a) * (3 + f * 12)), sy = (int) (ground - 11 + Math.sin(a) * (3 + f * 12));
                c.fill(sx, sy, sx + 2, sy + 2, Draw.alpha(BURST, 1 - f));
            }
            Draw.pill(c, "relicforge.trigger.opportune", px + pw / 2, ground - 44, BURST);
        }
    }

    /** No key and no blow: a ring goes out from you on its own beat, catching the creature nearby. */
    private static void pulsing(Canvas c, int px, int pw, int ground, float k) {
        int me = px + pw / 2 - 8, foe = me + 22;
        Draw.player(c, me, ground, 24);
        double beat = (k * 2) % 1;
        double r = beat * 26;
        Draw.ring(c, me, ground - 12, r, Draw.alpha(BURST, 1 - beat), 2);
        foe(c, foe, ground, r > 18 && r < 24);
        Draw.pill(c, "relicforge.trigger.pulsing", px + pw / 2, ground - 44, BURST);
    }

    /** Always on: a hop, and a second jump in mid-air with a puff under the feet. */
    private static void passive(Canvas c, int px, int pw, int ground, float k, float t) {
        int me = px + pw / 2;
        // Two arcs: a jump, then a second jump from its top.
        double lift;
        if (k < 0.35) lift = Math.sin(k / 0.35 * Math.PI / 2) * 16;
        else if (k < 0.8) {
            double f = (k - 0.35) / 0.45;
            lift = 16 + Math.sin(f * Math.PI) * 18 - f * 16 * f;
        } else lift = 0;
        int feet = (int) (ground - lift);
        Draw.player(c, me, feet, 24);
        if (k > 0.35 && k < 0.5) {
            double f = (k - 0.35) / 0.15;
            for (int j = -2; j <= 2; j++) c.fill((int) (me + j * (3 + f * 4)), (int) (ground - 16 + f * 3), (int) (me + j * (3 + f * 4)) + 2,
                    (int) (ground - 15 + f * 3), Draw.alpha(Draw.WHITE, 1 - f));
        }
        Draw.pill(c, "guide.relicforge.ui.roles.always", me, ground - 58, Draw.GOOD);
    }

    private static void foe(Canvas c, int ex, int ground, boolean hit) {
        int body = hit ? Draw.lerp(FOE, Draw.BAD, 0.7) : FOE;
        c.fill(ex - 4, ground - 14, ex + 4, ground - 4, body);
        c.fill(ex - 3, ground - 19, ex + 3, ground - 14, 0xFF8A7A90);
        c.fill(ex - 2, ground - 17, ex - 1, ground - 16, Draw.BAD);
        c.fill(ex + 1, ground - 17, ex + 2, ground - 16, Draw.BAD);
        c.fill(ex - 3, ground - 4, ex - 1, ground, 0xFF5A4A60);
        c.fill(ex + 1, ground - 4, ex + 3, ground, 0xFF5A4A60);
    }
}
