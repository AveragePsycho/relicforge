package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.leaf.margin.MarginNode;
import com.jams.relicforge.core.leaf.margin.MarginWeb;

/**
 * Quires and Inkstones (New Leaf step 7 page): Might's Binding at the rim, turned on its side. A Small, a Medium and a
 * Large Quire are stitched in by turn, each grafting more places on beyond it; the Large one's Well takes an Inkstone.
 */
public final class QuireSketch extends Anim {
    private static final int ROUND = 300;
    private static final MarginWeb WEB = MarginWeb.standard();
    private static final String[] SIZES = {"small", "medium", "large"};

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float k = cycle(partial, ROUND);
        int size = Math.min(3, 1 + (int) (k * 3));
        float in = k * 3 - (size - 1); // how far into this Quire's turn
        c.fill(x, y, x + w, y + h, Draw.STAGE);
        // The web's axis runs left to right: x from the distance out, y from across.
        double s = Math.min((w - 70) / 290.0, (h - 24) / 230.0);
        double ox = x + 56, cy = y + h / 2.0 + 6;
        MarginNode binding = WEB.node("b.might");
        for (MarginNode a : WEB.nodes()) {
            if (!shown(a, size)) continue;
            for (int bi : WEB.adjacent(a.index())) {
                MarginNode b = WEB.node(bi);
                if (bi < a.index() || !shown(b, size)) continue;
                boolean fresh = MarginWeb.graftNeed(a.key()) == size || MarginWeb.graftNeed(b.key()) == size;
                int col = fresh && in < 0.25f ? Draw.alpha(MarginSketch.INK, in * 4) : MarginSketch.INK;
                Draw.line(c, sx(a, ox, s), sy(a, cy, s), sx(b, ox, s), sy(b, cy, s), col, 1);
            }
        }
        for (MarginNode n : WEB.nodes()) {
            if (!shown(n, size)) continue;
            int px = (int) sx(n, ox, s), py = (int) sy(n, cy, s);
            switch (n.kind()) {
                case BINDING -> Draw.box(c, px - 4, py - 4, 9, 9, 0xFF3F6B3A, 0xFF6BA060);
                case GRAFT_GLOSS -> {
                    Draw.disc(c, px, py, 4, Draw.BRASS);
                    Draw.disc(c, px, py, 2.5, Draw.BRASS_LIGHT);
                }
                case WELL -> {
                    Draw.box(c, px - 4, py - 4, 9, 9, MarginSketch.PAGE, 0xFF8A7050);
                    // The Large Quire's Well takes a stone halfway through its turn.
                    if (size == 3 && in > 0.5f) Draw.disc(c, px + 0.5, py + 0.5, 2.5, Draw.rank(3));
                }
                default -> Draw.box(c, px - 2, py - 2, 5, 5, MarginSketch.INK, MarginSketch.INK);
            }
        }
        // The Quire slides in from the left to its Binding at the start of each turn.
        double slide = Math.min(1, in / 0.2);
        int qx = (int) (x + 6 + (sx(binding, ox, s) - 30 - x) * slide);
        c.icon(Icon.of("quire"), qx, (int) cy - 8, 1f);
        Draw.pill(c, "quire.relicforge.size." + SIZES[size - 1], x + 34, y + 6, Draw.BRASS_LIGHT);
        c.tip(x + 2, y + 2, w - 4, h - 4, "guide.relicforge.ui.quire.tip");
    }

    private static boolean shown(MarginNode n, int size) {
        if (n.key().equals("b.might")) return true;
        int need = MarginWeb.graftNeed(n.key());
        return need > 0 && need <= size && n.sector() == 0;
    }

    private static double sx(MarginNode n, double ox, double s) {
        return ox + (-n.y() - 780) * s;
    }

    private static double sy(MarginNode n, double cy, double s) {
        return cy + n.x() * s;
    }
}
