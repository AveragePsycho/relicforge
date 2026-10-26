package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * The Writ Stencil (design automation/writ-language, "Stencils: memory saves materials, it never gates"): it remembers
 * every glyph its holder has cut by hand, and on the Writ page stamps one into a cell for a charge of its ink, or shows a
 * guttering glyph's shape to trace. A stamped glyph runs on a quarter more ink than one cut by hand (hand cuts are 20%
 * cheaper) and never joins a ligature. Pure.
 */
public final class WritStencil {
    private WritStencil() {}

    /** Charges a full Stencil holds (a Common shard fills it). */
    public static final int INK = 16;
    /** What a stamped glyph's ink is multiplied by. */
    public static final double STAMP = 1.25;
    /** Glyphs to a row of the palette. */
    public static final int PER_ROW = 10;

    /** One glyph on the palette: the word it reads as, and the stroke it stamps. */
    public record Entry(String word, Stroke stroke, Glyph glyph) {}

    /** The stroke of {@code shape}, drawn about the slate's middle. */
    public static Stroke stroke(String shape) {
        Stroke s = Stroke.draw(shape, new Hex(0, 0), 0);
        double su = 0, sv = 0;
        for (Hex h : s.points()) {
            double[] uv = Slate.uv(h);
            su += uv[0];
            sv += uv[1];
        }
        su = su / s.points().size() - 0.5;
        sv = sv / s.points().size() - 0.5;
        return Stroke.draw(shape, Hex.nearest(-su, -sv, Slate.SPACING), 0);
    }

    /**
     * The palette for {@code kind}'s writ at frame tier {@code tier}: each word in {@code known} that reads as a glyph there
     * the frame can read, verbs before marks and numerals.
     */
    public static List<Entry> palette(Collection<String> known, ModuleKind kind, int tier, WritBook book, RuneBook runes) {
        List<Entry> out = new ArrayList<>();
        for (String word : known) {
            String shape = book.shape(word, runes);
            if (shape == null) continue;
            Stroke st = stroke(shape);
            if (st.problem() != null || !Slate.fits(st)) continue;
            Glyph g = book.glyph(st, kind, runes);
            if (g == null || g.tier() > tier || !word.equals(g.word())) continue;
            out.add(new Entry(word, st, g));
        }
        out.sort(Comparator.comparing((Entry e) -> e.glyph().op().ordinal()).thenComparing(e -> e.glyph().arg()).thenComparing(Entry::word));
        return out;
    }
}
