package com.jams.relicforge.core.leaf.margin;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.ascend.AscendBook;
import com.jams.relicforge.core.leaf.ascend.AscendNode;
import com.jams.relicforge.core.leaf.ascend.AscendTree;
import com.jams.relicforge.core.leaf.ascend.AscendTrees;
import com.jams.relicforge.core.leaf.ascend.Ascends;
import com.jams.relicforge.core.stats.StatFormat;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Ascendancy's page of the Margin (New Leaf depth pass, step 5), drawn by {@link MarginView} in place of the web:
 * the Path's rule at its head, three root nodes, three branches running down to their capstones, and along the foot
 * the four trials, each under an ink blot that wears thinner as it is worked at and lifts when it is done. Click a
 * node to take it with a Mark.
 */
final class AscendPage {
    private AscendPage() {}

    /** Where a page's nodes sit (page coordinates, from the page's top-left). */
    record Spot(AscendNode node, double x, double y, double r) {}

    static Path path(MarginView.Data d) {
        return Path.byId(d.path());
    }

    static AscendTree tree(MarginView.Data d) {
        return AscendTrees.tree(path(d));
    }

    /** Each node's spot on a page {@code w} by {@code h}. */
    static List<Spot> spots(AscendTree tree, int w, int h) {
        java.util.ArrayList<Spot> out = new java.util.ArrayList<>();
        if (tree == null) return out;
        double top = 58, bottom = h - 64;
        double rootY = top + 12, first = rootY + 46, step = Math.max(18, (bottom - first) / (AscendTree.BRANCH - 0.5));
        double col = w / 4.0;
        for (AscendNode n : tree.nodes()) {
            if (n.root()) out.add(new Spot(n, col * (n.tier() + 1), rootY, 6));
            else out.add(new Spot(n, col * (n.branch() + 1), first + step * n.tier(), n.capstone() ? 8.5 : 5.5));
        }
        return out;
    }

    /** The node under (x, y) on the page, or null. */
    static AscendNode at(AscendTree tree, int w, int h, double x, double y) {
        for (Spot s : spots(tree, w, h)) if (Math.hypot(s.x() - x, s.y() - y) <= s.r() + 3) return s.node();
        return null;
    }

    enum State { TAKEN, OPEN, JOINED, CLOSED }

    static State state(AscendTree tree, AscendBook b, AscendNode n) {
        if (b.has(n.id())) return State.TAKEN;
        if (!Ascends.open(tree, b, n)) return State.CLOSED;
        return Ascends.marks(b) > 0 ? State.OPEN : State.JOINED;
    }

    static int ink(MarginView.Data d) {
        Path p = path(d);
        return p == null ? MarginView.INK : Draw.lerp(p.ink, MarginView.INK, 0.35);
    }

    // ---- the page ------------------------------------------------------------------------------------------------------

