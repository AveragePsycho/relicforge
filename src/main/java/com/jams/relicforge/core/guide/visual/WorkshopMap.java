package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * The workshop from above: the Hearth in the middle, the five stations round it inside the six-block
 * ring, and the glowing workpiece carried from the Hearth to each station in turn.
 */
public final class WorkshopMap extends Anim {
    static final String[] STATIONS = {"bellows_furnace", "forge_anvil", "resonance_altar", "inscription_table", "quench_trough"};
    static final String[] STEPS = {"heat", "shape", "align", "inscribe", "quench"};
    private static final int HOLD = 34, MOVE = 16, LEG = HOLD + MOVE;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int cx = x + 76, cy = y + 60;
        double rx = 62, ry = 42;
        Draw.dashedRing(c, cx, cy, rx + 8, ry + 8, 0x90E89A3C, t * 0.1f);
        c.text("guide.relicforge.ui.six_blocks", cx + (int) rx - 22, cy + (int) ry + 4, Draw.EMBER);
        double[][] at = new double[6][];
        at[0] = new double[]{cx, cy};
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI / 2 + i * Math.PI * 2 / 5;
            at[i + 1] = new double[]{cx + Math.cos(a) * rx, cy + Math.sin(a) * ry};
        }
        // Which leg of the round the work is on: 0 at the Hearth, 1..5 at the stations.
        int round = LEG * 6;
        float r = t % round;
        int leg = (int) (r / LEG);
        float into = r - leg * LEG;
        int stop = leg; // the place it's resting at (or leaving)
        // Faint path.
        for (int i = 0; i < 5; i++) Draw.line(c, at[i][0], at[i][1], at[i + 1][0], at[i + 1][1], 0x40E89A3C, 1);
        // Blocks.
        Draw.disc(c, cx, cy + 2, 13, Draw.alpha(0xFFB76BFF, 0.18 + (stop == 0 ? 0.2 : 0)));
        c.icon(Icon.block("relic_forge", "").note("guide.relicforge.ui.step.begin"), cx - 12, cy - 12, 1.5f);
        for (int i = 0; i < 5; i++) {
            int bx = (int) at[i + 1][0], by = (int) at[i + 1][1];
            boolean here = stop == i + 1 && into < HOLD;
            if (here) Draw.disc(c, bx, by, 13, Draw.alpha(Draw.EMBER, 0.3 + 0.15 * Math.sin(t * 0.5)));
            c.icon(Icon.block(STATIONS[i], "").note("guide.relicforge.ui.step." + STEPS[i]), bx - 10, by - 10, 1.25f);
            c.fill(bx + 6, by - 13, bx + 14, by - 5, here ? Draw.EMBER : Draw.FRAME);
            c.text("=" + (i + 1), bx + 8, by - 13, here ? 0xFF2A1A0A : Draw.TEXT);
        }
        // The workpiece: resting, then carried to the next stop.
        double wx, wy;
        if (into < HOLD || leg == 5) {
            wx = at[stop][0];
            wy = at[stop][1];
        } else {
            double f = (into - HOLD) / MOVE, e = f * f * (3 - 2 * f);
            wx = at[stop][0] + (at[stop + 1][0] - at[stop][0]) * e;
            wy = at[stop][1] + (at[stop + 1][1] - at[stop][1]) * e;
        }
        double heat = stop == 0 ? 0.45 : Math.max(0.3, 0.95 - (stop - 1) * 0.15);
        Draw.disc(c, wx, wy + 8, 6, Draw.alpha(Draw.heat(heat), 0.35));
        Draw.player(c, (int) wx - 9, (int) wy + 14, 16);
        c.icon(Icon.workpiece(heat), (int) wx - 4, (int) wy - 2, 0.75f);
        // The step under way, on the right.
        int lx = x + 160, ly = y + 16;
        for (int i = 0; i <= 5; i++) {
            boolean now = i == stop;
            String key = i == 0 ? "guide.relicforge.ui.step.begin" : "guide.relicforge.ui.step." + STEPS[i - 1];
            int col = now ? Draw.EMBER : i < stop ? Draw.MUTED : 0xFF5B4A7A;
            if (now) c.fill(lx - 4, ly + i * 15 - 3, lx - 2, ly + i * 15 + 10, Draw.EMBER);
            c.text(i == 0 ? "=•" : "=" + i, lx, ly + i * 15, col);
            c.text(key, lx + 10, ly + i * 15, now ? Draw.TEXT : col);
        }
    }
}
