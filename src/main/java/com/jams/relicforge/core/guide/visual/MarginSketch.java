package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.leaf.margin.MarginBook;
import com.jams.relicforge.core.leaf.margin.MarginNode;
import com.jams.relicforge.core.leaf.margin.MarginWeb;
import com.jams.relicforge.core.leaf.margin.Margins;

import java.util.List;

/**
 * New Leaf's Margin (step 7 page): the real web round Might's Incipit. The quill writes a road out to a Hand, all of it
 * in outline at once; then one place lights per level, in the order written.
 */
public final class MarginSketch extends Anim {
    private static final int ROUND = 260;
    private static final MarginWeb WEB = MarginWeb.standard();
    /** The patch of the page drawn (web units). */
    private static final double X0 = -290, X1 = 290, Y0 = -740, Y1 = -420;
    static final int INK = 0xFFB0303A, FAINT = 0xFF5A4A36, PAGE = 0xFF2A2018;
    private static final List<String> ROAD = road();

    private static List<String> road() {
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 5);
        List<String> r = Margins.road(WEB, b, "h.might.0");
        return r == null ? List.of() : r;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float k = cycle(partial, ROUND);
        c.fill(x, y, x + w, y + h, Draw.STAGE);
        double s = Math.min((w - 8) / (X1 - X0), (h - 8) / (Y1 - Y0));
        double ox = x + (w - (X1 - X0) * s) / 2, oy = y + (h - (Y1 - Y0) * s) / 2;
        // Written: the quill draws the road in over the first fifth; lit: one place a level after that.
        int written = (int) Math.min(ROAD.size(), Math.floor(k / 0.2 * ROAD.size()));
        int lit = k < 0.3f ? 0 : (int) Math.min(ROAD.size(), Math.floor((k - 0.3) / 0.55 * ROAD.size()) + 1);
        for (MarginNode a : WEB.nodes()) {
            if (!in(a)) continue;
            for (int bi : WEB.adjacent(a.index())) {
                MarginNode b = WEB.node(bi);
                if (bi < a.index() || !in(b)) continue;
                int ia = at(a), ib = at(b);
                boolean both = (ia >= 0 || a.kind() == MarginNode.Kind.INCIPIT) && (ib >= 0 || b.kind() == MarginNode.Kind.INCIPIT)
                        && Math.max(ia, ib) < written;
                int col = !both ? FAINT : Math.max(ia, ib) < lit ? INK : Draw.alpha(INK, 0.5);
                Draw.line(c, ox + (a.x() - X0) * s, oy + (a.y() - Y0) * s, ox + (b.x() - X0) * s, oy + (b.y() - Y0) * s, col, both ? 2 : 1);
            }
        }
        for (MarginNode n : WEB.nodes()) {
            if (!in(n)) continue;
            int px = (int) (ox + (n.x() - X0) * s), py = (int) (oy + (n.y() - Y0) * s);
            int i = at(n);
            boolean on = i >= 0 && i < written, glows = i >= 0 && i < lit;
            int edge = on ? INK : FAINT, fill = glows ? INK : PAGE;
            switch (n.kind()) {
                case INCIPIT -> {
                    Draw.box(c, px - 5, py - 5, 11, 11, Draw.TEXT, Draw.BRASS);
                    c.scaled("=M", px - 2, py - 3, 0.75f, Draw.BRASS);
                }
                case GLOSS -> {
                    Draw.disc(c, px, py, 3.5, edge);
                    Draw.disc(c, px, py, 2.2, fill);
                }
                case HAND -> {
                    Draw.box(c, px - 3, py - 3, 7, 7, fill, edge);
                    Draw.ring(c, px + 0.5, py + 0.5, 5, edge, 1);
                }
                case WELL -> Draw.box(c, px - 3, py - 3, 7, 7, PAGE, 0xFF8A7050);
                default -> Draw.box(c, px - 2, py - 2, 5, 5, fill, edge);
            }
        }
        if (k >= 0.3f) Draw.pill(c, "guide.relicforge.ui.margin.level", x + w - 34, y + 6, Draw.BRASS_LIGHT, lit);
        else Draw.pill(c, "guide.relicforge.ui.margin.board", x + w - 46, y + 6, Draw.MUTED);
        c.tip(x + 2, y + 2, w - 4, h - 4, "guide.relicforge.ui.margin.tip");
    }

    private static boolean in(MarginNode n) {
        return n.x() >= X0 && n.x() <= X1 && n.y() >= Y0 && n.y() <= Y1 && MarginWeb.graftNeed(n.key()) == 0;
    }

    private static int at(MarginNode n) {
        return ROAD.indexOf(n.key());
    }
}
