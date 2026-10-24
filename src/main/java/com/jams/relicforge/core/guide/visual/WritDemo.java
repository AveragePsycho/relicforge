package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.FrameGlyphs;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.WritBook;
import com.jams.relicforge.core.rune.works.WritExample;
import com.jams.relicforge.core.rune.works.WritLattice;
import com.jams.relicforge.core.rune.works.Writs;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Writs (design automation/inscriptions/writs-design.md), as the Smith's Guide shows them: no labels, only the writ.
 * {@link #CUTTING}: a Tempered Crusher's writ cut line by line across a 5-wide wall of stone, then lit from the seal
 * out. {@link #MODULES}: every module's writ in turn, Crude, Tempered and Resonant side by side. {@link #MARKS}: the
 * writ's own marks, a frame's tier and the elements, each named under the mouse. Every writ drawn is one
 * {@link WritExample} makes, which WritTest reads back whole.
 */
public final class WritDemo extends Anim {
    public static final int CUTTING = 0, MODULES = 1, MARKS = 2;
    private static volatile Supplier<RuneBook> runes = RuneBook::new;
    private static volatile Supplier<WritBook> writs = () -> WritBook.EMPTY;
    private static final int LINE = 7, LIGHT = 3, HOLD = 70, PER_MODULE = 80;

    /** Where the shipped words come from (RelicContent in game, the shipped files in a preview). */
    public static void source(Supplier<RuneBook> r, Supplier<WritBook> w) {
        runes = r;
        writs = w;
    }

    private final int mode;

    public WritDemo(int mode) {
        this.mode = mode;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        RuneBook rb = runes.get();
        WritBook wb = writs.get();
        if (wb.marks().isEmpty()) return;
        switch (mode) {
            case CUTTING -> cutting(c, x, y, w, h, partial, rb, wb);
            case MODULES -> modules(c, x, y, w, h, partial, rb, wb);
            default -> marks(c, x, y, w, h, rb, wb);
        }
    }

    private void cutting(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        Writs.Spec spec = Writs.Spec.of(ModuleKind.CRUSH, 1, "fire", wb, rb);
        List<Stroke> writ = WritExample.of(spec, wb, rb);
        int n = writ.size(), round = n * LINE + n * LIGHT + HOLD;
        float t = time(partial) % round;
        float drawn = Math.min(n, t / LINE), lit = Math.max(0, (t - n * LINE) / LIGHT);
        int blocks = 5, tile = (h - 8) / blocks;
        int sx = x + (w - tile * blocks) / 2, sy = y + (h - tile * blocks) / 2;
        wall(c, sx, sy, blocks, tile);
        for (int i = 0; i < n; i++) {
            float part = Math.min(1, drawn - i);
            if (part <= 0) break;
            int colour = i < lit ? FrameGlyphs.colour(ModuleKind.CRUSH) : 0;
            line(c, writ.get(i), sx, sy, blocks, tile, part, colour, part < 1);
        }
    }

    private void modules(Canvas c, int x, int y, int w, int h, float partial, RuneBook rb, WritBook wb) {
        List<ModuleKind> kinds = new ArrayList<>(ModuleKind.ordinary());
        ModuleKind kind = kinds.get((int) (time(partial) / PER_MODULE) % kinds.size());
        int top = y + 13;
        Draw.centred(c, "rune.relicforge.name." + kind.id, x + w / 2, y + 2, Draw.TEXT);
        int[] blocks = {3, 5, 7};
        // Room under the walls for the tier names, whatever height the page is given.
        int tile = Math.max(1, Math.min((h - 13 - 12) / 7, (w - 16) / 15));
        int total = tile * 15 + 8, cx = x + (w - total) / 2;
        for (int tier = 0; tier <= 2; tier++) {
            Writs.Spec spec = Writs.Spec.of(kind, tier, null, wb, rb);
            int b = blocks[tier], sx = cx, sy = top + (tile * 7 - tile * b) / 2;
            wall(c, sx, sy, b, tile);
            for (Stroke s : WritExample.of(spec, wb, rb)) line(c, s, sx, sy, b, tile, 1, FrameGlyphs.colour(kind), false);
            Draw.centred(c, "works.relicforge.tier." + tier, sx + b * tile / 2, top + tile * 7 + 1, Draw.MUTED);
            cx += b * tile + 4;
        }
    }

    private void marks(Canvas c, int x, int y, int w, int h, RuneBook rb, WritBook wb) {
        List<WritBook.Mark> shown = new ArrayList<>();
        for (WritBook.Mark m : wb.marks().values()) if (!m.mark().equals("rank")) shown.add(m);
        int cols = 8, cell = Math.min(w / cols, (h - 2) / ((shown.size() + cols - 1) / cols));
        for (int i = 0; i < shown.size(); i++) {
            WritBook.Mark m = shown.get(i);
            int cx = x + (w - cols * cell) / 2 + (i % cols) * cell, cy = y + 2 + (i / cols) * cell;
            Draw.box(c, cx + 1, cy + 1, cell - 2, cell - 2, 0xFF6E6A64, Draw.EDGE);
            Stroke s = Stroke.draw(m.shape(), new Hex(0, 0), 0);
            // Fitted to its stone: its middle on the stone's, a step a fifth of the stone.
            double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE};
            for (Hex p : s.points()) {
                double[] uv = WritLattice.uv(p);
                for (int k = 0; k < 2; k++) {
                    lo[k] = Math.min(lo[k], uv[k]);
                    hi[k] = Math.max(hi[k], uv[k]);
                }
            }
            double span = Math.max(hi[0] - lo[0], hi[1] - lo[1]), scale = (cell - 10) / Math.max(span, 0.25);
            double ox = cx + cell / 2.0 - (lo[0] + hi[0]) / 2 * scale, oy = cy + cell / 2.0 - (lo[1] + hi[1]) / 2 * scale;
            for (int k = 0; k + 1 < s.points().size(); k++) {
                double[] a = WritLattice.uv(s.points().get(k)), b = WritLattice.uv(s.points().get(k + 1));
                groove(c, ox + a[0] * scale, oy + a[1] * scale, ox + b[0] * scale, oy + b[1] * scale, m.mark().equals("element") ? Draw.EMBER : Draw.WARN);
            }
            double[] start = WritLattice.uv(s.points().get(0));
            Draw.disc(c, ox + start[0] * scale, oy + start[1] * scale, 1.5, Draw.TEXT);
            c.tip(cx, cy, cell, cell, "writ.relicforge.mark." + m.id());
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
