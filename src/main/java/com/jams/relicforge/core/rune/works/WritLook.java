package com.jams.relicforge.core.rune.works;

import java.util.ArrayList;
import java.util.List;

/**
 * How a writ-language writ looks in the world (design automation/writ-language/previews p3 to p9), as plain shapes in wall
 * units so the game (client.rune.WritFx) and the offline preview (tools/writ_preview) draw the same thing. Each cell's glyph
 * sits in its cartouche as on the Writ page (GlyphArt): a dark inset, a ring, ticks round it; where the quill went last cycle
 * the ring and glyph burn full bright with a soft glow, where it didn't they're cold and take the world's light. Pure.
 */
public final class WritLook {
    private WritLook() {}

    /**
     * What a shape is drawn as: {@code BASE} blended and lit by the world (dark at night), {@code BRIGHT} blended at full
     * brightness (a lit glyph glows in the dark but lights nothing round it), {@code GLOW} a soft additive halo.
     */
    public enum Layer { BASE, BRIGHT, GLOW }

    /** How much of a writ is drawn: its grooves alone, its cartouches and glow, or everything down to the ticks and sparks. */
    public enum Detail { GROOVES, NEAR, FULL }

    /** The writVfx client setting. */
    public enum Setting { OFF, LOW, FULL }

    /** Everything within this many blocks; cartouches and glow out to {@link #GLOW_RANGE}; grooves alone past that. */
    public static final double FULL_RANGE = 16, GLOW_RANGE = 32;

    /** Fill and ring colours: a cell the quill didn't reach this cycle is cold, one it can't read rust, heat white. */
    public static final int ICY = 0x7FA6C4, DARK = 0x4A4238, CRACKED = 0x6E2A1E, RUST = 0x8E3A2A, GUTTER = 0xFFB060, HOT = 0xFFF4E2,
            EMBER = 0xFF8A3C, BEAD = 0xFFF2D8;

    /**
     * One shape of the writ: its layer, the shape in wall units, the cell it belongs to (its index in the scene's cells, to
     * light it by its block), whether it's fine detail (ticks: drawn up close only), and whether it flickers (a guttering word).
     */
    public record Part(Layer layer, GlyphArt.Prim prim, int cell, boolean fine, boolean flicker) {}

    public static Detail detail(double dist, Setting setting) {
        if (setting == Setting.OFF || dist > GLOW_RANGE) return Detail.GROOVES;
        return dist > FULL_RANGE || setting == Setting.LOW ? Detail.NEAR : Detail.FULL;
    }

    /** Whether {@code part} is drawn at {@code detail}. */
    public static boolean shows(Part part, Detail detail) {
        return detail == Detail.FULL || detail == Detail.NEAR && !part.fine();
    }

    /** The colour a glyph's groove is filled with by how it read (0: left bare). */
    public static int fill(int mark, int colour) {
        return switch (mark) {
            case Writs.LIT -> colour & 0xFFFFFF;
            case Writs.DIM -> ICY;
            case Writs.CRACKED -> CRACKED;
            case Writs.GUTTER -> GUTTER;
            case Writs.HOT -> HOT;
            default -> 0;
        };
    }

    /** Whether a groove filled for {@code mark} burns at full brightness. */
    public static boolean bright(int mark) {
        return mark == Writs.LIT || mark == Writs.GUTTER || mark == Writs.HOT;
    }

    /** Every cell's cartouche and glow, in drawing order (each layer drawn in the order given). */
    public static List<Part> parts(List<WritScene.Cell> cells, int colour) {
        List<Part> out = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) cell(out, i, cells.get(i), colour & 0xFFFFFF);
        return out;
    }

    private static void cell(List<Part> out, int i, WritScene.Cell c, int colour) {
        boolean bright = c.lit(), flicker = c.mark() == Writs.GUTTER;
        char look = c.mark() == Writs.CRACKED ? 'd' : c.look();
        int ring = switch (c.mark()) {
            case Writs.LIT -> colour;
            case Writs.GUTTER -> GUTTER;
            case Writs.HOT -> HOT;
            case Writs.DIM -> ICY;
            case Writs.CRACKED -> RUST;
            default -> look == 'x' ? 0x6E665A : DARK;
        };
        double[] at = c.corner(), mid = c.centre();
        double span = c.span();
        int glow = c.mark() == Writs.HOT ? EMBER : ring;
        if (bright) {
            // A soft glow round the whole cartouche, under its ring.
            out.add(new Part(Layer.GLOW, new GlyphArt.Disc(mid[0], mid[1], span * (c.mark() == Writs.HOT ? 0.85 : 0.7), GlyphArt.alpha(glow, 0x58)), i, false, flicker));
        }
        for (GlyphArt.Prim p : GlyphArt.frame(look, at[0], at[1], span, 0xFF000000 | ring, span * 0.03)) {
            int a = argb(p) >>> 24;
            if (p instanceof GlyphArt.Disc d && d.argb() == GlyphArt.INSET) {
                out.add(new Part(Layer.BASE, new GlyphArt.Disc(d.cx(), d.cy(), d.r(), GlyphArt.alpha(GlyphArt.INSET, 0xB0)), i, false, false));
            } else if (a == 0x30) {
                // The ring's own halo: a glow where it's lit, nothing where it's cold.
                if (bright) out.add(new Part(Layer.GLOW, p, i, false, flicker));
            } else {
                // The ring itself (opaque) and its ticks (fainter, fine detail).
                out.add(new Part(bright ? Layer.BRIGHT : Layer.BASE, p, i, a < 0xFF, bright && flicker));
            }
        }
        if (!bright) return;
        // The glyph's glow along its groove, and a bead where its stroke begins.
        List<double[]> dots = c.dots();
        double w = span * 0.16;
        for (int k = 0; k + 1 < dots.size(); k++) {
            double[] p = dots.get(k), q = dots.get(k + 1);
            out.add(new Part(Layer.GLOW, new GlyphArt.Line(p[0], p[1], q[0], q[1], w, GlyphArt.alpha(glow, 0x90)), i, false, flicker));
        }
        double[] first = dots.get(0);
        out.add(new Part(Layer.BRIGHT, new GlyphArt.Disc(first[0], first[1], span * 0.045, 0xFF000000 | BEAD), i, false, flicker));
    }

    public static int argb(GlyphArt.Prim p) {
        if (p instanceof GlyphArt.Line l) return l.argb();
        if (p instanceof GlyphArt.Disc d) return d.argb();
        return ((GlyphArt.Annulus) p).argb();
    }
}
