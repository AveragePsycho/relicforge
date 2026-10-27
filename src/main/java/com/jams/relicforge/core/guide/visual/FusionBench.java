package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.Grading;
import com.jams.relicforge.core.workshop.WorkshopTier;

import java.util.ArrayList;
import java.util.List;

/**
 * The fusion bench (guide pass 2026-10-27, Q4 A): click a rank to lay a relic of it on the bench (two to five), click
 * one on the bench to take it off, and the bench says what the fusion makes, from the live rules: the rank
 * ({@link Fusion#resultRank}), whether it's too far apart, the forging a promotion into Fabled or Mythic must hold
 * ({@link Grading#bar}), the twists it meets and the workshop tier it needs. Until the reader clicks, it plays examples.
 */
public final class FusionBench extends Anim {
    private static final int[][] EXAMPLES = {{1, 1}, {2, 1, 1}, {2, 2, 0}, {3, 3}, {2, 3, 3, 1}, {0, 4}};
    private static final int EACH = 70;
    private static final int PALETTE_Y = 6, BENCH_Y = 34, SLOT = 22;

    private final List<Integer> bench = new ArrayList<>();
    private boolean touched;

    private List<Integer> shown() {
        if (touched) return bench;
        List<Integer> out = new ArrayList<>();
        for (int r : EXAMPLES[(ticks / EACH) % EXAMPLES.length]) out.add(r);
        return out;
    }

    private static int paletteX(int w, int r) {
        return w / 2 - 5 * 26 / 2 + r * 26;
    }

    private static int benchX(int w, int i) {
        return w / 2 - Fusion.MAX_INPUTS * (SLOT + 4) / 2 + i * (SLOT + 4);
    }

    @Override
    public boolean click(int x, int y) {
        for (int r = 0; r < 5; r++) {
            int px = paletteX(com.jams.relicforge.core.guide.GuideBook.VISUAL_W, r);
            if (x >= px && x < px + 20 && y >= PALETTE_Y && y < PALETTE_Y + 20) {
                if (!touched) bench.clear();
                touched = true;
                if (bench.size() < Fusion.MAX_INPUTS) bench.add(r);
                return true;
            }
        }
        for (int i = 0; i < bench.size(); i++) {
            int bx = benchX(com.jams.relicforge.core.guide.GuideBook.VISUAL_W, i);
            if (touched && x >= bx && x < bx + SLOT && y >= BENCH_Y && y < BENCH_Y + SLOT) {
                bench.remove(i);
                return true;
            }
        }
        return false;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        // The palette: one relic of each rank, to click onto the bench.
        for (int r = 0; r < 5; r++) {
            int px = x + paletteX(w, r), py = y + PALETTE_Y;
            boolean over = c.hovering(px, py, 20, 20);
            Draw.box(c, px, py, 20, 20, over ? Draw.alpha(Draw.rank(r), 0.25) : Draw.CARD, over ? Draw.rank(r) : Draw.FRAME);
            c.iconQuiet(Icon.relic(Draw.RANKS[r]), px + 2, py + 2, 1);
            c.tip(px, py, 20, 20, "guide.relicforge.ui.fusion.add", c.words("rarity.relicforge." + Draw.RANKS[r]));
        }
        // The bench.
        List<Integer> in = shown();
        c.fill(x + benchX(w, 0) - 6, y + BENCH_Y - 4, x + benchX(w, Fusion.MAX_INPUTS - 1) + SLOT + 6, y + BENCH_Y + SLOT + 4, 0xFF2E2216);
        for (int i = 0; i < Fusion.MAX_INPUTS; i++) {
            int bx = x + benchX(w, i), by = y + BENCH_Y;
            Draw.slot(c, bx + 2, by + 2);
            if (i < in.size()) {
                c.iconQuiet(Icon.relic(Draw.RANKS[in.get(i)]), bx + 3, by + 3, 1);
                if (touched) c.tip(bx, by, SLOT, SLOT, "guide.relicforge.ui.fusion.remove");
            }
        }
        if (!touched) Draw.centred(c, "guide.relicforge.ui.fusion.try", x + w / 2, y + BENCH_Y + SLOT + 7, Draw.MUTED);

        // What it makes.
        int ry = y + BENCH_Y + SLOT + 20;
        if (in.size() < Fusion.MIN_INPUTS) {
            Draw.centred(c, "guide.relicforge.ui.fusion.need", x + w / 2, ry + 10, Draw.MUTED);
            return;
        }
        List<Rarity> ranks = new ArrayList<>();
        for (int r : in) ranks.add(Rarity.values()[r]);
        if (!Fusion.closeEnough(ranks)) {
            Draw.centred(c, "guide.relicforge.ui.fusion.apart", x + w / 2, ry + 10, Draw.BAD);
            return;
        }
        Rarity top = Fusion.topRank(ranks), made = Fusion.resultRank(ranks);
        c.text("guide.relicforge.ui.fusion.makes", x + 10, ry, Draw.TEXT);
        Draw.rankChip(c, made.ordinal(), x + 10 + c.width("guide.relicforge.ui.fusion.makes") + 30, ry);
        double bar = Grading.bar(made);
        int ly = ry + 14;
        if (made != top && bar > 0) {
            String grade = bar >= Grading.MASTERWORK ? "artifact.relicforge.quality.masterwork" : "artifact.relicforge.quality.fine";
            String g = c.words(grade), r = c.words("rarity.relicforge." + Draw.RANKS[top.ordinal()]);
            c.scaled("guide.relicforge.ui.fusion.holds", x + 10, ly, Math.min(1, (w - 20) / (float) c.width("guide.relicforge.ui.fusion.holds", g, r)),
                    Draw.WARN, g, r);
            ly += 11;
        } else if (made == top && made.ordinal() < Rarity.FABLED.ordinal()) {
            c.text("guide.relicforge.ui.fusion.perfect", x + 10, ly, Draw.MUTED);
            ly += 11;
        }
        int twists = made == Rarity.MYTHIC ? 2 : made == Rarity.FABLED ? 1 : 0;
        WorkshopTier needs = WorkshopTier.forRarity(made);
        int lx = x + 10;
        lx += c.text("guide.relicforge.ui.fusion.tier", lx, ly, Draw.MUTED) + 4;
        lx += c.text("workshop.relicforge.tier." + needs.id(), lx, ly, Draw.tier(needs.ordinal())) + 10;
        if (twists > 0) {
            c.text("guide.relicforge.ui.fusion.twists", lx, ly, Draw.EMBER, twists);
            c.tip(lx - 2, ly - 1, c.width("guide.relicforge.ui.fusion.twists", twists) + 4, 11, "guide.relicforge.ui.fusion.twists.tip");
        }
    }
}
