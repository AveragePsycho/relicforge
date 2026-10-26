package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.FrameGlyphs;
import com.jams.relicforge.core.rune.works.GrandWrits;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.WritBook;
import com.jams.relicforge.core.rune.works.WritExample;
import com.jams.relicforge.core.rune.works.WritLattice;
import com.jams.relicforge.core.rune.works.Writs;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Writs (design automation/inscriptions/writs-design.md), as the Smith's Guide shows them. Every wall is drawn with the
 * dots of its lattice, as the Writ page shows them, so a reader can count steps and copy a writ line for line.
 * {@link #STEPS}: the five things a module needs before it runs. {@link #CUTTING}: a Tempered Crushing Wheel's writ cut
 * part by part across a 5-wide wall, each part named beside it as it goes in and lit as the Writ page lights it.
 * {@link #MODULES}: any module's writ on any tier, picked with arrows, every chamber's word listed in reading order.
 * {@link #MARKS}: the writ's own marks, a frame's tier and the elements, each named. {@link #BLOTS}: a botched writ as the
 * reader reads it (a wrong word cracked, stray lines dark), with what each shade means. {@link #FIRST}: a Crude Crushing
 * Wheel from bare stone to grit coming out. {@link #GRAND}: each grand work's
 * crown beside its other folios in turn, this world's lost words scratched out. Every writ drawn is one
 * {@link WritExample} makes, which WritTest and GrandWritTest read back whole. {@link #leaf} draws a Writ Leaf.
 */
public final class WritDemo extends Anim {
    public static final int CUTTING = 0, MODULES = 1, MARKS = 2, GRAND = 3, STEPS = 4, BLOTS = 5, FIRST = 6;
    /** Where this world's lost words lie, per grand work: "writ.chamber" (the server says when a player joins). */
    private static volatile java.util.Map<String, java.util.Set<String>> lost = java.util.Map.of();
    private static volatile Supplier<RuneBook> runes = RuneBook::new;
    private static volatile Supplier<WritBook> writs = () -> WritBook.EMPTY;
    private static final int LIGHT = 3, HOLD = 90, PAUSE = 12, PER_MODULE = 80, PER_MARK = 40;
    /** A line of the right kind not right yet (spokes short of their count), as the Writ page shades it. */
    private static final int DIM = 0x8A7448;
    /** A wall's lattice dots, as the Writ page draws them. */
    private static final int DOT = 0xC8E8DCC4, DOT_LIT = 0xFFFFF2B0;
    /** The part names beside the cutting, in the order a writ is cut. */
    private static final String[] PARTS = {"seal", "hub", "ring", "spokes", "words"};
    /** What each chamber's word is, clockwise from the top: Crude's three, then the six above Crude. */
    private static final String[] ROLES_CRUDE = {"matter", "deed", "bent"}, ROLES = {"matter", "deed", "deed", "takes", "gives", "bent"};
    /** A 7 by 7 wall round the anchor, the grand pictures' (each writ's bond runs out to its edge). */
    private static final java.util.Set<WritLattice.Spot> SEVEN = square(7);

    /** Where this world's lost words lie, as rune.WritLeaves#places sends them. */
    public static void lostPlaces(String places) {
        java.util.Map<String, java.util.Set<String>> m = new java.util.HashMap<>();
        for (String one : places == null ? new String[0] : places.split(";")) {
            String[] p = one.split(":", 2);
            if (p.length == 2) m.put(p[0], java.util.Set.of(p[1].split(",")));
        }
        lost = java.util.Map.copyOf(m);
    }

    /** The runes and writ words the pages draw with. */
    public static RuneBook runes() {
        return runes.get();
    }

    public static WritBook writs() {
        return writs.get();
    }

    /** Where the shipped words come from (RelicContent in game, the shipped files in a preview). */
    public static void source(Supplier<RuneBook> r, Supplier<WritBook> w) {
        runes = r;
        writs = w;
    }

    private final int mode;
    /** The module and tier the {@link #MODULES} page shows. */
    private int kindAt, tierAt = 1;
    /** Where the picture's top-left was this frame (click targets are kept from it). */
    private int originX, originY;
    /** Click targets drawn this frame, from the picture's top-left: x, y, w, h, what (0 module back, 1 on, 2 tier back, 3 on). */
    private final List<int[]> buttons = new ArrayList<>();

    public WritDemo(int mode) {
        this.mode = mode;
    }

    @Override
    public boolean click(int x, int y) {
        for (int[] b : buttons) {
            if (x < b[0] || y < b[1] || x >= b[0] + b[2] || y >= b[1] + b[3]) continue;
            int kinds = ModuleKind.ordinary().size();
            switch (b[4]) {
                case 0 -> kindAt = Math.floorMod(kindAt - 1, kinds);
                case 1 -> kindAt = Math.floorMod(kindAt + 1, kinds);
                case 2 -> tierAt = Math.floorMod(tierAt - 1, 3);
                default -> tierAt = Math.floorMod(tierAt + 1, 3);
            }
            return true;
        }
        return false;
    }

    /** Picks what the {@link #MODULES} page shows (the preview's way in; a reader clicks the arrows). */
    public WritDemo showing(String kind, int tier) {
        List<ModuleKind> kinds = ModuleKind.ordinary();
        for (int i = 0; i < kinds.size(); i++) if (kinds.get(i).id.equals(kind)) kindAt = i;
        tierAt = Math.max(0, Math.min(2, tier));
        return this;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        buttons.clear();
        originX = x;
        originY = y;
        RuneBook rb = runes.get();
        WritBook wb = writs.get();
        if (mode == STEPS) {
            steps(c, x, y, w, h, rb, wb);
            return;
        }
        if (wb.marks().isEmpty()) return;
        switch (mode) {
            case CUTTING -> cutting(c, x, y, w, h, partial, rb, wb);
            case BLOTS -> blots(c, x, y, w, h, partial, rb, wb);
            case FIRST -> first(c, x, y, w, h, partial, rb, wb);
            case MODULES -> modules(c, x, y, w, h, rb, wb);
            case GRAND -> grand(c, x, y, w, h, partial, rb, wb);
            default -> marks(c, x, y, w, h, partial, rb, wb);
        }
    }

    // --- the five things a module needs ---------------------------------------------------------------------

    private void steps(Canvas c, int x, int y, int w, int h, RuneBook rb, WritBook wb) {
        int row = h / 5;
        for (int i = 0; i < 5; i++) {
            int ry = y + i * row, px = x + 16, py = ry + (row - 20) / 2;
            badge(c, x + 7, ry + row / 2, i + 1, Draw.BRASS_LIGHT);
            c.fill(px - 1, py - 1, px + 21, py + 21, Draw.EDGE);
            c.fill(px, py, px + 20, py + 20, Draw.CARD);
            switch (i) {
                case 0 -> {
                    // A frame: a disc of stone blocks.
                    wall(c, px + 1, py + 1, 3, 6);
                }
                case 1 -> {
                    // The keystone, its rune cut and glowing.
                    wall(c, px + 2, py + 2, 1, 16);
                    Writs.Spec spec = wb.marks().isEmpty() ? null : Writs.Spec.of(ModuleKind.CRUSH, 0, null, wb, rb);
                    if (spec != null && !spec.seal().isEmpty()) glyph(c, spec.seal(), px + 2, py + 2, 16, FrameGlyphs.colour(ModuleKind.CRUSH), false);
                }
                case 2 -> {
                    // A writ on the wall: a glyph to a cell, up from the seal and round a turn.
                    wall(c, px + 1, py + 1, 3, 6);
                    int lit = 0xFF000000 | FrameGlyphs.colour(ModuleKind.CRUSH);
                    for (int[] cell : new int[][] {{2, 3}, {2, 2}, {2, 1}, {2, 0}, {3, 0}, {4, 0}}) Draw.ring(c, px + 2.5 + cell[0] * 3, py + 2.5 + cell[1] * 3, 1.2, lit, 1);
                }
                case 3 -> {
                    // Mana along a conduit from a Cistern.
                    c.fill(px + 2, py + 6, px + 8, py + 14, 0xFF6E6A64);
                    c.fill(px + 3, py + 7, px + 7, py + 13, Draw.MANA);
                    c.fill(px + 8, py + 9, px + 13, py + 11, Draw.MANA);
                    wall(c, px + 13, py + 6, 1, 6);
                    c.fill(px + 13, py + 8, px + 14, py + 12, Draw.MANA);
                }
                default -> {
                    // In at an Intake, out at an Outflow.
                    wall(c, px + 7, py + 5, 1, 7);
                    Draw.line(c, px + 1, py + 8, px + 6, py + 8, Draw.GOOD, 1);
                    Draw.line(c, px + 4, py + 6, px + 6, py + 8, Draw.GOOD, 1);
                    Draw.line(c, px + 4, py + 10, px + 6, py + 8, Draw.GOOD, 1);
                    Draw.line(c, px + 14, py + 12, px + 19, py + 12, Draw.EMBER, 1);
                    Draw.line(c, px + 17, py + 10, px + 19, py + 12, Draw.EMBER, 1);
                    Draw.line(c, px + 17, py + 14, px + 19, py + 12, Draw.EMBER, 1);
                }
            }
            int tx = px + 26;
            c.text("guide.relicforge.writ.step." + (i + 1), tx, ry + row / 2 - 10, Draw.TEXT);
            c.text("guide.relicforge.writ.step." + (i + 1) + ".how", tx, ry + row / 2, Draw.MUTED);
        }
    }

    // --- a writ cut part by part -----------------------------------------------------------------------------

    /** Which part of a writ (an index into {@link #PARTS}) the {@code i}th line {@link WritExample} makes is. */
    private static int part(int i, Writs.Spec spec) {
        int loops = spec.loops();
        if (i == 0) return 0;
        if (i == 1) return 1;
        if (i <= loops) return 2;
        return i <= loops + spec.spokes() ? 3 : 4;
    }

    /** Ticks a line takes to cut: longer lines take longer. */
    private static int ticks(Stroke s) {
        return 6 + (s.points().size() - 1) / 2;
    }

    private void cutting(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        Writs.Spec spec = Writs.Spec.of(ModuleKind.CRUSH, 1, null, wb, rb);
        List<Stroke> writ = WritExample.of(spec, wb, rb);
        int n = writ.size();
        // When each line starts being cut, a pause between parts so each part's name holds a moment.
        int[] start = new int[n + 1];
        for (int i = 0, t = 0; i < n; i++) {
            if (i > 0 && part(i, spec) != part(i - 1, spec)) t += PAUSE;
            start[i] = t;
            t += ticks(writ.get(i));
            start[n] = t;
        }
        float t = time(partial) % (start[n] + HOLD);
        int blocks = 5, tile = (h - 4) / blocks, span = tile * blocks;
        int sx = x + 2, sy = y + (h - span) / 2, half = blocks / 2;
        int colour = FrameGlyphs.colour(ModuleKind.CRUSH);
        wall(c, sx, sy, blocks, tile);
        int spokesStart = 1 + spec.loops(), spokesEnd = spokesStart + spec.spokes();
        boolean spokesDone = t >= start[spokesEnd - 1] + ticks(writ.get(spokesEnd - 1));
        int current = -1;
        for (int i = 0; i < n; i++) {
            float part = Math.min(1, (t - start[i]) / ticks(writ.get(i)));
            if (part <= 0) break;
            boolean cut = part >= 1;
            if (!cut) current = part(i, spec);
            int lit = !cut ? 0 : part(i, spec) == 3 && !spokesDone ? DIM : colour;
            line(c, writ.get(i), sx, sy, blocks, tile, part, lit, !cut);
        }
        if (current < 0 && t < start[n]) {
            // Between two parts: the one just begun.
            for (int i = 0; i < n; i++) if (t < start[i]) {
                current = part(i, spec);
                break;
            }
        }
        dots(c, sx, sy, blocks, tile);
        // Counting out: the dots from the middle to the hub's or ring's corner, while it is cut.
        int[] r = WritExample.radii(spec);
        if (current == 1 || current == 2) {
            int reach = current == 1 ? r[0] : r[1];
            double[] last = null;
            for (int k = 1; k <= reach; k++) {
                last = WritLattice.uv(new Hex(k, 0));
                int px = (int) Math.round(sx + (last[0] + half) * tile), py = (int) Math.round(sy + (last[1] + half) * tile);
                c.fill(px - 1, py - 1, px + 1, py + 1, DOT_LIT);
            }
            if (last != null) {
                int px = (int) Math.round(sx + (last[0] + half) * tile), py = (int) Math.round(sy + (last[1] + half) * tile);
                c.text("=" + reach, px + 3, py - 4, DOT_LIT);
            }
        }
        // The parts, named beside the wall: the one being cut bright, the ones cut lit.
        int lx = sx + span + 8, row = h / PARTS.length;
        for (int p = 0; p < PARTS.length; p++) {
            int ry = y + p * row + (row - 20) / 2;
            boolean done = t >= start[n] || (current >= 0 && p < current);
            int col = p == current ? Draw.BRASS_LIGHT : done ? Draw.GOOD : Draw.MUTED;
            if (p == current) c.fill(lx - 2, ry - 1, x + w - 1, ry + 20, 0x30E8C77A);
            badge(c, lx + 5, ry + 9, p + 1, col);
            c.text("guide.relicforge.writ.part." + PARTS[p], lx + 13, ry + 1, p == current || done ? Draw.TEXT : Draw.MUTED);
            Integer arg = p == 2 ? Integer.valueOf(spec.radius()) : p == 3 ? Integer.valueOf(spec.spokes()) : null;
            if (arg == null) c.text("guide.relicforge.writ.part." + PARTS[p] + ".how", lx + 13, ry + 11, Draw.MUTED);
            else c.text("guide.relicforge.writ.part." + PARTS[p] + ".how", lx + 13, ry + 11, Draw.MUTED, arg);
        }
    }

    // --- reading the lines: a botched writ ---------------------------------------------------------------------

    /** The shades a cut line shows, as the Writ page and the wall draw them, and what each means. */
    private static final String[] SHADES = {"lit", "dim", "cracked", "dark"};

    private void blots(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        Writs.Spec spec = Writs.Spec.of(ModuleKind.CRUSH, 1, null, wb, rb);
        List<Stroke> writ = new ArrayList<>(WritExample.of(spec, wb, rb));
        int first = 1 + spec.loops() + spec.spokes();
        // A wrong word: the second chamber's word cut again in the first chamber's place, over the right one.
        Stroke right = writ.size() > first ? writ.get(first) : null;
        if (writ.size() > first + 1) writ.set(first, moved(writ.get(first + 1), writ.get(first)));
        // An element that isn't the keystone's relic's (none is set): Fire where Not belongs reads dim.
        String fire = wb.shape(wb.mark("element", "fire"), rb);
        int bent = first + spec.words().size() - 1;
        if (fire != null && writ.size() > bent) writ.set(bent, moved(Stroke.draw(fire, new Hex(0, 0), 0), writ.get(bent)));
        // Two blots: a stray line in the hub, and one out past the ring.
        writ.add(new Stroke(List.of(new Hex(1, -2), new Hex(2, -2))));
        writ.add(new Stroke(List.of(new Hex(1, 10), new Hex(2, 10), new Hex(3, 10), new Hex(4, 10))));
        // Then the fix, as a carver would make it (a cut line stays cut): the right word cut beside the cracked one, in
        // the same chamber; the cracked one is a blot from then on.
        if (fix == null && right != null) fix = fixFor(writ, right, spec, wb, rb);
        float t = time(partial) % BLOT_ROUND;
        float fixing = fix == null || t < BLOT_ROUND / 2f ? 0 : Math.min(1, (t - BLOT_ROUND / 2f) / 30f);
        if (fixing >= 1) writ.add(fix);
        Writs.Reading r = Writs.read(writ, square(5), spec, wb, rb);
        int blocks = 5, tile = (h - 4) / blocks, span = tile * blocks, half = blocks / 2;
        int sx = x + 2, sy = y + (h - span) / 2;
        int colour = FrameGlyphs.colour(ModuleKind.CRUSH);
        wall(c, sx, sy, blocks, tile);
        // Hovering a shade picks out its lines.
        int lx = sx + span + 8, row = 20, hover = -1;
        for (int k = 0; k < SHADES.length; k++) if (c.hovering(lx - 2, y + 2 + k * row, x + w - lx + 1, row)) hover = k;
        float pulse = (float) (0.5 + 0.5 * Math.sin(time(partial) * 0.25));
        for (int i = 0; i < writ.size(); i++) {
            byte m = i < r.marks().length ? r.marks()[i] : Writs.DARK;
            int lit = m == Writs.LIT ? colour : m == Writs.DIM ? DIM : m == Writs.CRACKED ? 0x8E3A2A : 0;
            line(c, writ.get(i), sx, sy, blocks, tile, 1, lit, false);
            int shade = m == Writs.LIT ? 0 : m == Writs.DIM ? 1 : m == Writs.CRACKED ? 2 : 3;
            if (shade == 0 && hover != 0) continue;
            if (hover >= 0 && hover != shade) continue;
            // A ring round each line that isn't right, pulsing, so the eye finds it.
            double[] mid = middle(writ.get(i));
            Draw.ring(c, sx + (mid[0] + half) * tile, sy + (mid[1] + half) * tile, tile * 0.34, Draw.alpha(shade == 2 ? Draw.BAD : Draw.WARN, 0.4 + 0.6 * pulse), 1);
        }
        if (fixing > 0 && fixing < 1) line(c, fix, sx, sy, blocks, tile, fixing, 0, true);
        dots(c, sx, sy, blocks, tile);
        int[] swatch = {0xFF000000 | colour, 0xFF000000 | DIM, 0xFF8E3A2A, 0xFF2C2A28};
        for (int k = 0; k < SHADES.length; k++) {
            int ry = y + 2 + k * row;
            if (k == hover) c.fill(lx - 2, ry - 1, x + w - 1, ry + row - 1, 0x30E8C77A);
            c.fill(lx, ry + 2, lx + 8, ry + 6, swatch[k]);
            Draw.outline(c, lx - 1, ry + 1, 10, 6, Draw.EDGE);
            c.text("guide.relicforge.writ.shade." + SHADES[k], lx + 12, ry, Draw.TEXT);
            c.text("guide.relicforge.writ.shade." + SHADES[k] + ".how", lx + 12, ry + 9, Draw.MUTED);
        }
        // What it costs, as the Writ page says it.
        int by = y + 2 + SHADES.length * row + 2;
        c.text("guide.relicforge.writ.blot_cost", lx, by, Draw.BAD, Math.round(Writs.BLOT_COST * 100));
        c.text("guide.relicforge.writ.blot_most", lx, by + 10, Draw.MUTED, Writs.MOST_BLOTS, Math.round(Writs.BLOT_COST * Writs.MOST_BLOTS * 100));
        c.text("guide.relicforge.writ.blot_scrape", lx, by + 20, Draw.MUTED);
        c.text(r.whole() ? "guide.relicforge.writ.holds" : "guide.relicforge.writ.sleeps", lx, by + 30, r.whole() ? Draw.GOOD : Draw.WARN,
                r.blots());
    }

    /** How long the blots page takes to show the botched writ, then the fix cut into it. */
    private static final int BLOT_ROUND = 240;
    /** The right word cut beside the cracked one, worked out once. */
    private Stroke fix;

    /** {@code right} moved a few steps, to where the writ reads whole once it's cut there too; null if nowhere near does. */
    private static Stroke fixFor(List<Stroke> writ, Stroke right, Writs.Spec spec, WritBook wb, RuneBook rb) {
        int[][] tries = {{2, 0}, {-2, 0}, {1, -1}, {-1, -1}, {2, -1}, {-2, 1}, {0, -1}, {1, 0}, {-1, 0}, {3, -1}, {-3, 0}, {3, 0}};
        for (int[] d : tries) {
            List<Hex> pts = new ArrayList<>();
            for (Hex p : right.points()) pts.add(new Hex(p.q() + d[0], p.r() + d[1]));
            Stroke cand = new Stroke(pts);
            List<Stroke> with = new ArrayList<>(writ);
            with.add(cand);
            if (Writs.read(with, square(5), spec, wb, rb).whole()) return cand;
        }
        return null;
    }

    /** {@code s} moved whole, by lattice steps, so its middle sits where {@code onto}'s does. */
    private static Stroke moved(Stroke s, Stroke onto) {
        double[] a = middle(s), b = middle(onto);
        Hex d = WritLattice.nearest(0.5 + b[0] - a[0], 0.5 + b[1] - a[1]);
        List<Hex> out = new ArrayList<>();
        for (Hex p : s.points()) out.add(new Hex(p.q() + d.q(), p.r() + d.r()));
        return new Stroke(out);
    }

    /** The middle of a line's dots on the wall. */
    private static double[] middle(Stroke s) {
        double u = 0, v = 0;
        for (Hex h : s.points()) {
            double[] p = WritLattice.uv(h);
            u += p[0];
            v += p[1];
        }
        return new double[] {u / s.points().size(), v / s.points().size()};
    }

    // --- a first works, from bare stone ----------------------------------------------------------------------

    private static final int FIRST_STAGE = 70, FIRST_STAGES = 6;

    private void first(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        float t = time(partial) % (FIRST_STAGE * FIRST_STAGES + HOLD);
        int stage = Math.min(FIRST_STAGES - 1, (int) (t / FIRST_STAGE));
        float in = Math.min(1, (t - stage * FIRST_STAGE) / (FIRST_STAGE * 0.75f));
        int area = h - 4, ax = x + 2, ay = y + 2;
        c.fill(ax, ay, ax + area, ay + area, 0xFF18120C);
        Writs.Spec spec = Writs.Spec.of(ModuleKind.CRUSH, 0, null, wb, rb);
        int colour = FrameGlyphs.colour(ModuleKind.CRUSH);
        int tile = 30, span = tile * 3, sx = ax + (area - span) / 2, sy = ay + 8;
        if (stage <= 3) {
            // From the front: the wall built, its keystone carved, its writ cut.
            int built = stage == 0 ? Math.min(9, (int) (in * 9) + 1) : 9;
            for (int k = 0; k < built; k++) wallBlock(c, sx + (k % 3) * tile, sy + (k / 3) * tile, tile, k);
            Draw.outline(c, sx - 1, sy - 1, span + 2, span + 2, Draw.FRAME);
            if (stage == 1) glyph(c, spec.seal(), sx + tile, sy + tile, tile, in >= 1 ? colour : 0x2C2A28, false);
            if (stage >= 2) {
                List<Stroke> writ = WritExample.of(spec, wb, rb);
                float drawn = stage == 2 ? in * writ.size() : writ.size();
                for (int i = 0; i < writ.size() && i < drawn; i++) {
                    float part = Math.min(1, drawn - i);
                    line(c, writ.get(i), sx, sy, 3, tile, part, drawn >= writ.size() ? colour : 0, part < 1);
                }
                dots(c, sx, sy, 3, tile);
            }
            if (stage == 3) {
                // The keystone's Mana filling as it's poured in.
                int by = sy + span + 6;
                Draw.box(c, sx, by, span, 6, Draw.TRACK, Draw.EDGE);
                c.fill(sx + 1, by + 1, sx + 1 + Math.round((span - 2) * in), by + 5, Draw.MANA);
                Draw.centred(c, "guide.relicforge.writ.first.mana", sx + span / 2, by + 9, Draw.MANA, Math.round(com.jams.relicforge.core.rune.SlatePanel.POUR_AMOUNT * Math.max(1, Math.ceil(in * 3))));
            }
        } else {
            // From above: the wall a row of three, its writ's face down the page; ports on its back, a chest behind each.
            Draw.centred(c, "guide.relicforge.writ.first.above", ax + area / 2, ay + 1, Draw.MUTED);
            int ry = ay + 52;
            for (int k = 0; k < 3; k++) wallBlock(c, sx + k * tile, ry, tile, k);
            Draw.outline(c, sx - 1, ry - 1, span + 2, tile + 2, Draw.FRAME);
            c.fill(sx, ry + tile - 2, sx + span, ry + tile, 0xFF000000 | colour);
            Draw.centred(c, "guide.relicforge.writ.first.front", ax + area / 2, ry + tile + 4, 0xFF000000 | colour);
            int cy = ry - tile + 4;
            for (int k : new int[] {0, 2}) {
                int cx = sx + k * tile + 3;
                Draw.box(c, cx, cy, tile - 6, tile - 8, 0xFF7A5230, 0xFF3A2614);
                c.fill(cx + (tile - 6) / 2 - 2, cy + 8, cx + (tile - 6) / 2 + 2, cy + 12, Draw.BRASS_LIGHT);
                // The port carved on the block's back face, under the chest.
                c.fill(sx + k * tile + 4, ry, sx + k * tile + tile - 4, ry + 3, k == 0 ? Draw.GOOD : Draw.EMBER);
            }
            Draw.centred(c, "guide.relicforge.writ.first.intake", sx + tile / 2, cy - 10, Draw.GOOD);
            Draw.centred(c, "guide.relicforge.writ.first.outflow", sx + 2 * tile + tile / 2, cy - 10, Draw.EMBER);
            if (stage == 5) {
                // Ore in from one chest, grit out to the other.
                float f = (time(partial) % 30) / 30f;
                int ix = sx + tile / 2 - 6, oy = cy + 6 + Math.round(f * (ry + tile / 2 - cy - 6));
                c.iconQuiet(Icon.of("minecraft:raw_iron"), ix, oy, 0.75f);
                int gx = sx + 2 * tile + tile / 2 - 6, gy = ry + tile / 2 - 6 - Math.round(f * (ry + tile / 2 - cy - 6));
                c.iconQuiet(Icon.of("grit").detail("minecraft:iron_ingot"), gx, gy, 0.75f);
                Draw.centred(c, "works.relicforge.status.working", ax + area / 2, ry + tile + 16, Draw.GOOD);
            }
        }
        // The steps, named beside the picture: the one under way bright, the ones done green.
        int lx = ax + area + 8, row = h / FIRST_STAGES;
        boolean all = t >= FIRST_STAGE * FIRST_STAGES;
        for (int p = 0; p < FIRST_STAGES; p++) {
            int ry = y + p * row;
            boolean on = !all && p == stage, done = all || p < stage;
            int col = on ? Draw.BRASS_LIGHT : done ? Draw.GOOD : Draw.MUTED;
            if (on) c.fill(lx - 2, ry, x + w - 1, ry + row, 0x30E8C77A);
            badge(c, lx + 5, ry + row / 2, p + 1, col);
            c.text("guide.relicforge.writ.first." + (p + 1), lx + 13, ry + row / 2 - 9, on || done ? Draw.TEXT : Draw.MUTED);
            c.text("guide.relicforge.writ.first." + (p + 1) + ".how", lx + 13, ry + row / 2 + 1, Draw.MUTED);
        }
    }

    /** One block of stone, its own shade, seams showing. */
    private static void wallBlock(Canvas c, int bx, int by, int tile, int k) {
        int n = (int) ((k * 73 + 17) * 2654435761L >>> 28) & 15;
        int g = 0x62 + n * 2;
        c.fill(bx, by, bx + tile, by + tile, 0xFF000000 | g << 16 | g << 8 | g);
        c.fill(bx, by, bx + tile, by + 1, 0x40000000);
        c.fill(bx, by, bx + 1, by + tile, 0x40000000);
    }

    // --- any module's writ, picked ---------------------------------------------------------------------------

    private void modules(Canvas c, int x, int y, int w, int h, RuneBook rb, WritBook wb) {
        List<ModuleKind> kinds = ModuleKind.ordinary();
        ModuleKind kind = kinds.get(Math.floorMod(kindAt, kinds.size()));
        int tier = tierAt;
        Writs.Spec spec = Writs.Spec.of(kind, tier, null, wb, rb);
        List<Stroke> writ = WritExample.of(spec, wb, rb);
        int colour = FrameGlyphs.colour(kind);
        // Left: the module picked, its writ on its wall.
        int area = Math.min(h - 15, w / 2 - 10), ax = x + 2;
        picker(c, ax, y, area, "works.relicforge.module." + kind.id, 0);
        int[] blocks = {3, 5, 7};
        int b = blocks[tier], tile = area / b, span = tile * b;
        int sx = ax + (area - span) / 2, sy = y + 14 + (area - span) / 2;
        wall(c, sx, sy, b, tile);
        // Which line is each chamber's word (a chamber with no word to cut has none).
        int first = 1 + spec.loops() + spec.spokes();
        int[] wordLine = new int[spec.words().size()];
        for (int k = 0, at = first; k < wordLine.length; k++) {
            String shape = spec.words().get(k) == null ? null : wb.shape(spec.words().get(k), rb);
            wordLine[k] = shape == null ? -1 : at++;
        }
        // Right: the tier picked, what the wall and loops must be, then each chamber's word in reading order.
        int rx = ax + area + 8, rw = x + w - rx;
        picker(c, rx, y, rw, "works.relicforge.tier." + tier, 2);
        c.text("guide.relicforge.writ.wall", rx, y + 14, Draw.MUTED, b, spec.spokes());
        if (spec.loops() > 2) c.text("guide.relicforge.writ.reach_girdle", rx, y + 24, Draw.MUTED, spec.radius(), spec.beads());
        else c.text("guide.relicforge.writ.reach", rx, y + 24, Draw.MUTED, spec.radius());
        String[] roles = tier <= 0 ? ROLES_CRUDE : ROLES;
        int top = y + 36, row = Math.min(14, (y + h - top) / Math.max(1, spec.words().size()));
        int hover = -1;
        for (int k = 0; k < spec.words().size(); k++) {
            int ry = top + k * row;
            if (c.hovering(rx - 2, ry, rw + 1, row)) hover = k;
        }
        for (int i = 0; i < writ.size(); i++) {
            boolean word = hover >= 0 && wordLine[hover] == i;
            line(c, writ.get(i), sx, sy, b, tile, 1, word ? 0xFFFFFF : colour, false);
        }
        dots(c, sx, sy, b, tile);
        for (int k = 0; k < spec.words().size(); k++) {
            int ry = top + k * row;
            String word = spec.words().get(k);
            if (k == hover) c.fill(rx - 2, ry, x + w - 1, ry + row, 0x30E8C77A);
            c.text("=" + (k + 1), rx, ry + (row - 8) / 2, Draw.MUTED);
            String shape = word == null ? null : wb.shape(word, rb);
            if (shape != null) glyph(c, shape, rx + 8, ry, row, k == hover ? 0xFFFFFF : colour, true);
            c.text(word == null ? "=?" : name(word, wb), rx + 10 + row, ry + (row - 8) / 2, Draw.TEXT);
            String role = "guide.relicforge.writ.role." + roles[Math.min(k, roles.length - 1)];
            c.text(role, x + w - 2 - c.width(role), ry + (row - 8) / 2, Draw.MUTED);
            c.tip(rx - 2, ry, x + w - rx + 1, row, role + ".tip");
        }
    }

    /** A "< name >" picker, its arrows click targets {@code what} (back) and {@code what + 1} (on). */
    private void picker(Canvas c, int x, int y, int w, String key, int what) {
        int bw = 11;
        arrow(c, x + 1, y + 1, bw, "=<", what);
        arrow(c, x + w - bw - 1, y + 1, bw, "=>", what + 1);
        Draw.centred(c, key, x + w / 2, y + 3, Draw.TEXT);
    }

    private void arrow(Canvas c, int x, int y, int bw, String label, int what) {
        boolean over = c.hovering(x, y, bw, 11);
        Draw.box(c, x, y, bw, 11, over ? Draw.INSET : Draw.CARD, over ? Draw.BRASS_LIGHT : Draw.EDGE);
        Draw.centred(c, label, x + bw / 2 + 1, y + 2, over ? Draw.BRASS_LIGHT : Draw.BRASS);
        buttons.add(new int[] {x - originX, y - originY, bw, 11, what});
    }

    // --- the marks -------------------------------------------------------------------------------------------

    private void marks(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        List<String> tiers = new ArrayList<>(), elements = new ArrayList<>();
        for (WritBook.Mark m : wb.marks().values()) {
            if (m.mark().equals("element")) elements.add(m.id());
        }
        for (String t : WritBook.TIERS) if (wb.mark("matter", t) != null) tiers.add(wb.mark("matter", t));
        elements.add(WritBook.NONE);
        List<String> all = new ArrayList<>(tiers);
        all.addAll(elements);
        int col = w / 3, row = 16, top = y + 12;
        int per = (elements.size() + 1) / 2;
        String shown = all.get((int) (time(partial) / PER_MARK) % all.size());
        // Each mark's row: its shape, its name. Hovering one shows it large.
        List<int[]> rows = new ArrayList<>();
        c.text("guide.relicforge.writ.marks.tier", x + 2, y + 1, Draw.BRASS_LIGHT);
        c.text("guide.relicforge.writ.marks.element", x + col + 2, y + 1, Draw.BRASS_LIGHT);
        for (int i = 0; i < tiers.size(); i++) rows.add(new int[] {x, top + i * row, i});
        for (int i = 0; i < elements.size(); i++) rows.add(new int[] {x + col * (1 + i / per), top + (i % per) * row, tiers.size() + i});
        for (int[] r : rows) if (c.hovering(r[0], r[1], col, row)) shown = all.get(r[2]);
        for (int[] r : rows) {
            String id = all.get(r[2]);
            boolean on = id.equals(shown);
            if (on) c.fill(r[0], r[1], r[0] + col - 2, r[1] + row, 0x30E8C77A);
            String shape = wb.shape(id, rb);
            int tint = r[2] < tiers.size() ? Draw.WARN & 0xFFFFFF : Draw.EMBER & 0xFFFFFF;
            if (shape != null) glyph(c, shape, r[0] + 1, r[1], row, on ? 0xFFFFFF : tint, true);
            c.text(name(id, wb), r[0] + row + 4, r[1] + 4, on ? Draw.TEXT : Draw.MUTED);
        }
        // The mark under the mouse (or each in turn), large, its start dotted, on the lattice it is cut on.
        int box = Math.min(col - 8, y + h - (top + tiers.size() * row) - 6), bx = x + (col - box) / 2, by = y + h - box - 2;
        Draw.box(c, bx, by, box, box, 0xFF6E6A64, Draw.EDGE);
        String shape = wb.shape(shown, rb);
        if (shape != null) glyph(c, shape, bx, by, box, shown.equals(WritBook.NONE) || !tiers.contains(shown) ? Draw.EMBER & 0xFFFFFF : Draw.WARN & 0xFFFFFF,
                true);
    }

    // --- grand writs -----------------------------------------------------------------------------------------

    private void grand(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        List<ModuleKind> kinds = new ArrayList<>();
        for (ModuleKind k : ModuleKind.values()) if (k.grand() && wb.grand(k) != null) kinds.add(k);
        if (kinds.isEmpty()) return;
        int step = (int) (time(partial) / PER_MODULE);
        ModuleKind kind = kinds.get((step / 2) % kinds.size());
        int folios = GrandWrits.count(kind, wb) - 1, folio = 1 + (step % 2 == 0 ? 0 : (step / 2 / kinds.size()) % Math.max(1, folios));
        Draw.centred(c, "rune.relicforge.name." + kind.id, x + w / 2, y + 2, Draw.TEXT);
        int top = y + 13, blocks = 7;
        int tile = Math.max(1, Math.min((h - 13 - 12) / blocks, (w - 12) / (2 * blocks)));
        int span = tile * blocks, gap = Math.max(6, w - 2 * span) / 3;
        int sx = x + (w - 2 * span - gap) / 2, sy = top;
        java.util.Set<String> gone = lost.getOrDefault(kind.id, java.util.Set.of());
        List<String> cs = GrandWrits.countersign(kind, wb);
        writ(c, kind, 0, cs, gone, sx, sy, blocks, tile, wb, rb);
        writ(c, kind, folio, cs, gone, sx + span + gap, sy, blocks, tile, wb, rb);
        Draw.centred(c, "guide.relicforge.writ.crown", sx + span / 2, sy + span + 2, Draw.MUTED);
        Draw.centred(c, "guide.relicforge.writ.folio", sx + span + gap + span / 2, sy + span + 2, Draw.MUTED, folio + 1, folios + 1);
    }

    /** Folio {@code which} of a grand work's writ, whole, on a wall; chambers in {@code gone} ("writ.chamber") scratched out. */
    private static void writ(Canvas c, ModuleKind kind, int which, List<String> cs, java.util.Set<String> gone, int sx, int sy, int blocks,
                             int tile, WritBook wb, RuneBook rb) {
        wall(c, sx, sy, blocks, tile);
        Writs.Spec full = GrandWrits.spec(kind, which, 2, false, cs, List.of(), wb, rb);
        List<String> words = new ArrayList<>(full.words());
        for (int k = 0; k < words.size(); k++) if (gone.contains(which + "." + k)) words.set(k, null);
        Writs.Spec shown = new Writs.Spec(full.seal(), full.tier(), words, -1, false, full.beadWords(), full.bond());
        int colour = FrameGlyphs.colour(kind);
        for (Stroke s : WritExample.on(shown, wb, rb, SEVEN)) line(c, s, sx, sy, blocks, tile, 1, colour, false);
        dots(c, sx, sy, blocks, tile);
        int[] r = WritExample.radii(shown.tier());
        double[] mids = {90, 30, 330, 270, 210, 150};
        for (int k = 0; k < words.size(); k++) {
            if (words.get(k) != null) continue;
            double a = Math.toRadians(mids[k]), steps = (r[0] + r[1]) / 2.0;
            double[] o = WritLattice.uv(new Hex(0, 0));
            int half = blocks / 2;
            double cx = sx + (o[0] + Math.cos(a) * steps * WritLattice.SPACING + half) * tile;
            double cy = sy + (o[1] - Math.sin(a) * steps * WritLattice.SPACING + half) * tile;
            scratch(c, cx, cy, tile * 0.32);
        }
    }

    /** A word scratched out of the stone: a knot of hatching where it was. */
    private static void scratch(Canvas c, double cx, double cy, double r) {
        for (int i = -2; i <= 2; i++) {
            double o = i * r / 2.5;
            Draw.line(c, cx - r + o, cy - r, cx + r + o, cy + r, 0xFF2C2A28, 1);
            Draw.line(c, cx + r + o, cy - r, cx - r + o, cy + r, 0xFF3A3632, 1);
        }
    }

    /**
     * A Writ Leaf: folio {@code which} of {@code kind}'s writ, bare (rings, spokes, seal, bond), with only the one lost
     * {@code word} cut in chamber {@code chamber}, on old paper.
     */
    public static void leaf(Canvas c, int x, int y, int w, int h, String kindId, int which, int chamber, String word) {
        RuneBook rb = runes.get();
        WritBook wb = writs.get();
        ModuleKind kind = ModuleKind.byId(kindId);
        if (kind == null) return;
        c.fill(x, y, x + w, y + h, 0xFFC9B58C);
        c.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFFD8C69E);
        Draw.centred(c, "rune.relicforge.name." + kind.id, x + w / 2, y + 5, 0xFF4A3A28);
        Writs.Spec full = GrandWrits.spec(kind, which, 2, false, null, List.of(), wb, rb);
        List<String> words = new ArrayList<>();
        for (int k = 0; k < full.words().size(); k++) words.add(k == chamber ? word : null);
        Writs.Spec shown = new Writs.Spec(full.seal(), full.tier(), words, -1, false, which == 0 ? List.of() : null, full.bond());
        int blocks = 7, tile = Math.max(1, Math.min((h - 22) / blocks, (w - 8) / blocks));
        int sx = x + (w - tile * blocks) / 2, sy = y + 16 + (h - 20 - tile * blocks) / 2;
        int half = blocks / 2;
        for (Stroke s : WritExample.on(shown, wb, rb, SEVEN)) {
            for (int k = 0; k + 1 < s.points().size(); k++) {
                double[] a = WritLattice.uv(s.points().get(k)), b = WritLattice.uv(s.points().get(k + 1));
                Draw.line(c, sx + (a[0] + half) * tile, sy + (a[1] + half) * tile, sx + (b[0] + half) * tile, sy + (b[1] + half) * tile,
                        0xFF3A2A1A, 1);
            }
        }
    }

    // --- drawing ---------------------------------------------------------------------------------------------

    /** A word's name: a mark's, or the rune's. */
    private static String name(String word, WritBook wb) {
        return wb.marks().containsKey(word) ? "writ.relicforge.mark." + word : "rune.relicforge.name." + word;
    }

    /** A numbered disc. */
    private static void badge(Canvas c, int cx, int cy, int n, int colour) {
        Draw.disc(c, cx, cy, 5, Draw.alpha(colour, 0.25));
        Draw.ring(c, cx, cy, 5, colour, 1);
        Draw.centred(c, "=" + n, cx + 1, cy - 4, colour);
    }

    /** Every square spot of a wall {@code blocks} wide round its middle block. */
    private static java.util.Set<WritLattice.Spot> square(int blocks) {
        java.util.Set<WritLattice.Spot> out = new java.util.LinkedHashSet<>();
        int half = blocks / 2;
        for (int a = -half; a <= half; a++) for (int b = -half; b <= half; b++) out.add(new WritLattice.Spot(a, b));
        return out;
    }

    /** The lattice's dots on a wall {@code blocks} wide, as the Writ page draws them (over the lines, so steps can be counted). */
    private static void dots(Canvas c, int sx, int sy, int blocks, int tile) {
        int half = blocks / 2, r = tile >= 28 ? 1 : 0;
        for (Hex h : WritLattice.dots(square(blocks))) {
            double[] uv = WritLattice.uv(h);
            int px = (int) Math.round(sx + (uv[0] + half) * tile), py = (int) Math.round(sy + (uv[1] + half) * tile);
            c.fill(px - r, py - r, px + 1, py + 1, DOT);
        }
    }

    /**
     * A word's shape fitted to a square cell {@code size} across, its middle on the cell's, in {@code colour}; with
     * {@code start}, a dot where it begins.
     */
    private static void glyph(Canvas c, String shape, int cx, int cy, int size, int colour, boolean start) {
        Stroke s = Stroke.draw(shape, new Hex(0, 0), 0);
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE};
        for (Hex p : s.points()) {
            double[] uv = WritLattice.uv(p);
            for (int k = 0; k < 2; k++) {
                lo[k] = Math.min(lo[k], uv[k]);
                hi[k] = Math.max(hi[k], uv[k]);
            }
        }
        double span = Math.max(hi[0] - lo[0], hi[1] - lo[1]), scale = (size - 5) / Math.max(span, 0.25);
        double ox = cx + size / 2.0 - (lo[0] + hi[0]) / 2 * scale, oy = cy + size / 2.0 - (lo[1] + hi[1]) / 2 * scale;
        for (int k = 0; k + 1 < s.points().size(); k++) {
            double[] a = WritLattice.uv(s.points().get(k)), b = WritLattice.uv(s.points().get(k + 1));
            Draw.line(c, ox + a[0] * scale, oy + a[1] * scale, ox + b[0] * scale, oy + b[1] * scale, 0xFF000000 | colour, size >= 24 ? 2 : 1);
        }
        if (start) {
            double[] at = WritLattice.uv(s.points().get(0));
            Draw.disc(c, ox + at[0] * scale, oy + at[1] * scale, size >= 24 ? 2 : 1.5, Draw.TEXT);
        }
    }

    /** A wall {@code blocks} wide and high, each block its own patch of stone, the seams between them showing. */
    private static void wall(Canvas c, int sx, int sy, int blocks, int tile) {
        for (int i = 0; i < blocks; i++) {
            for (int j = 0; j < blocks; j++) {
                int n = (int) ((i * 73 + j * 151 + 17) * 2654435761L >>> 28) & 15;
                int g = 0x62 + n * 2;
                c.fill(sx + i * tile, sy + j * tile, sx + (i + 1) * tile, sy + (j + 1) * tile, 0xFF000000 | g << 16 | g << 8 | g);
                c.fill(sx + i * tile, sy + j * tile, sx + (i + 1) * tile, sy + j * tile + 1, 0x40000000);
                c.fill(sx + i * tile, sy + j * tile, sx + i * tile + 1, sy + (j + 1) * tile, 0x40000000);
            }
        }
        Draw.outline(c, sx - 1, sy - 1, tile * blocks + 2, tile * blocks + 2, Draw.FRAME);
    }

    /** A writ's line one pixel wide, for a small picture. */
    private static void thin(Canvas c, Stroke s, int sx, int sy, int blocks, int tile, int argb) {
        int half = blocks / 2;
        for (int k = 0; k + 1 < s.points().size(); k++) {
            double[] a = WritLattice.uv(s.points().get(k)), b = WritLattice.uv(s.points().get(k + 1));
            Draw.line(c, sx + (a[0] + half) * tile, sy + (a[1] + half) * tile, sx + (b[0] + half) * tile, sy + (b[1] + half) * tile, argb, 1);
        }
    }

    /** {@code part} of a writ's line on a wall whose middle block is the anchor; lit in {@code colour} (0 for bare stone). */
    private static void line(Canvas c, Stroke s, int sx, int sy, int blocks, int tile, float part, int colour, boolean awl) {
        int half = blocks / 2;
        int segs = s.points().size() - 1;
        double upto = part * segs;
        for (int k = 0; k < segs && k < upto; k++) {
            double[] a = WritLattice.uv(s.points().get(k)), b = WritLattice.uv(s.points().get(k + 1));
            double f = Math.min(1, upto - k);
            double ax = sx + (a[0] + half) * tile, ay = sy + (a[1] + half) * tile;
            double bx = sx + (a[0] + (b[0] - a[0]) * f + half) * tile, by = sy + (a[1] + (b[1] - a[1]) * f + half) * tile;
            groove(c, ax, ay, bx, by, colour);
            if (awl && k + 1 >= upto) Draw.cursor(c, (int) bx, (int) by, true);
        }
    }

    private static void groove(Canvas c, double ax, double ay, double bx, double by, int colour) {
        Draw.line(c, ax, ay + 1, bx, by + 1, 0xFFB4B0A8, 1);
        Draw.line(c, ax, ay, bx, by, 0xFF2C2A28, 2);
        if (colour != 0) Draw.line(c, ax, ay, bx, by, 0xFF000000 | colour, 1);
    }
}
