package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * More ways to cast one relic (rf236, core.cast.PressRules), four panels on one clock: tap or hold (a tap weakens,
 * a held press fills a meter and bursts), a sneak move (sneak + cast steps behind the target), a kit (three
 * presses in a row, each its own move, the step pips lighting) and aim (the first press marks the ground, the
 * second brings the strike down on the mark).
 */
public final class CastWays extends Anim {
    private static final String[] WAYS = {"press", "sneak", "kit", "aim"};
    private static final int PERIOD = 100, FOE = 0xFF6A5A70, SPARK = 0xFFFF6A2B, SLOW = 0xFF6FB4FF, BOLT = 0xFFFFF3A0;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial), k = (t % PERIOD) / PERIOD;
        int pw = (w - 10) / 4;
        for (int i = 0; i < 4; i++) {
            int px = x + 2 + i * (pw + 2);
            c.fill(px, y + 2, px + pw, y + h - 2, 0x18FFFFFF);
            c.fill(px, y + 2, px + pw, y + 3, 0x40F2C14E);
            Draw.centred(c, "guide.relicforge.ui.ways." + WAYS[i], px + pw / 2, y + 6, Draw.EMBER);
            int ground = y + h - 24;
            c.fill(px + 3, ground, px + pw - 3, ground + 1, Draw.FRAME);
            switch (i) {
                case 0 -> press(c, px, pw, ground, k);
                case 1 -> sneak(c, px, pw, ground, k);
                case 2 -> kit(c, px, pw, ground, k, t);
                default -> aim(c, px, pw, ground, k, t);
            }
            c.tip(px, y + 2, pw, h - 4, "guide.relicforge.ui.ways." + WAYS[i] + ".tip");
        }
    }

    /** A quick tap weakens the foe; then the key is held, a meter fills, and letting go bursts and throws it back. */
    private static void press(Canvas c, int px, int pw, int ground, float k) {
        int me = px + 12, home = px + pw - 12;
        Draw.player(c, me, ground, 24);
        boolean tap = k > 0.05f && k < 0.12f, held = k > 0.35f && k < 0.7f;
        Draw.key(c, "guide.relicforge.ui.key.cast", me - 7, ground - 50, tap || held);
        double hold = held ? (k - 0.35) / 0.35 : k >= 0.7f && k < 0.9f ? 1 : 0;
        // The hold meter under the key.
        if (held || hold > 0) {
            c.fill(me - 7, ground - 34, me + 7, ground - 31, 0xFF14111A);
            c.fill(me - 6, ground - 33, me - 6 + (int) Math.round(12 * hold), ground - 32, hold >= 1 ? Draw.GOOD : Draw.WARN);
        }
        double thrown = k > 0.7f ? Math.min(1, (k - 0.7) / 0.12) : 0;
        int foe = (int) Math.min(px + pw - 6, home + thrown * 6);
        foe(c, foe, ground, k > 0.1f && k < 0.3f ? SLOW : 0);
        if (k > 0.1f && k < 0.2f) Draw.pill(c, "guide.relicforge.ui.ways.tap", px + pw / 2, ground - 64, Draw.TEXT);
        if (k > 0.7f && k < 0.85f) {
            double r = (k - 0.7) / 0.15 * 14;
            Draw.ring(c, me + 6, ground - 12, r, Draw.alpha(SPARK, 1 - (k - 0.7) / 0.15), 2);
        }
        if (held || (k >= 0.7f && k < 0.85f)) Draw.pill(c, "guide.relicforge.ui.ways.hold", px + pw / 2, ground - 64, Draw.TEXT);
    }

    /** Sneak + cast: the caster blinks out and comes down behind the foe. */
    private static void sneak(Canvas c, int px, int pw, int ground, float k) {
        int foe = px + pw / 2 + 2;
        boolean pressed = k > 0.2f && k < 0.32f;
        int sx = Draw.key(c, "guide.relicforge.ui.key.sneak", px + 4, ground - 50, pressed || (k > 0.12f && k < 0.32f));
        Draw.key(c, "guide.relicforge.ui.key.cast", px + 6 + sx, ground - 50, pressed);
        boolean behind = k >= 0.32f && k < 0.9f;
        int me = behind ? foe + 12 : px + 10;
        if (k > 0.3f && k < 0.4f) {
            double f = (k - 0.3) / 0.1;
            for (int j = 0; j < 5; j++) {
                int dx = (int) (px + 10 + (foe + 12 - px - 10) * (j / 4.0));
                c.fill(dx - 1, ground - 14, dx + 1, ground - 12, Draw.alpha(0xFFB57BFF, (1 - f) * 0.8));
            }
        }
        // Crouched while sneaking: shorter.
        Draw.player(c, me, ground, k > 0.12f && k < 0.36f ? 20 : 24);
        foe(c, foe, ground, 0);
    }

    /** Three presses in a row: slow, knock back, launch. The kit's step pips light as each step goes. */
    private static void kit(Canvas c, int px, int pw, int ground, float k, float t) {
        int me = px + 10, home = px + pw - 18;
        Draw.player(c, me, ground, 24);
        int step = k < 0.15f ? 0 : k < 0.35f ? 1 : k < 0.55f ? 2 : k < 0.85f ? 3 : 0;
        boolean pressed = (k > 0.15f && k < 0.2f) || (k > 0.35f && k < 0.4f) || (k > 0.55f && k < 0.6f);
        Draw.key(c, "guide.relicforge.ui.key.cast", me - 7, ground - 50, pressed);
        // The step pips over the panel, like the HUD's.
        for (int s = 0; s < 3; s++) {
            int sx = px + pw / 2 - 10 + s * 8;
            c.fill(sx, ground - 66, sx + 6, ground - 62, s < step ? Draw.EMBER : Draw.FRAME);
        }
        double back = step >= 2 ? Math.min(1, (k - 0.35) / 0.1) * 8 : 0;
        double up = step == 3 ? Math.sin(Math.min(1, (k - 0.55) / 0.3) * Math.PI) * 22 : 0;
        int fx = (int) Math.min(px + pw - 6, home + back);
        foe(c, fx, (int) (ground - up), step == 1 ? SLOW : step == 3 && k < 0.65f ? SPARK : 0);
        if (step == 3 && k < 0.7f) Draw.ring(c, fx, ground - 10, 3 + (k - 0.55) / 0.15 * 10, Draw.alpha(SPARK, 1 - (k - 0.55) / 0.15), 1);
        if (step > 0) Draw.centred(c, "=" + step + " / 3", px + pw / 2, ground + 4, Draw.MUTED);
    }

    /** The first press marks the spot (a ring and a countdown); the second brings the strike down there. */
    private static void aim(Canvas c, int px, int pw, int ground, float k, float t) {
        int me = px + 10, spot = px + pw - 16;
        Draw.player(c, me, ground, 24);
        boolean first = k > 0.1f && k < 0.17f, second = k > 0.6f && k < 0.67f;
        Draw.key(c, "guide.relicforge.ui.key.cast", me - 7, ground - 50, first || second);
        boolean marked = k >= 0.12f && k < 0.66f;
        if (marked) {
            Draw.dashedRing(c, spot, ground - 1, 9, 3, Draw.WARN, t * 0.6f);
            c.fill(spot - 1, ground - 3, spot + 1, ground + 1, Draw.WARN);
            int left = (int) Math.ceil(6 * (1 - (k - 0.12) / 0.9));
            Draw.centred(c, "=" + left + "s", spot, ground + 4, Draw.WARN);
        }
        foe(c, spot, ground, k >= 0.66f && k < 0.8f ? BOLT : 0);
        if (k >= 0.66f && k < 0.76f) {
            // A jagged bolt from the top of the panel down to the mark.
            int top = ground - 70, prev = spot;
            for (int s = 0; s < 7; s++) {
                int nx = spot + ((s * 37) % 7 - 3);
                Draw.line(c, prev, top + s * 10, nx, top + (s + 1) * 10, Draw.alpha(BOLT, 1 - (k - 0.66) / 0.1), 1);
                prev = nx;
            }
        }
    }

    private static void foe(Canvas c, int ex, int ground, int tint) {
        int body = tint == 0 ? FOE : Draw.lerp(FOE, tint, 0.6);
        c.fill(ex - 4, ground - 14, ex + 4, ground - 4, body);
        c.fill(ex - 3, ground - 19, ex + 3, ground - 14, 0xFF8A7A90);
        c.fill(ex - 2, ground - 17, ex - 1, ground - 16, Draw.BAD);
        c.fill(ex + 1, ground - 17, ex + 2, ground - 16, Draw.BAD);
        c.fill(ex - 3, ground - 4, ex - 1, ground, 0xFF5A4A60);
        c.fill(ex + 1, ground - 4, ex + 3, ground, 0xFF5A4A60);
    }
}