    static void draw(Canvas c, MarginView.Data d, int ox, int oy, int w, int h, AscendNode hover, Map<String, Integer> shaking, int ticks, float pt) {
        c.fill(ox, oy, ox + w, oy + h, MarginView.PAGE);
        c.fill(ox, oy, ox + w, oy + 2, MarginView.PAGE_DARK);
        c.fill(ox, oy + h - 2, ox + w, oy + h, MarginView.PAGE_DARK);
        c.fill(ox + w - 2, oy, ox + w, oy + h, MarginView.PAGE_DARK);
        Path path = path(d);
        AscendTree tree = tree(d);
        int ink = ink(d);
        int x = ox + 12, tw = w - 24;
        // The head: the Path's name in its ink, its rule beneath (the root everything grows from).
        if (path == null) return;
        String name = "leaf.relicforge.path." + path.id();
        c.scaled(name, (float) (ox + w / 2.0 - c.width(name) * 1.2 / 2), oy + 8, 1.2f, ink);
        int y = oy + 22;
        y += c.paragraph(name + ".shift", x, y, tw, MarginView.INK, 0.6f);
        c.paragraph(name + ".cost", x, y + 1, tw, MarginView.RED, 0.6f);
        if (tree == null) {
            c.paragraph("ascend.relicforge.unwritten", x, oy + h / 2, tw, MarginView.REACH, 0.75f);
            return;
        }
        AscendBook b = d.ascend();
        List<Spot> spots = spots(tree, w, h);
        // Roads: the head to each root, each root to every branch's top, and down each branch.
        List<com.jams.relicforge.core.rune.works.GlyphArt.Prim> lines = new java.util.ArrayList<>();
        boolean anyRoot = false;
        for (AscendNode r : tree.roots()) anyRoot |= b.has(r.id());
        for (Spot s : spots) {
            AscendNode n = s.node();
            double sx = ox + s.x(), sy = oy + s.y();
            if (n.root()) {
                lines.add(new com.jams.relicforge.core.rune.works.GlyphArt.Line(ox + w / 2.0, sy - 10, sx, sy, 1, b.has(n.id()) ? ink : MarginView.FAINT));
                continue;
            }
            if (n.tier() == 0) {
                for (Spot r : spots) if (r.node().root()) lines.add(new com.jams.relicforge.core.rune.works.GlyphArt.Line(ox + r.x(), oy + r.y(), sx, sy, 1,
                        anyRoot && b.has(r.node().id()) && b.has(n.id()) ? ink : anyRoot && b.has(r.node().id()) ? MarginView.REACH : MarginView.FAINT));
            } else {
                for (Spot a : spots) if (a.node().branch() == n.branch() && a.node().tier() == n.tier() - 1) {
                    boolean both = b.has(a.node().id()) && b.has(n.id());
                    lines.add(new com.jams.relicforge.core.rune.works.GlyphArt.Line(ox + a.x(), oy + a.y(), sx, sy, both ? 2 : 1,
                            both ? ink : b.has(a.node().id()) ? MarginView.REACH : MarginView.FAINT));
                }
            }
        }
        c.shapes(lines);
        // Branch names over each column.
        for (int i = 0; i < tree.branches().size(); i++) {
            String key = "ascend.relicforge.branch." + tree.branches().get(i);
            double cx = ox + w / 4.0 * (i + 1);
            Spot top = null;
            for (Spot s : spots) if (s.node().branch() == i && s.node().tier() == 0) top = s;
            if (top == null) continue;
            c.scaled(key, (float) (cx - c.width(key) * 0.6 / 2), (float) (oy + top.y() - 19), 0.6f, MarginView.REACH);
        }
        for (Spot s : spots) {
            AscendNode n = s.node();
            double cx = ox + s.x(), cy = oy + s.y(), r = s.r();
            Integer shake = shaking.get(n.id());
            if (shake != null) cx += Math.sin((shake - pt) * 2.4) * 2;
            State st = state(tree, b, n);
            if (n == hover) Draw.ring(c, cx, cy, r + 2.5, MarginView.HOVER, 1);
            int edge = switch (st) { case TAKEN -> Draw.lerp(MarginView.BRASS, MarginView.INK, 0.25); case OPEN -> MarginView.REACH; case JOINED -> Draw.lerp(MarginView.REACH, MarginView.PAGE, 0.4); case CLOSED -> MarginView.FAINT; };
            int fill = st == State.TAKEN ? ink : MarginView.PAGE;
            if (n.capstone()) {
                // A capstone: a ringed disc, its ring pulsing gently while it can be taken.
                Draw.disc(c, cx, cy, r, edge);
                Draw.disc(c, cx, cy, r - 1.5, fill);
                if (st == State.OPEN) Draw.ring(c, cx, cy, r + 2 + Math.sin((ticks + pt) * 0.2), MarginView.REACH, 1);
            } else {
                int ri = (int) Math.round(r);
                c.fill((int) cx - ri, (int) cy - ri, (int) cx + ri + 1, (int) cy + ri + 1, edge);
                c.fill((int) cx - ri + 1, (int) cy - ri + 1, (int) cx + ri, (int) cy + ri, fill);
            }
            String key = nameKey(n);
            float sc = 0.5f;
            c.scaled(key, (float) (cx - c.width(key) * sc / 2), (float) (cy + r + 2), sc, st == State.CLOSED ? MarginView.REACH : MarginView.INK);
        }
        drawTrials(c, tree, b, ox, oy + h - 56, w, ticks);
    }

