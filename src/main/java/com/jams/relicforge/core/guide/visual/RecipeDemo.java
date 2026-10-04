package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

import java.util.List;

/**
 * What goes in and what comes out, worked through examples: the inputs drop into the Hearth's
 * slots one by one, the arrow fills, and the result appears with a label under it. Each example
 * holds a moment, then the next plays. An optional strip of small icons along the bottom (say,
 * every material) can be hovered for names.
 */
public final class RecipeDemo extends Anim {
    /**
     * One example.
     *
     * @param via   what it's made at (drawn over the arrow), or null
     * @param label the lang key under the result, or empty
     * @param args  the label's arguments
     */
    public record Step(List<Icon> inputs, Icon via, Icon output, String label, Object... args) {}

    private static final int EACH = 100;
    private final List<Step> steps;
    private List<Icon> strip = List.of();
    private String stripLabel = "";

    public RecipeDemo(List<Step> steps) {
        this.steps = List.copyOf(steps);
    }

    public static Step step(Icon via, Icon output, String label, List<Icon> inputs, Object... args) {
        return new Step(inputs, via, output, label, args);
    }

    /** Adds a row of small icons along the bottom, under a label. */
    public RecipeDemo strip(String label, List<Icon> icons) {
        this.strip = List.copyOf(icons);
        this.stripLabel = label;
        return this;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int i = (int) (t / EACH) % steps.size();
        float into = t % EACH;
        Step s = steps.get(i);
        int n = s.inputs().size();
        int top = strip.isEmpty() ? y + 34 : y + 20;
        // Inputs, in slots, in up to two rows of four.
        int cols = Math.min(4, n), rows = (n + 3) / 4;
        int ix = x + 12, iy = top + (rows == 1 ? 9 : 0);
        for (int k = 0; k < n; k++) {
            int sx = ix + (k % 4) * 20, sy = iy + (k / 4) * 20;
            Draw.socket(c, sx, sy, 18, 0xFF3A3150);
            float appear = into - k * 6;
            if (appear < 0) continue;
            int drop = (int) Math.max(0, 6 - appear);
            c.icon(s.inputs().get(k), sx + 1, sy + 1 - drop, 1);
        }
        boolean done = into > n * 6 + 14;
        int ax = ix + cols * 20 + 8, ay = top + 18;
        if (s.via() != null) c.icon(s.via(), ax + 8, ay - 22, 1);
        Draw.arrow(c, ax, ay, 32, done ? Draw.EMBER : Draw.FRAME, t);
        // The result, big.
        int ox = ax + 42, oy = ay - 16;
        Draw.socket(c, ox, oy, 32, done ? Draw.EMBER : 0xFF3A3150);
        if (done) {
            float pop = Math.min(1, (into - n * 6 - 14) / 5f);
            float sc = 1.6f + 0.4f * (1 - pop);
            int size = Math.round(16 * sc);
            c.icon(s.output(), ox + 16 - size / 2, oy + 16 - size / 2, sc);
            if (pop < 1) Draw.sparkle(c, ox + 30, oy + 2, 3, Draw.WHITE);
            if (!s.label().isEmpty()) {
                int lw = c.width(s.label(), s.args());
                int lx = Math.min(x + w - 4 - lw, Math.max(x + 4, ox + 16 - lw / 2));
                c.text(s.label(), lx, oy + 38, Draw.TEXT, s.args());
            }
        }
        // Example dots.
        if (steps.size() > 1) {
            int dx = x + w - 6 - steps.size() * 7;
            for (int k = 0; k < steps.size(); k++) c.fill(dx + k * 7, y + 4, dx + k * 7 + 4, y + 7, k == i ? Draw.EMBER : Draw.FRAME);
        }
        if (!strip.isEmpty()) {
            int sy = y + h - 14;
            c.text(stripLabel, x + 4, sy - 11, Draw.MUTED);
            int per = Math.min(strip.size(), (w - 8) / 13);
            for (int k = 0; k < per; k++) c.icon(strip.get(k), x + 4 + k * 13, sy, 0.75f);
        }
    }
}
