package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

/**
 * The alchemy lab from above (rf114): the Athanor in the middle, its four stations around it within six blocks,
 * and the brew vessel carried round them in order: Mortar, Crucible, the forge's Resonance Altar (for a brew of
 * two or more elements), Alembic, Sealing Bench. Then the flasks come out.
 */
public final class LabMap extends Anim {
    /** Athanor, then each stop in order; the last is where the flasks come out. */
    private static final String[] STOPS = {"athanor", "mortar", "crucible", "resonance_altar", "alembic", "sealing_bench", ""};
    private static final String[] STAGES = {"", "grind", "steep", "resonance", "distil", "seal", ""};
    private static final int[][] AT = {{124, 46}, {40, 14}, {208, 14}, {208, 54}, {208, 94}, {40, 94}, {124, 98}};
    private static final int LEG = 26, STAY = 30, OUT = 30;
    private static final int ROUND = (STOPS.length - 1) * (LEG + STAY) + OUT;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % ROUND;
        // Six blocks from the Athanor.
        Draw.dashedRing(c, x + 124, y + 56, 104, 50, 0x60E8D25A, time(partial) * 0.04f);
        AlchemyArt.small(c, "guide.relicforge.ui.alchemy.within", x + 124, y + 2, 0.6f, Draw.WARN);
        int leg = (int) (t / (LEG + STAY));
        float into = t - leg * (LEG + STAY);
        // The path so far.
        for (int i = 0; i + 1 < STOPS.length; i++) {
            int[] a = AT[i], b = AT[i + 1];
            boolean walked = i < leg || (i == leg && into >= LEG);
            Draw.line(c, x + a[0], y + a[1] + 8, x + b[0], y + b[1] + 8, walked ? 0x90E89A3C : 0x403A3150, 1);
        }
        int working = into >= LEG ? leg + 1 : -1;
        for (int i = 0; i + 1 < STOPS.length; i++) {
            int[] p = AT[i];
            int size = i == 0 ? 24 : 20;
            if (i == working) Draw.ring(c, x + p[0], y + p[1] + 8, 13, Draw.alpha(Draw.EMBER, 0.6 + 0.4 * Math.sin(t * 0.3)), 1);
            c.icon(Icon.block(STOPS[i], "crude"), x + p[0] - size / 2, y + p[1] + 8 - size / 2, size / 16f);
            AlchemyArt.small(c, "block.relicforge." + STOPS[i], x + p[0], y + p[1] + 8 + size / 2 + 1, 0.55f, i == working ? Draw.WHITE : Draw.TEXT);
            if (i > 0) c.scaled("=" + i, x + p[0] - 15, y + p[1] - 1, 0.6f, Draw.EMBER);
        }
        AlchemyArt.small(c, "guide.relicforge.ui.alchemy.two_elements", x + AT[3][0], y + AT[3][1] + 8 + 19, 0.5f, Draw.MUTED);
        // The vessel, carried from stop to stop; it works at each for a moment.
        boolean out = leg > STOPS.length - 2 || leg == STOPS.length - 2 && into >= LEG;
        if (out) into = leg > STOPS.length - 2 ? into + STAY : into - LEG;
        if (!out) {
            int[] a = AT[leg], b = AT[leg + 1];
            float k = Math.min(1, into / LEG);
            k = k * k * (3 - 2 * k);
            int vx = Math.round(a[0] + (b[0] - a[0]) * k), vy = Math.round(a[1] + (b[1] - a[1]) * k) + 8;
            if (into >= LEG) {
                vx = b[0] + (b[0] > 124 ? -18 : 18);
                vy = b[1] + 8;
                float work = (into - LEG) / STAY;
                Draw.bar(c, x + vx - 10, y + vy - 17, 20, 2, work, Draw.EMBER);
                Draw.pill(c, "guide.relicforge.ui.alchemy.stage." + STAGES[leg + 1], x + (vx < 124 ? vx + 34 : vx - 34), y + vy - 4, Draw.EMBER);
            }
            c.icon(Icon.of("brew_vessel"), x + vx - 7, y + vy - 7 - 6, 0.85f);
        } else {
            // Out come the flasks.
            float k = Math.min(1, into / 10f);
            for (int f = 0; f < 3; f++) {
                int fx = x + 124 - 26 + f * 18, fy = y + 98 + 8 - 8 - (int) (k * 6);
                c.icon(Icon.brew(AlchemyArt.SAMPLE_MANA, false), fx, fy - 8, 1);
            }
            if (into < 14) Draw.sparkle(c, x + 150, y + 90, 4, Draw.WHITE);
        }
    }
}