    /** The four trials along the foot: each blotted out until worked at; done, it reads in ink. */
    private static void drawTrials(Canvas c, AscendTree tree, AscendBook b, int ox, int y, int w, int ticks) {
        int n = tree.trials().size();
        int gap = 6, bw = (w - 24 - gap * (n - 1)) / Math.max(1, n), bh = 44;
        for (int i = 0; i < n; i++) {
            AscendTree.Trial t = tree.trials().get(i);
            int x = ox + 12 + i * (bw + gap);
            boolean done = b.cleared(t.id());
            c.fill(x, y, x + bw, y + bh, MarginView.PAGE_DARK);
            c.fill(x + 1, y + 1, x + bw - 1, y + bh - 1, MarginView.PAGE);
            if (done) {
                c.paragraph(trialKey(t), x + 3, y + 3, bw - 6, MarginView.INK, 0.5f);
                c.scaled("ascend.relicforge.trial_marks", x + 3, y + bh - 8, 0.5f, MarginView.BRASS, Ascends.MARKS_PER_TRIAL);
                continue;
            }
            // The blot hides what the trial is; worked at, it shrinks toward its middle, and lifts when done.
            double worn = Ascends.worn(tree, b, t);
            double s = 1 - worn * 0.6;
            double cx = x + bw / 2.0, cy = y + bh / 2.0;
            double rx = (bw / 2.0 - 4) * s, ry = (bh / 2.0 - 7) * s;
            int blot = Draw.lerp(MarginView.INK, MarginView.PAGE, worn * 0.3);
            long seed = t.id().hashCode();
            for (int k = 0; k < 9; k++) {
                long r = (seed + k) * 6364136223846793005L + 1442695040888963407L;
                double a = (r >>> 11 & 1023) / 1024.0 * Math.PI * 2, d = 0.25 + (r >>> 23 & 255) / 255.0 * 0.45;
                double rad = Math.min(rx, ry) * (0.45 + (r >>> 33 & 255) / 255.0 * 0.4);
                Draw.disc(c, cx + Math.cos(a) * rx * d, cy + Math.sin(a) * ry * d, rad, blot);
            }
            Draw.disc(c, cx, cy, Math.min(rx, ry) * 0.9, blot);
            // A few spatters round it.
            for (int k = 0; k < 4; k++) {
                long r = (seed * 31 + k) * 6364136223846793005L;
                double a = (r >>> 11 & 1023) / 1024.0 * Math.PI * 2;
                Draw.disc(c, cx + Math.cos(a) * rx * 1.05, cy + Math.sin(a) * ry * 1.05, 1.2 + (r >>> 40 & 3) * 0.4, blot);
            }
        }
    }

    // ---- the panel ---------------------------------------------------------------------------------------------------

