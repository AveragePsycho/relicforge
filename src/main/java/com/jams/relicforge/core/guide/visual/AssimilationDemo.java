package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.XpRules;

/**
 * Variant Assimilation, your level: what earns it (a row each, with what it's worth), lighting one at a time as
 * its reward flies into the bar; when the bar fills the level ticks over and the points arrive.
 */
public final class AssimilationDemo extends Anim {
    // XP balancing pass (2026-10-29): deeds pay a share of a level, a boss levels at yours (core.stats.XpRules).
    private static final String[] SOURCES = {"facsimile", "bearer", "deed", "discovery", "mutant"};
    private static final String[] AMOUNTS = {"+" + XpRules.FACSIMILE, "+20..320", "+0.1..0.4 lv", "+" + Assimilation.DISCOVERY,
            "+" + XpRules.Boss.MUTANT.levels + " lv"};
    private static final double[] GAIN = {0.3, 0.25, 0.15, 0.1, 0.45};
    private static final int EACH = 30, PURPLE = 0xFFB76BFF;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        // Replay the gains so far to know where the bar and level are.
        int step = (int) (t / EACH), level = 7;
        double fill = 0.2;
        int lastUp = -1000;
        for (int i = 0; i < step; i++) {
            fill += GAIN[i % SOURCES.length];
            if (fill >= 1) {
                fill -= 1;
                level++;
                lastUp = (i + 1) * EACH;
            }
        }
        if (level > 12) level = 7 + (level - 7) % 6;
        float k = (t % EACH) / EACH;
        int lit = step % SOURCES.length;
        // Level and bar.
        c.text("screen.relicforge.character.open", x + 6, y + 6, Draw.MUTED);
        c.scaled("guide.relicforge.ui.xp.level", x + 6, y + 18, 1.5f, Draw.WHITE, String.valueOf(level));
        boolean fresh = t - lastUp < 45;
        if (fresh) {
            Draw.pill(c, "guide.relicforge.ui.xp.points", x + 168, y + 22, Draw.GOOD, String.valueOf(Assimilation.POINTS_PER_LEVEL));
            Draw.key(c, "guide.relicforge.ui.key.character", x + 214, y + 18, ((int) t / 6) % 2 == 0);
        }
        int bx = x + 6, by = y + 38, bw = w - 12;
        Draw.bar(c, bx, by, bw, 5, fill + GAIN[lit] * Math.min(1, Math.max(0, (k - 0.5) / 0.3)), PURPLE);
        if (fresh) c.fill(bx, by, bx + bw, by + 5, Draw.alpha(Draw.WHITE, 0.5 * (1 - (t - lastUp) / 45.0)));
        // What earns it.
        int ly = y + 52;
        for (int i = 0; i < SOURCES.length; i++) {
            int ry = ly + i * 13;
            boolean on = i == lit;
            if (on) c.fill(x + 4, ry - 2, x + w - 4, ry + 10, 0x30B76BFF);
            c.text("guide.relicforge.ui.xp." + SOURCES[i], x + 8, ry, on ? Draw.WHITE : Draw.TEXT);
            int aw = c.width(Canvas.literal(AMOUNTS[i]));
            c.text(Canvas.literal(AMOUNTS[i]), x + w - 8 - aw, ry, on ? PURPLE : Draw.MUTED);
        }
        // The reward lands at the end of the bar.
        if (k > 0.45 && k < 0.95) {
            String amount = Canvas.literal(AMOUNTS[lit]);
            int ax = Math.min(bx + bw - c.width(amount), bx + (int) (bw * Math.min(1, fill + GAIN[lit])) - c.width(amount) / 2);
            c.text(amount, Math.max(bx, ax), by - 10 - (int) ((k - 0.45) * 8), Draw.alpha(PURPLE, Math.max(0.15, 1.6 - k * 1.6)));
        }
    }
}
