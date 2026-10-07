package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * The alchemy lab from above, laid out like the forge's {@link WorkshopMap} (rf116): the Athanor in the middle,
 * the four stations and the forge's Resonance Altar round it inside the six-block ring, and the brew vessel carried
 * from the Athanor to each in turn, its brew taking colour as it goes. At the Sealing Bench it comes out as flasks.
 */
public final class LabMap extends Anim {
    static final String[] STATIONS = {"mortar", "crucible", "resonance_altar", "alembic", "sealing_bench"};
    static final String[] STEPS = {"grind", "steep", "resonate", "distil", "seal"};
    private static final int HOLD = 34, MOVE = 16, LEG = HOLD + MOVE;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int cx = x + 76, cy = y + 60;
        double rx = 62, ry = 42;
        Draw.dashedRing(c, cx, cy, rx + 8, ry + 8, 0x905FD0C0, t * 0.1f);
        c.text("guide.relicforge.ui.six_blocks", cx + (int) rx - 22, cy + (int) ry + 4, 0xFF5FD0C0);
        double[][] at = new double[6][];
        at[0] = new double[]{cx, cy};
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI / 2 + i * Math.PI * 2 / 5;
            at[i + 1] = new double[]{cx + Math.cos(a) * rx, cy + Math.sin(a) * ry};
        }
        // Which leg of the round the brew is on: 0 at the Athanor, 1..5 at the stations.
        int round = LEG * 6;
        float r = t % round;
        int leg = (int) (r / LEG);
        float into = r - leg * LEG;
        int stop = leg;
        for (int i = 0; i < 5; i++) Draw.line(c, at[i][0], at[i][1], at[i + 1][0], at[i + 1][1], 0x405FD0C0, 1);
        // Blocks; the altar is only for brews of two or more elements, so it's drawn fainter.
        Draw.disc(c, cx, cy + 2, 13, Draw.alpha(0xFF5FD0C0, 0.18 + (stop == 0 ? 0.2 : 0)));
        c.icon(Icon.block("athanor", "").note("guide.relicforge.ui.alchemy.does.begin"), cx - 12, cy - 12, 1.5f);
        for (int i = 0; i < 5; i++) {
            int bx = (int) at[i + 1][0], by = (int) at[i + 1][1];
            boolean here = stop == i + 1 && into < HOLD;
            if (here) Draw.disc(c, bx, by, 13, Draw.alpha(Draw.EMBER, 0.3 + 0.15 * Math.sin(t * 0.5)));
            c.icon(Icon.block(STATIONS[i], "").note("guide.relicforge.ui.alchemy.does." + STEPS[i]), bx - 10, by - 10, 1.25f);
            c.fill(bx + 6, by - 13, bx + 14, by - 5, here ? Draw.EMBER : Draw.FRAME);
            c.text("=" + (i + 1), bx + 8, by - 13, here ? 0xFF2A1A0A : Draw.TEXT);
        }
        // The vessel: resting, then carried to the next stop.
        double wx, wy;
        if (into < HOLD || leg == 5) {
            wx = at[stop][0];
            wy = at[stop][1];
        } else {
            double f = (into - HOLD) / MOVE, e = f * f * (3 - 2 * f);
            wx = at[stop][0] + (at[stop + 1][0] - at[stop][0]) * e;
            wy = at[stop][1] + (at[stop + 1][1] - at[stop][1]) * e;
        }
        int brew = stop == 0 ? 0xFF6A8FB8 : Draw.lerp(0xFF6A8FB8, AlchemyArt.LIGHTNING, Math.min(1, stop / 4.0));
        Draw.disc(c, wx, wy + 8, 6, Draw.alpha(brew, 0.4));
        Draw.player(c, (int) wx - 9, (int) wy + 14, 16);
        if (leg == 5 && into > 10) {
            // Sealed: out come the flasks.
            float k = Math.min(1, (into - 10) / 10f);
            for (int f = 0; f < 3; f++) c.icon(Icon.brew(AlchemyArt.SAMPLE_QUICK, false), (int) wx - 14 + f * 9, (int) wy - 4 - (int) (k * 6), 0.6f);
        } else {
            c.icon(Icon.of("brew_vessel"), (int) wx - 4, (int) wy - 2, 0.75f);
        }
        // The step under way, on the right.
        int lx = x + 160, ly = y + 16;
        for (int i = 0; i <= 5; i++) {
            boolean now = i == stop;
            String key = "guide.relicforge.ui.alchemy.step." + (i == 0 ? "begin" : STEPS[i - 1]);
            int col = now ? Draw.EMBER : i < stop ? Draw.MUTED : 0xFF5B4A7A;
            if (now) c.fill(lx - 4, ly + i * 15 - 3, lx - 2, ly + i * 15 + 10, Draw.EMBER);
            c.text(i == 0 ? "=•" : "=" + i, lx, ly + i * 15, col);
            c.text(key, lx + 10, ly + i * 15, now ? Draw.TEXT : col);
        }
    }
}
