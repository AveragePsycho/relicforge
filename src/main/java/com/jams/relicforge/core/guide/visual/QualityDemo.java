package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.workshop.Grading;

/**
 * How stage scores become a quality: five forgings in turn, each stage's score filling, then the
 * marker sliding along the quality scale to the weighted average, graded as {@link Grading} does.
 */
public final class QualityDemo extends Anim {
    private static final String[] STAGES = {"heat", "shape", "align", "inscribe", "quench"};
    private static final double[] WEIGHT = {1, 1, 1, 0.8, 1.2};
    private static final double[][] RUNS = {
            {0.62, 0.71, 0.55, 0.66, 0.70}, {0.88, 0.83, 0.79, 0.90, 0.81}, {0.97, 0.95, 0.94, 0.92, 0.96}, {0.40, 0.35, 0.52, 0.30, 0.41}};
    private static final double[] STEPS = {0, Grading.PLAIN, Grading.FINE, Grading.MASTERWORK, Grading.PERFECT, 1};
    private static final int[] COLOURS = {0xFF8A4A4A, 0xFF8E84A3, 0xFF6BE08A, 0xFF5FD4E0, 0xFFF2C14E};
    private static final int ROUND = 130;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int run = (int) (t / ROUND) % RUNS.length;
        float into = t % ROUND;
        double[] s = RUNS[run];
        double sum = 0, wt = 0;
        int bx = x + 70, bw = w - 80;
        for (int i = 0; i < 5; i++) {
            double fillT = Math.max(0, Math.min(1, (into - i * 8) / 14.0));
            int ry = y + 6 + i * 13;
            c.text("guide.relicforge.ui.step." + STAGES[i], x + 6, ry, Draw.MUTED);
            Draw.bar(c, bx, ry + 2, bw, 5, s[i] * fillT, Draw.lerp(Draw.BAD, Draw.GOOD, s[i]));
            sum += WEIGHT[i] * s[i];
            wt += WEIGHT[i];
        }
        double score = sum / wt;
        // The scale.
        int sx = x + 6, sw = w - 12, sy = y + 78;
        for (int q = 0; q < 5; q++) {
            int a = sx + (int) (STEPS[q] * sw), b = sx + (int) (STEPS[q + 1] * sw);
            c.fill(a, sy, b - 1, sy + 8, Draw.alpha(COLOURS[q], 0.55));
        }
        float slide = Math.max(0, Math.min(1, (into - 60) / 20f));
        double shown = score * (slide * slide * (3 - 2 * slide));
        int mx = sx + (int) (shown * sw);
        c.fill(mx - 1, sy - 4, mx + 2, sy + 12, Draw.WHITE);
        Quality q = Grading.quality(score);
        for (int k = 0; k < 5; k++) {
            int a = sx + (int) (STEPS[k] * sw), b = sx + (int) (STEPS[k + 1] * sw);
            String key = "artifact.relicforge.quality." + Quality.values()[k].name().toLowerCase(java.util.Locale.ROOT);
            boolean is = slide >= 1 && Quality.values()[k] == q;
            int kw = c.width(key);
            if (kw <= b - a + 8 || is) c.text(key, Math.max(sx, Math.min(sx + sw - kw, (a + b) / 2 - kw / 2)), sy + 14, is ? COLOURS[k] : Draw.MUTED);
        }
        if (slide >= 1) {
            String key = "artifact.relicforge.quality." + q.name().toLowerCase(java.util.Locale.ROOT);
            Draw.pill(c, key, x + w / 2, y + h - 12, COLOURS[q.ordinal()]);
            if (q == Quality.PERFECT) {
                int pw = c.width(key);
                c.text("guide.relicforge.ui.plus_rank", x + w / 2 + pw / 2 + 8, y + h - 12, Draw.rank(3));
                Draw.sparkle(c, x + w / 2 - pw / 2 - 8, y + h - 8, 3, Draw.STAMINA);
            }
        }
    }
}