    /** The panel's Ascendancy part: Marks, then the node under the mouse. */
    static void panel(Canvas c, MarginView.Data d, int x, int y, int w, AscendNode shown) {
        AscendTree tree = tree(d);
        AscendBook b = d.ascend();
        c.scaled("ascend.relicforge.marks", x, y, 0.75f, Ascends.marks(b) > 0 ? MarginView.GOOD : MarginView.TEXT, Ascends.marks(b), Ascends.earned(b));
        y += 9;
        if (tree != null) {
            c.scaled("ascend.relicforge.trials", x, y, 0.75f, MarginView.TEXT, b.done().size(), tree.trials().size());
            y += 11;
        }
        if (shown == null || tree == null) {
            // Unbound's Borrower: the Crowns kept from earlier pages, to wear (click one; again to give it back).
            List<String> kept = borrowList(d);
            if (!kept.isEmpty()) {
                c.scaled("ascend.relicforge.borrow_head", x, y, 0.75f, MarginView.BRASS, Ascends.borrowing(b).size(), Ascends.borrowSlots(b));
                y += BORROW_ROW + 1;
                for (String id : kept) {
                    boolean worn = Ascends.borrowing(b).contains(id);
                    c.scaled(worn ? "ascend.relicforge.borrow_worn" : "ascend.relicforge.borrow_kept", x + 2, y, 0.75f,
                            worn ? MarginView.GOOD : MarginView.TEXT, c.words("ascend.relicforge.node." + id));
                    y += BORROW_ROW;
                }
                y += 4;
            }
            // Oathbound: the vow standing sworn today, how far along, and the vows kept.
            if (tree != null && tree.path() == Path.OATHBOUND) {
                com.jams.relicforge.core.leaf.ascend.Vows.Kind vow = com.jams.relicforge.core.leaf.ascend.Vows.sworn(b);
                boolean vowKept = com.jams.relicforge.core.leaf.ascend.Vows.kept(b);
                if (vow == null) c.scaled("ascend.relicforge.vow_none", x, y, 0.75f, MarginView.MUTED);
                else c.scaled(vowKept ? "ascend.relicforge.vow_kept" : "ascend.relicforge.vow_sworn", x, y, 0.75f, vowKept ? MarginView.GOOD : MarginView.BRASS,
                        c.words("ascend.relicforge.vow." + vow.id()));
                y += 9;
                if (vow != null && !vow.abstain && !vowKept) {
                    c.scaled("ascend.relicforge.vow_progress", x + 2, y, 0.75f, MarginView.TEXT, com.jams.relicforge.core.leaf.ascend.Vows.progress(b), vow.goal);
                    y += 9;
                }
                c.scaled("ascend.relicforge.vow_stacks", x, y, 0.75f, MarginView.TEXT, com.jams.relicforge.core.leaf.ascend.Vows.stacks(b));
                y += 13;
            }
            c.paragraph("ascend.relicforge.page_help", x, y, w, MarginView.MUTED, 0.6f);
            return;
        }
        c.fill(x, y, x + w, y + 1, MarginView.WALNUT_EDGE);
        y += 5;
        y += c.paragraph(nameKey(shown), x, y, w, shown.capstone() ? MarginView.BRASS : MarginView.TEXT, 0.9f) + 1;
        String kind = shown.root() ? "root" : shown.capstone() ? "capstone" : "branch";
        c.scaled("ascend.relicforge.kind." + kind, x, y, 0.75f, MarginView.MUTED, shown.root() ? "" : c.words("ascend.relicforge.branch." + tree.branches().get(shown.branch())));
        y += 10;
        if (shown.when() != MarginContent.Cond.ALWAYS && !shown.stats().isEmpty())
            y += c.paragraph("margin.relicforge.when." + shown.when().name().toLowerCase(Locale.ROOT), x, y, w, MarginView.MUTED, 0.75f);
        for (Map.Entry<String, Double> e : shown.stats().entrySet()) {
            c.scaled("margin.relicforge.stat_line", x, y, 0.75f, MarginView.TEXT, StatFormat.amount(e.getKey(), e.getValue()), c.words("stat.relicforge." + e.getKey()));
            y += 9;
        }
        y += c.paragraph(nameKey(shown) + ".desc", x, y, w, MarginView.TEXT, 0.75f) + 4;
        String state = switch (state(tree, b, shown)) {
            case TAKEN -> "ascend.relicforge.state.taken";
            case OPEN -> "ascend.relicforge.state.open";
            case JOINED -> "ascend.relicforge.state.no_marks";
            case CLOSED -> shown.tier() == 0 ? "ascend.relicforge.state.root_first" : "ascend.relicforge.state.above_first";
        };
        c.paragraph(state, x, y, w, state.endsWith("taken") ? MarginView.GOOD : state.endsWith("open") ? MarginView.BRASS : MarginView.MUTED, 0.75f);
    }

    /** The Borrower's list: a row's height, and how far below the panel's top part it starts (header row first). */
    static final int BORROW_ROW = 9, BORROW_TOP = 20;

    /** The kept Crowns an Unbound run can wear now (empty without Borrowed Crown). */
    static List<String> borrowList(MarginView.Data d) {
        AscendTree tree = tree(d);
        if (tree == null || tree.path() != Path.UNBOUND || Ascends.borrowSlots(d.ascend()) == 0) return List.of();
        return Ascends.borrowable(d.ascend());
    }

    /** The kept Crown in the Borrower's list at panel height {@code dy} below its top part, or null. */
    static String borrowAt(MarginView.Data d, double dy) {
        List<String> kept = borrowList(d);
        int row = (int) Math.floor((dy - BORROW_TOP - BORROW_ROW - 1) / BORROW_ROW);
        return row >= 0 && row < kept.size() ? kept.get(row) : null;
    }

    static String nameKey(AscendNode n) {
        return "ascend.relicforge.node." + n.id();
    }

    static String trialKey(AscendTree.Trial t) {
        return "ascend.relicforge.trial." + t.id();
    }
}
