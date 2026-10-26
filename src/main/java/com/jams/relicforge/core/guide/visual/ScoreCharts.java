package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.rune.works.WritScore;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A writ's three score charts as the Works page draws them (core.rune.works.WritScore), over a crew's made-up Crusher
 * writs; the marked writ steps through three of them, so no one writ leads every chart.
 */
public final class ScoreCharts extends Anim {
    private static final UUID CREW = new UUID(0, 1);
    /** The crew's writs: ink per item, items a minute, cells. */
    private static final double[][] WRITS = {
            {0.42, 30, 9}, {0.35, 26, 11}, {0.55, 44, 7}, {0.30, 18, 14}, {0.47, 38, 10}, {0.38, 33, 12},
            {0.61, 52, 12}, {0.33, 22, 16}, {0.44, 36, 9}, {0.50, 41, 13}, {0.36, 29, 10}, {0.58, 47, 11}};
    /** The writs the mark steps through: the cheapest, the fastest, the smallest. */
    private static final int[] MARKED = {3, 6, 2};

    private final List<WritScore.Score> crew = new ArrayList<>();

    public ScoreCharts() {
        for (int i = 0; i < WRITS.length; i++) crew.add(new WritScore.Score(i, CREW, WRITS[i][0], (int) WRITS[i][1], (int) WRITS[i][2]));
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int pick = MARKED[(int) (time(partial) / 60) % MARKED.length];
        List<WritScore.Chart> charts = WritScore.charts(crew, crew.get(pick));
        int gap = 6, cw = (w - 8 - gap * 2) / 3;
        for (int i = 0; i < charts.size(); i++) {
            WritScore.Chart ch = charts.get(i);
            int x0 = x + 4 + i * (cw + gap), top = y + 6, base = y + h - 26;
            c.fill(x0, top, x0 + cw, base + 1, 0x50000000);
            int most = 1;
            for (int b : ch.bars()) most = Math.max(most, b);
            int bw = Math.max(2, (cw - 4) / ch.bars().length);
            for (int b = 0; b < ch.bars().length; b++) {
                int bx = x0 + 2 + b * bw, bh = ch.bars()[b] == 0 ? 0 : Math.max(2, (base - top - 4) * ch.bars()[b] / most);
                if (bh > 0) c.fill(bx, base - bh, bx + bw - 1, base, b == ch.mine() ? 0xFFF2C14E : Draw.BRASS_DARK);
            }
            c.fill(x0, base, x0 + cw, base + 1, Draw.BRASS_DARK);
            String label = "works.relicforge.score." + ch.metric();
            c.text(label, x0 + (cw - c.width(label)) / 2, base + 4, Draw.MUTED);
            String v = Canvas.literal(WritScore.shown(ch.metric(), ch.value()));
            c.text(v, x0 + (cw - c.width(v)) / 2, base + 14, 0xFFF2C14E);
        }
    }
}
