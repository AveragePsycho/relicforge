package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.SynergyTable;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.visual.VisualProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * The thirteen elements in a ring, from the real synergy table: one at a time lights up (or the one under the
 * mouse), with green threads to the elements it sings with and red ones to those it clashes with, thicker the
 * stronger. Beside the ring: its name, the kind of harm it deals, and its friends and foes by name.
 */
public final class ElementWheel extends Anim {
    /** Ordered so friends tend to sit near each other round the ring. */
    static final List<String> ELEMENTS = List.of("fire", "corrosive", "void", "spatial", "psychic", "force", "earth", "verdant",
            "water", "ice", "lightning", "blood", "necrotic");
    private static final SynergyTable TABLE = DefaultAxisPool.synergies();
    private static final int EACH = 50;

    public static int colour(String element) {
        int rgb = VisualProfile.ELEMENT_COLORS.getOrDefault(element, 0xE8E8E8);
        // Void's own colour is too dark to read on the page.
        if (element.equals("void")) rgb = 0x8A6ACA;
        return 0xFF000000 | rgb;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int n = ELEMENTS.size();
        double cx = x + 62, cy = y + h / 2.0, r = 48;
        double[] px = new double[n], py = new double[n];
        int lit = (int) (t / EACH) % n;
        for (int i = 0; i < n; i++) {
            double a = -Math.PI / 2 + Math.PI * 2 * i / n;
            px[i] = cx + Math.cos(a) * r;
            py[i] = cy + Math.sin(a) * r;
            if (c.hovering((int) px[i] - 6, (int) py[i] - 6, 12, 12)) lit = i;
        }
        String me = ELEMENTS.get(lit);
        Draw.dashedRing(c, cx, cy, r, r, 0x403A3150, t * 0.1f);
        // Threads from the lit element, drawn under the dots.
        float grow = Math.min(1, (t % EACH) / 10f);
        for (int j = 0; j < n; j++) {
            int s = TABLE.score(me, ELEMENTS.get(j));
            if (s == 0) continue;
            double ex = px[lit] + (px[j] - px[lit]) * grow, ey = py[lit] + (py[j] - py[lit]) * grow;
            Draw.line(c, px[lit], py[lit], ex, ey, Draw.alpha(s > 0 ? Draw.GOOD : Draw.BAD, 0.85), Math.abs(s) >= 2 ? 2 : 1);
        }
        for (int i = 0; i < n; i++) {
            String e = ELEMENTS.get(i);
            int s = i == lit ? 0 : TABLE.score(me, e);
            boolean on = i == lit;
            if (on) Draw.ring(c, px[i], py[i], 7 + Math.sin(t * 0.2) * 0.6, Draw.WHITE, 1);
            else if (s != 0) Draw.ring(c, px[i], py[i], 6, s > 0 ? Draw.GOOD : Draw.BAD, 1);
            Draw.disc(c, px[i], py[i], on ? 5 : 4, Draw.alpha(colour(e), on || s != 0 ? 1 : 0.55));
            c.tip((int) px[i] - 6, (int) py[i] - 6, 12, 12, "guide.relicforge.element." + e);
        }
        // What the lit element is.
        int tx = x + 128, ty = y + 8;
        c.text("guide.relicforge.element." + me, tx, ty, colour(me));
        c.text("guide.relicforge.ui.element.deals", tx, ty + 12, Draw.MUTED);
        String harm = "explain.relicforge.damage_type." + PowerExplainer.damageType(me);
        float fit = Math.min(1, (x + w - 4 - tx) / (float) c.width(harm));
        if (fit < 1) c.scaled(harm, tx, ty + 23, fit, Draw.TEXT);
        else c.text(harm, tx, ty + 22, Draw.TEXT);
        list(c, "guide.relicforge.ui.element.sings", friends(me, true), tx, ty + 38, x + w - 4, Draw.GOOD);
        list(c, "guide.relicforge.ui.element.clashes", friends(me, false), tx, ty + 74, x + w - 4, Draw.BAD);
    }

    private static List<String> friends(String me, boolean good) {
        List<String> out = new ArrayList<>();
        for (String e : ELEMENTS) {
            int s = TABLE.score(me, e);
            if (good ? s > 0 : s < 0) out.add(e);
        }
        return out;
    }

    /** A heading and the elements under it, wrapped into the space left. */
    private static void list(Canvas c, String heading, List<String> elements, int x, int y, int right, int colour) {
        c.text(heading, x, y, colour);
        int lx = x, ly = y + 12;
        if (elements.isEmpty()) {
            c.text("guide.relicforge.ui.element.none", lx, ly, Draw.MUTED);
            return;
        }
        for (String e : elements) {
            String key = "guide.relicforge.element." + e;
            int ew = c.width(key);
            if (lx + ew + 9 > right && lx > x) {
                lx = x;
                ly += 11;
            }
            c.fill(lx, ly + 2, lx + 5, ly + 7, colour(e));
            lx += 8 + c.text(key, lx + 8, ly, Draw.TEXT) + 6;
        }
    }
}
