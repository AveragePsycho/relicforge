package com.jams.relicforge.core.guide.demo;

import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.WritBook;
import com.jams.relicforge.core.rune.works.WritScene;
import com.jams.relicforge.core.rune.works.Writs;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * rf795 (Jams 2026-11-09): the lines Ponder's identify mode adds under a carved block's name, as lang keys: each rune's
 * name and what it does, and for a writ the glyph under the cursor (name, grade, what it does, why it's dark or cracked),
 * or the glyphs on the block in reading order when the cursor is between cells.
 */
public final class InspectText {
    private InspectText() {}

    /** How a line is shown: a name, a grade, plain text, a warning, a faint list. */
    public enum Kind { NAME, GRADE, TEXT, WARN, LIST }

    /** One line: a lang key, its arguments (lang keys too, or text after "="), and how it's shown. */
    public record Line(String key, List<String> args, Kind kind) {
        static Line of(String key, Kind kind, String... args) {
            return new Line(key, List.of(args), kind);
        }
    }

    static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI"};

    /** The lines for a carved face: each rune (the one nearest the cursor with what it does), then its grooves' word. */
    public static List<Line> face(List<Stroke> strokes, int near, String word, RuneBook runes) {
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < strokes.size(); i++) {
            RuneDef r = runes.read(strokes.get(i));
            if (r == null) continue;
            out.add(Line.of(runeName(r.id()), i == near || strokes.size() == 1 ? Kind.NAME : Kind.LIST));
            if (i == near || strokes.size() == 1) out.add(Line.of(runeDoes(r), Kind.TEXT));
        }
        if (word != null) {
            if (word.startsWith("num_")) {
                out.add(Line.of("glyph.relicforge." + word, Kind.NAME));
                out.add(Line.of("glyph.relicforge.does.port_num", Kind.TEXT));
            } else {
                RuneDef r = runes.get(word);
                if (r != null) {
                    out.add(Line.of(runeName(r.id()), Kind.NAME));
                    out.add(Line.of(runeDoes(r), Kind.TEXT));
                }
            }
        }
        return out;
    }

    /**
     * The lines for a writ: the glyph in cell {@code cell} of {@code cells} (as WritScene encodes them), or with no cell
     * (-1), the glyphs on the block face holding wall spot (u, v), in reading order.
     */
    public static List<Line> writ(String cells, int cell, double u, double v, RuneBook runes, WritBook writs) {
        List<WritScene.Cell> all = WritScene.cells(cells);
        ModuleKind kind = kind(all, runes);
        List<Line> out = new ArrayList<>();
        if (cell >= 0 && cell < all.size()) {
            WritScene.Cell c = all.get(cell);
            Glyph g = kind == null ? null : writs.glyph(c.stroke(), kind, runes);
            if (g == null) {
                out.add(Line.of("glyph.relicforge.inspect.scratch", Kind.NAME));
                out.add(Line.of("glyph.relicforge.state.scratch", Kind.WARN));
                return out;
            }
            out.add(name(g, Kind.NAME));
            if (g.op() != Glyph.Op.SEAL) out.add(Line.of("glyph.relicforge.tier." + Math.max(0, Math.min(3, g.tier())), Kind.GRADE));
            out.add(Line.of(does(g), Kind.TEXT));
            if (c.mark() == Writs.CRACKED) out.add(Line.of("glyph.relicforge.state.cracked", Kind.WARN));
            return out;
        }
        out.add(Line.of("glyph.relicforge.inspect.writ", Kind.NAME));
        double bu = Math.floor(u), bv = Math.floor(v);
        for (WritScene.Cell c : order(all)) {
            double[] k = c.corner();
            if (Math.floor(k[0]) != bu || Math.floor(k[1]) != bv) continue;
            Glyph g = kind == null ? null : writs.glyph(c.stroke(), kind, runes);
            out.add(g == null ? Line.of("glyph.relicforge.inspect.scratch", Kind.LIST) : name(g, Kind.LIST));
        }
        return out;
    }

    /** The machine a writ belongs to: the one whose rune its seal cell carries. */
    static ModuleKind kind(List<WritScene.Cell> cells, RuneBook runes) {
        for (WritScene.Cell c : cells) {
            if (c.look() != 's') continue;
            String shape = c.stroke().canonical();
            for (ModuleKind k : ModuleKind.values()) {
                RuneDef seal = Writs.seal(k, runes);
                if (seal != null && Stroke.canonical(seal.shape()).equals(shape)) return k;
            }
        }
        return null;
    }

    /** Cells top row first, left to right, as a reader goes over a block. */
    static List<WritScene.Cell> order(List<WritScene.Cell> cells) {
        List<WritScene.Cell> out = new ArrayList<>(cells);
        out.sort((a, b) -> a.row() != b.row() ? Integer.compare(a.row(), b.row()) : Integer.compare(a.col(), b.col()));
        return out;
    }

    /** A glyph's name: Seal, Deed I (the deed's rune), Take, Give, or its own. */
    static Line name(Glyph g, Kind kind) {
        return switch (g.op()) {
            case SEAL -> Line.of("glyph.relicforge.inspect.seal", kind, runeName(g.word()));
            case DEED -> Line.of("glyph.relicforge.inspect.deed", kind, "=" + ROMAN[Math.min(g.arg(), ROMAN.length - 1)], runeName(g.word()));
            case TAKE -> Line.of("glyph.relicforge.inspect.take", kind);
            case GIVE -> Line.of("glyph.relicforge.inspect.give", kind);
            default -> Line.of(com.jams.relicforge.core.rune.works.WritPage.name(g.op(), g.word()), kind);
        };
    }

    /** What a glyph does: one line per op, marks by what reads them. */
    public static String does(Glyph g) {
        if (g.op() == Glyph.Op.MARK) {
            if (g.of() != null && Glyph.SOURCES.contains(g.of())) return "glyph.relicforge.does.mark_source";
            if (g.of() != null && Glyph.KINDS.contains(g.of())) return "glyph.relicforge.does.mark_kind";
            return "glyph.relicforge.does.mark_element";
        }
        return "glyph.relicforge.does." + g.op().name().toLowerCase(Locale.ROOT);
    }

    static String runeName(String id) {
        return "rune.relicforge.name." + id;
    }

    /** What a rune does, as the rune table says it: its clause's line. */
    public static String runeDoes(RuneDef r) {
        return "rune.relicforge." + r.clause().id() + "." + r.id();
    }
}
