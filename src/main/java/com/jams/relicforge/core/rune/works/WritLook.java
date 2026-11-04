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
            case Writs.BLOT -> BLOT_INK;
            default -> 0;
        };
    }

    /** P14b: a blot's smear, dark ink soaked into the stone round the groove. */
    public static final int BLOT_INK = 0x1C1410;

    /**
     * P14b (writs §6): a blot drawn as a dark smear rather than a plain groove: each stroke fattened by copies a little
     * to either side of it, across its run. Segments are (u0, v0, u1, v1, mark) on the face.
     */
    public static List<double[]> smear(List<double[]> segs) {
        List<double[]> out = new ArrayList<>();
        for (double[] s : segs) {
            double du = s[2] - s[0], dv = s[3] - s[1], len = Math.hypot(du, dv);
            if (len < 1e-6) continue;
            double nu = -dv / len, nv = du / len;
            for (double k : new double[] {-0.045, -0.022, 0, 0.022, 0.045}) {
                // Ragged ends: the outer copies stop short.
                double trim = Math.abs(k) > 0.03 ? 0.18 : 0.05;
                out.add(new double[] {clamp01(s[0] + nu * k + du * trim), clamp01(s[1] + nv * k + dv * trim),
                        clamp01(s[2] + nu * k - du * trim), clamp01(s[3] + nv * k - dv * trim), s.length > 4 ? s[4] : Writs.BLOT});
            }
        }
        return out;
    }

    /**
     * P14b: hairline cracks over a wrong word: a short zig-zag that runs off each cracked stroke at a slant, seeded by
     * the stroke so it holds still frame to frame.
     */
    public static List<double[]> cracks(List<double[]> segs) {
        List<double[]> out = new ArrayList<>();
        for (double[] s : segs) {
            double du = s[2] - s[0], dv = s[3] - s[1], len = Math.hypot(du, dv);
            if (len < 1e-6) continue;
            double nu = -dv / len, nv = du / len;
            long seed = Double.doubleToLongBits(s[0] * 31 + s[1] * 17 + s[2] * 7 + s[3]);
            double side = (seed & 1) == 0 ? 1 : -1;
            double u = s[0] + du * 0.5, v = s[1] + dv * 0.5;
            for (int i = 0; i < 3; i++) {
                double step = 0.05 + ((seed >>> (8 + i * 4)) & 7) * 0.006;
                double along = (i % 2 == 0 ? 0.4 : -0.3) * step;
                double nu2 = u + nu * step * side + du / len * along, nv2 = v + nv * step * side + dv / len * along;
                out.add(new double[] {clamp01(u), clamp01(v), clamp01(nu2), clamp01(nv2), Writs.CRACKED});
                u = nu2;
                v = nv2;
            }
        }
        return out;
    }

    private static double clamp01(double x) {
        return Math.max(0, Math.min(1, x));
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
        if (c.mark() == Writs.HOT) heat(out, i, c);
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

    // --- the thread: where the quill went --------------------------------------------------------------------------

    /** The thread's width, in blocks, before its flask's grade widens it (WritPage.threadWidth). */
    public static final double THREAD = 0.024;

    /**
     * The quill's last path as a glowing thread (p3, p5): from cell to cell along the wall, coloured by the flask it carried
     * (WritPage.thread), running between the cartouches rather than over their glyphs, with a small diamond where it turns
     * on a blank cell. A Gate's hop isn't drawn here. Each stretch is drawn once, in the colour it last ran.
     */
    public static List<Part> thread(List<WritScene.Cell> cells, List<WritScene.Beat> path, int colour) {
        return thread(cells, path, colour, null);
    }

    /**
     * {@link #thread} in a dialect's hand (p6): a water writ's thread runs in waves, a lightning writ's zigzags and leaps
     * two cells a beat. Whatever the dialect, a Gate's hop is a dotted arc between its mouths (p4); a void writ's is
     * mirrored, an arc each side, in the void's violet.
     */
    public static List<Part> thread(List<WritScene.Cell> cells, List<WritScene.Beat> path, int colour, String dialect) {
        List<Part> out = new ArrayList<>();
        int reach = "lightning".equals(dialect) ? 2 : 1;
        java.util.Map<String, double[]> runs = new java.util.LinkedHashMap<>(), hops = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < path.size(); i++) {
            WritScene.Beat a = path.get(i), b = path.get(i + 1);
            String key = Math.min(a.u(), b.u()) + "," + Math.min(a.v(), b.v()) + "," + Math.max(a.u(), b.u()) + "," + Math.max(a.v(), b.v());
            java.util.Map<String, double[]> into = a.stepsTo(b, reach) ? runs : hops;
            into.remove(key);
            into.put(key, new double[] {a.u(), a.v(), b.u(), b.v(), b.grade(), b.cool()});
        }
        for (double[] r : runs.values()) {
            double[] cut = clear(cells, r[0], r[1], r[2], r[3]);
            if (cut == null) continue;
            int grade = (int) r[4];
            int c = WritPage.thread(grade, r[5], colour);
            double w = THREAD * WritPage.threadWidth(grade);
            List<double[]> pts = shape(cut, dialect);
            for (int k = 0; k + 1 < pts.size(); k++) {
                double[] p = pts.get(k), q = pts.get(k + 1);
                out.add(new Part(Layer.GLOW, new GlyphArt.Line(p[0], p[1], q[0], q[1], w * 5, GlyphArt.alpha(c, 0x70)), -1, false, false));
            }
            for (int k = 0; k + 1 < pts.size(); k++) {
                double[] p = pts.get(k), q = pts.get(k + 1);
                out.add(new Part(Layer.BRIGHT, new GlyphArt.Line(p[0], p[1], q[0], q[1], w, 0xE0000000 | c), -1, false, false));
            }
        }
        for (double[] h : hops.values()) {
            boolean isVoid = "void".equals(dialect);
            int c = isVoid ? VOID : WritPage.thread((int) h[4], h[5], colour);
            for (int side : isVoid ? new int[] {1, -1} : new int[] {1}) out.addAll(arc(cells, h, side, c));
        }
        // Diamonds where the path turns on a blank cell, the way the Writ page marks a junction.
        for (int i = 1; i + 1 < path.size(); i++) {
            WritScene.Beat a = path.get(i - 1), m = path.get(i), b = path.get(i + 1);
            if (!a.stepsTo(m) || !m.stepsTo(b) || at(cells, m.u(), m.v()) != null) continue;
            double tu = (m.u() - a.u()) * (b.v() - m.v()) - (m.v() - a.v()) * (b.u() - m.u());
            if (Math.abs(tu) < 1e-9) continue;
            int c = WritPage.thread(m.grade(), m.cool(), colour);
            double k = THREAD * 2.2;
            out.add(new Part(Layer.BRIGHT, new GlyphArt.Line(m.u() - 1e-4, m.v() - 1e-4, m.u() + 1e-4, m.v() + 1e-4, k, 0xFF000000 | c), -1, true, false));
        }
        return out;
    }

    /** A void writ's violet. */
    public static final int VOID = 0xB07CFF;

    /** A stretch of thread from {cut}'s one end to its other as a dialect draws it: straight, in waves, or zigzag. */
    static List<double[]> shape(double[] cut, String dialect) {
        List<double[]> out = new ArrayList<>();
        double du = cut[2] - cut[0], dv = cut[3] - cut[1], len = Math.hypot(du, dv);
        double nu = -dv / len, nv = du / len;
        if ("water".equals(dialect)) {
            int n = Math.max(4, (int) Math.round(len / 0.03));
            for (int k = 0; k <= n; k++) {
                double t = k / (double) n, off = Math.sin(t * len / 0.5 * Math.PI * 2) * 0.02 * Math.sin(Math.PI * t);
                out.add(new double[] {cut[0] + du * t + nu * off, cut[1] + dv * t + nv * off});
            }
        } else if ("lightning".equals(dialect)) {
            int n = Math.max(3, (int) Math.round(len / 0.08));
            long seed = Double.doubleToLongBits(cut[0] * 31 + cut[1] * 17 + cut[2] * 7 + cut[3]);
            for (int k = 0; k <= n; k++) {
                double t = k / (double) n;
                seed = seed * 6364136223846793005L + 1442695040888963407L;
                double off = k == 0 || k == n ? 0 : (k % 2 == 0 ? 1 : -1) * (0.025 + ((seed >>> 40) & 255) / 255.0 * 0.03);
                out.add(new double[] {cut[0] + du * t + nu * off, cut[1] + dv * t + nv * off});
            }
        } else {
            out.add(new double[] {cut[0], cut[1]});
            out.add(new double[] {cut[2], cut[3]});
        }
        return out;
    }

    /** A Gate's hop {from u, v, to u, v} as a dotted arc bowed to {@code side}, out of the cartouches at its ends. */
    static List<Part> arc(List<WritScene.Cell> cells, double[] h, int side, int colour) {
        List<Part> out = new ArrayList<>();
        double du = h[2] - h[0], dv = h[3] - h[1], len = Math.hypot(du, dv);
        if (len < 1e-6) return out;
        double cu = (h[0] + h[2]) / 2 - dv / len * len * 0.3 * side, cv = (h[1] + h[3]) / 2 + du / len * len * 0.3 * side;
        int n = (int) Math.max(6, Math.round(len * 1.3 / 0.07));
        for (int k = 1; k < n; k++) {
            double t = k / (double) n, a = (1 - t) * (1 - t), b = 2 * (1 - t) * t, c = t * t;
            double u = a * h[0] + b * cu + c * h[2], v = a * h[1] + b * cv + c * h[3];
            WritScene.Cell in = at(cells, u, v);
            if (in != null) {
                double[] m = in.centre();
                if (Math.hypot(u - m[0], v - m[1]) < ring(in)) continue;
            }
            out.add(new Part(Layer.BRIGHT, new GlyphArt.Disc(u, v, 0.014, 0xFF000000 | colour), -1, false, false));
            out.add(new Part(Layer.GLOW, new GlyphArt.Disc(u, v, 0.05, GlyphArt.alpha(colour, 0x50)), -1, true, false));
        }
        return out;
    }

    /** A dialect's colour for its particles (fire's embers, water's drops...), or {@code fallback} for none. */
    public static int dialectColour(String dialect, int fallback) {
        if (dialect == null) return fallback;
        return switch (dialect) {
            case "fire" -> 0xFF7A30;
            case "water" -> 0x4FA8FF;
            case "lightning" -> 0xBFE6FF;
            case "void" -> VOID;
            case "ice" -> 0xBFEFFF;
            case "earth" -> 0xA08060;
            case "verdant" -> 0x7CD25A;
            case "necrotic" -> 0x8FBF7A;
            case "blood" -> 0xC02030;
            case "psychic" -> 0xE07CFF;
            case "spatial" -> 0x7CE0FF;
            default -> fallback;
        };
    }

    // --- sound: what the bead's run sounds like ----------------------------------------------------------------

    /**
     * The sounds the bead makes between {@code from} and {@code to} (seconds), in order (ModSounds juice names): setting
     * off from the seal, then each beat it arrives on by what happened there (a take's pluck, a deed's thunk, a give's
     * clunk, a Gate's whoosh, a Ring's bell), else a tick.
     */
    public static List<String> sounds(List<WritScene.Beat> path, double from, double to) {
        List<String> out = new ArrayList<>();
        if (path.size() < 2 || to <= from || to - from > 1) return out;
        double len = path.size() + REST;
        double a = from * BEATS, b = to * BEATS;
        for (double k = Math.floor(a) + 1; k <= b; k++) {
            int beat = (int) (((k % len) + len) % len);
            if (beat >= path.size()) continue;
            out.add(beat == 0 ? "writ_cycle" : sound(path.get(beat)));
        }
        return out;
    }

    static String sound(WritScene.Beat b) {
        if (b.note() == null) return "writ_tick";
        return switch (b.note()) {
            case "took", "fetched" -> "writ_take";
            case "worked" -> "writ_deed";
            case "gave" -> "writ_give";
            case "gate", "blinked" -> "writ_gate";
            case "rang" -> "writ_ring";
            default -> "writ_tick";
        };
    }

    /** The cell whose cartouche wall point (u, v) is in the middle of, or null. */
    static WritScene.Cell at(List<WritScene.Cell> cells, double u, double v) {
        for (WritScene.Cell c : cells) {
            double[] k = c.corner();
            if (u >= k[0] && u < k[0] + c.span() && v >= k[1] && v < k[1] + c.span()) return c;
        }
        return null;
    }

    /** The radius of a cell's cartouche ring (GlyphArt.frame). */
    static double ring(WritScene.Cell c) {
        return c.span() * 0.46;
    }

    /** The stretch from (u0, v0) to (u1, v1) with its ends drawn back out of any cartouche they start or stop in; null if nothing's left. */
    static double[] clear(List<WritScene.Cell> cells, double u0, double v0, double u1, double v1) {
        double len = Math.hypot(u1 - u0, v1 - v0), t0 = 0, t1 = 1;
        WritScene.Cell a = at(cells, u0, v0), b = at(cells, u1, v1);
        if (a != null) {
            double[] m = a.centre();
            t0 = Math.max(t0, (ring(a) + Math.hypot(u0 - m[0], v0 - m[1])) / len);
        }
        if (b != null) {
            double[] m = b.centre();
            t1 = Math.min(t1, 1 - (ring(b) + Math.hypot(u1 - m[0], v1 - m[1])) / len);
        }
        if (t1 - t0 < 0.02) return null;
        return new double[] {u0 + (u1 - u0) * t0, v0 + (v1 - v0) * t0, u0 + (u1 - u0) * t1, v0 + (v1 - v0) * t1};
    }

    /**
     * Ligatures (p7): where one glyph's groove runs on into its neighbour's, two short bars across the gap between their
     * rings, like an equals sign, in the first glyph's ring colour.
     */
    public static List<Part> ligatures(List<WritScene.Cell> cells, int colour) {
        List<Part> out = new ArrayList<>();
        java.util.Map<Long, com.jams.relicforge.core.rune.Stroke> strokes = new java.util.LinkedHashMap<>();
        java.util.Map<Long, Integer> index = new java.util.HashMap<>();
        java.util.Set<Long> joinable = new java.util.HashSet<>(), great = new java.util.HashSet<>();
        for (int i = 0; i < cells.size(); i++) {
            WritScene.Cell c = cells.get(i);
            long key = WritGrid.key(c.col(), c.row());
            strokes.put(key, c.stroke());
            index.put(key, i);
            if (c.mark() != Writs.DARK && c.mark() != Writs.CRACKED) joinable.add(key);
            if (c.great()) great.add(key);
        }
        WritJoins.ligatures(strokes, joinable, WritJoins.covered(great), java.util.Set.of()).forEach((from, to) -> {
            int i = index.get(from);
            WritScene.Cell a = cells.get(i), b = cells.get(index.get(to));
            double[] p = a.centre(), q = b.centre();
            double[] cut = clear(cells, p[0], p[1], q[0], q[1]);
            if (cut == null) return;
            double du = cut[2] - cut[0], dv = cut[3] - cut[1], len = Math.hypot(du, dv), off = a.span() * 0.05;
            double nu = -dv / len * off, nv = du / len * off;
            boolean lit = a.lit() && b.lit();
            int c = lit ? colour : a.mark() == Writs.DIM ? ICY : DARK;
            Layer layer = lit ? Layer.BRIGHT : Layer.BASE;
            double w = a.span() * 0.03;
            out.add(new Part(layer, new GlyphArt.Line(cut[0] + nu, cut[1] + nv, cut[2] + nu, cut[3] + nv, w, 0xFF000000 | c), i, false, false));
            out.add(new Part(layer, new GlyphArt.Line(cut[0] - nu, cut[1] - nv, cut[2] - nu, cut[3] - nv, w, 0xFF000000 | c), i, false, false));
        });
        return out;
    }

    // --- the frame: brass round the writ, and great glyphs' rings -------------------------------------------------

    /** The trim's brass, before the stone's own colour is worked into it (client.rune.WritFx). */
    public static final int BRASS = 0xB89150;

    /**
     * A trim round the writ (p3, p7): a brass line just inside the edge of the blocks its cells and path lie on, following
     * the wall's shape round any corner, a rivet at each outer corner. {@code trim} its colour; lit by the world.
     */
    public static List<Part> trim(List<WritScene.Cell> cells, List<WritScene.Beat> path, int trim) {
        return trim(cells, path, trim, (a, b) -> true);
    }

    /** Wall block (a, b) still there: a broken wall's trim shrinks to the blocks left standing. */
    public interface Standing {
        boolean at(int a, int b);
    }

    /** {@link #trim(List, List, int)} round only the blocks {@code standing} says are still in the wall. */
    public static List<Part> trim(List<WritScene.Cell> cells, List<WritScene.Beat> path, int trim, Standing standing) {
        List<Part> out = new ArrayList<>();
        if (cells.isEmpty()) return out;
        java.util.Set<Long> blocks = new java.util.LinkedHashSet<>();
        for (WritScene.Cell c : cells) {
            double[] m = c.centre();
            int a = (int) Math.floor(m[0]), b = (int) Math.floor(m[1]);
            if (standing.at(a, b)) blocks.add(block(a, b));
        }
        for (WritScene.Beat bt : path) {
            int a = (int) Math.floor(bt.u()), b = (int) Math.floor(bt.v());
            if (standing.at(a, b)) blocks.add(block(a, b));
        }
        double d = 0.04, w = 0.04;
        int line = 0xFF000000 | trim, lit = 0xFF000000 | lighten(trim, 0.35), dark = 0xFF000000 | shade(trim, 0.45);
        // Each side of a block with no wall beyond it: {du, dv} out of the block, and the way along it.
        int[][] sides = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        for (long k : blocks) {
            int a = (int) (k >> 32), b = (int) k;
            for (int s = 0; s < 4; s++) {
                int[] o = sides[s];
                if (blocks.contains(block(a + o[0], b + o[1]))) continue;
                // Along the side: from its one end (-) to the other (+).
                int ta = -o[1], tb = o[0];
                double[] mid = {a + 0.5 + o[0] * (0.5 - d), b + 0.5 + o[1] * (0.5 - d)};
                double lo = end(blocks, a, b, o, -ta, -tb, d), hi = end(blocks, a, b, o, ta, tb, d);
                double x0 = mid[0] - ta * lo, y0 = mid[1] - tb * lo, x1 = mid[0] + ta * hi, y1 = mid[1] + tb * hi;
                int cell = nearest(cells, (x0 + x1) / 2, (y0 + y1) / 2);
                out.add(new Part(Layer.BASE, new GlyphArt.Line(x0, y0, x1, y1, w, line), cell, false, false));
                // A bright edge on its inner side, catching the light.
                double ix = -o[0] * w * 0.35, iy = -o[1] * w * 0.35;
                out.add(new Part(Layer.BASE, new GlyphArt.Line(x0 + ix, y0 + iy, x1 + ix, y1 + iy, w * 0.25, lit), cell, true, false));
                // A rivet where this side turns a convex corner (the next side round is open too).
                int[] n = sides[(s + 1) % 4];
                if (!blocks.contains(block(a + n[0], b + n[1]))) {
                    double cx = a + 0.5 + o[0] * (0.5 - d) + n[0] * (0.5 - d), cy = b + 0.5 + o[1] * (0.5 - d) + n[1] * (0.5 - d);
                    out.add(new Part(Layer.BASE, new GlyphArt.Disc(cx, cy, w * 1.15, line), cell, false, false));
                    out.add(new Part(Layer.BASE, new GlyphArt.Disc(cx, cy, w * 0.45, dark), cell, true, false));
                }
            }
        }
        return out;
    }

    /** How far a trim side runs from its block's middle toward its end along (ta, tb): on into the next block, or turning a corner. */
    private static double end(java.util.Set<Long> blocks, int a, int b, int[] out, int ta, int tb, double d) {
        if (!blocks.contains(block(a + ta, b + tb))) return 0.5 - d; // an outer corner: meet the side round it
        // The wall goes on that way: if it also goes out past this side there, the edge turns in to meet it.
        return blocks.contains(block(a + ta + out[0], b + tb + out[1])) ? 0.5 + d : 0.5;
    }

    static long block(int a, int b) {
        return ((long) a << 32) | (b & 0xFFFFFFFFL);
    }

    static int nearest(List<WritScene.Cell> cells, double u, double v) {
        int best = 0;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < cells.size(); i++) {
            double[] m = cells.get(i).centre();
            double dd = (m[0] - u) * (m[0] - u) + (m[1] - v) * (m[1] - v);
            if (dd < bd) {
                bd = dd;
                best = i;
            }
        }
        return best;
    }

    /**
     * A great glyph's look (p9): a second ring outside its own, and dotted wiring from its ring out to each glyph cut
     * beside its block, bright where both are lit.
     */
    public static List<Part> great(List<WritScene.Cell> cells, int colour) {
        List<Part> out = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            WritScene.Cell g = cells.get(i);
            if (!g.great()) continue;
            double[] m = g.centre();
            boolean lit = g.lit();
            int ring = lit ? colour : g.mark() == Writs.DIM ? ICY : DARK;
            Layer layer = lit ? Layer.BRIGHT : Layer.BASE;
            out.add(new Part(layer, new GlyphArt.Annulus(m[0], m[1], 0.47, 0.485, 0xFF000000 | ring), i, false, false));
            for (int j = 0; j < cells.size(); j++) {
                WritScene.Cell c = cells.get(j);
                if (c.great()) continue;
                double[] n = c.centre();
                // Beside the block: just outside one of its sides, level with it.
                double du = n[0] - m[0], dv = n[1] - m[1];
                boolean beside = Math.abs(du) < 0.5 && Math.abs(Math.abs(dv) - 0.75) < 1e-6 || Math.abs(dv) < 0.5 && Math.abs(Math.abs(du) - 0.75) < 1e-6;
                if (!beside) continue;
                double len = Math.hypot(du, dv), from = 0.485 + 0.03, to = len - ring(c) - 0.02;
                boolean both = lit && c.lit();
                int dot = both ? colour : ring;
                for (double t = from; t <= to; t += 0.045) {
                    out.add(new Part(both ? Layer.BRIGHT : Layer.BASE, new GlyphArt.Disc(m[0] + du / len * t, m[1] + dv / len * t, 0.011, 0xFF000000 | dot), i, true, false));
                }
            }
        }
        return out;
    }

    static int shade(int rgb, double k) {
        int r = (int) (((rgb >> 16) & 255) * k), g = (int) (((rgb >> 8) & 255) * k), b = (int) ((rgb & 255) * k);
        return r << 16 | g << 8 | b;
    }

    static int lighten(int rgb, double t) {
        return GlyphArt.lighten(rgb, t);
    }

    /** The trim's colour on stone of map colour {@code stone}: brass with a share of the stone worked in. */
    public static int trimOn(int stone) {
        int r = (int) (((BRASS >> 16) & 255) * 0.7 + ((stone >> 16) & 255) * 0.3), g = (int) (((BRASS >> 8) & 255) * 0.7 + ((stone >> 8) & 255) * 0.3),
                b = (int) ((BRASS & 255) * 0.7 + (stone & 255) * 0.3);
        return r << 16 | g << 8 | b;
    }

    // --- the bead: the quill running ----------------------------------------------------------------------------

    /** Beats a second the bead runs the quill's last path at, and beats it rests at the end before running again. */
    public static final double BEATS = 6, REST = 2;

    /**
     * Where the bead is at {@code time} (seconds): the quill's last path run over and over, a beat each step, easing into
     * each cell; {u, v, beat index, how far through it}, or null while it rests (or there's no path).
     */
    public static double[] bead(List<WritScene.Beat> path, double time) {
        if (path.size() < 2) return null;
        double at = cycle(path, time);
        if (at >= path.size() - 1) return null;
        int i = (int) at;
        double f = at - i;
        WritScene.Beat a = path.get(i), b = path.get(i + 1);
        // A Gate's hop is instant: the bead is gone from one and out of the other.
        double e = a.stepsTo(b, 2) ? f * f * (3 - 2 * f) : f < 0.5 ? 0 : 1;
        return new double[] {a.u() + (b.u() - a.u()) * e, a.v() + (b.v() - a.v()) * e, i, f};
    }

    /** How long since the bead set off from the seal this run (seconds), or -1 while it's elsewhere. */
    public static double sinceStart(List<WritScene.Beat> path, double time) {
        if (path.size() < 2) return -1;
        double at = cycle(path, time);
        return at < 1.5 ? at / BEATS : -1;
    }

    /** How many beats into its run the bead is at {@code time}. */
    private static double cycle(List<WritScene.Beat> path, double time) {
        double len = path.size() + REST, at = (time * BEATS) % len;
        return at < 0 ? at + len : at;
    }

    /**
     * The bead at {@code time} (p5): a bright bead in its flask's colour with a soft glow, a dotted trail of where it just
     * was, and as it sets off from the seal, a pulse ringing out round the seal (p5's sunburst). Empty while it rests.
     */
    public static List<Part> running(List<WritScene.Cell> cells, List<WritScene.Beat> path, int colour, double time) {
        List<Part> out = new ArrayList<>();
        double since = sinceStart(path, time);
        if (since >= 0) {
            WritScene.Cell seal = at(cells, path.get(0).u(), path.get(0).v());
            if (seal != null) {
                double[] m = seal.centre();
                double t = since * BEATS / 1.5, r = ring(seal) * (1 + 0.6 * t);
                int a = (int) (0xB0 * (1 - t));
                if (a > 0) {
                    out.add(new Part(Layer.GLOW, new GlyphArt.Annulus(m[0], m[1], r - seal.span() * 0.08, r + seal.span() * 0.08, GlyphArt.alpha(colour, a)), -1, false, false));
                    for (int k = 0; k < 12; k++) {
                        double ang = -Math.PI / 2 + k * Math.PI / 6, r0 = ring(seal) * 1.05, r1 = r0 + seal.span() * (0.06 + 0.12 * t);
                        out.add(new Part(Layer.BRIGHT, new GlyphArt.Line(m[0] + Math.cos(ang) * r0, m[1] + Math.sin(ang) * r0, m[0] + Math.cos(ang) * r1,
                                m[1] + Math.sin(ang) * r1, seal.span() * 0.025, GlyphArt.alpha(BEAD, a)), -1, true, false));
                    }
                }
            }
        }
        double[] at = bead(path, time);
        if (at == null) return out;
        WritScene.Beat b = path.get((int) at[2] + 1);
        int c = WritPage.thread(b.grade(), b.cool(), BEAD);
        double w = THREAD * WritPage.threadWidth(b.grade());
        // The trail: where it was a moment ago, fading.
        for (int k = 1; k <= 4; k++) {
            double[] was = bead(path, time - k * 0.045);
            if (was == null || was[2] > at[2]) continue;
            out.add(new Part(Layer.BRIGHT, new GlyphArt.Disc(was[0], was[1], w * (1.1 - k * 0.18), GlyphArt.alpha(c, 0xC0 - k * 0x28)), -1, true, false));
        }
        // A dark disc for what it carries to sit on (the item itself is drawn over it: client.rune.WritFx).
        if (path.get((int) at[2]).item() != null) {
            out.add(new Part(Layer.BRIGHT, new GlyphArt.Disc(at[0], at[1] - ICON_RISE, ICON * 0.62, GlyphArt.alpha(GlyphArt.INSET, 0xC8)), -1, true, false));
            out.add(new Part(Layer.BRIGHT, new GlyphArt.Annulus(at[0], at[1] - ICON_RISE, ICON * 0.62, ICON * 0.68, GlyphArt.alpha(c, 0xC0)), -1, true, false));
        }
        out.add(new Part(Layer.GLOW, new GlyphArt.Disc(at[0], at[1], w * 7, GlyphArt.alpha(c, 0xC0)), -1, false, false));
        out.add(new Part(Layer.BRIGHT, new GlyphArt.Disc(at[0], at[1], w * 1.5, 0xFF000000 | c), -1, false, false));
        out.add(new Part(Layer.BRIGHT, new GlyphArt.Disc(at[0], at[1], w * 0.8, 0xFFFFFFFF), -1, false, false));
        return out;
    }

    /** How big the icon of what the bead carries is drawn, and how far above the bead, in blocks. */
    public static final double ICON = 0.2, ICON_RISE = 0.17;

    /** The item the bead carries at {@code time} (p5's icon over it), or null. */
    public static String carried(List<WritScene.Beat> path, double time) {
        double[] at = bead(path, time);
        return at == null ? null : path.get((int) at[2]).item();
    }

    /** Heat's red: the cracks a hot cell's stone opens. */
    public static final int CRACK = 0xE0401A;

    /**
     * A cell white-hot with heat (p9): jagged red cracks running out from its glyph to its ring, the same each time for
     * the same cell, with a red glow along them.
     */
    static void heat(List<Part> out, int i, WritScene.Cell c) {
        double[] m = c.centre();
        double r = ring(c);
        long seed = c.col() * 73856093L ^ c.row() * 19349663L;
        for (int k = 0; k < 5; k++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            double ang = k * Math.PI * 2 / 5 + ((seed >>> 33) % 100) / 100.0 * 0.9, from = r * 0.35;
            double u = m[0] + Math.cos(ang) * from, v = m[1] + Math.sin(ang) * from;
            for (int j = 1; j <= 3; j++) {
                seed = seed * 6364136223846793005L + 1442695040888963407L;
                double bend = (((seed >>> 33) % 100) / 100.0 - 0.5) * 0.9, d = from + (r * 1.02 - from) * j / 3;
                double nu = m[0] + Math.cos(ang + bend * 0.5) * d, nv = m[1] + Math.sin(ang + bend * 0.5) * d;
                out.add(new Part(Layer.GLOW, new GlyphArt.Line(u, v, nu, nv, c.span() * 0.06, GlyphArt.alpha(CRACK, 0x80)), i, false, false));
                out.add(new Part(Layer.BRIGHT, new GlyphArt.Line(u, v, nu, nv, c.span() * 0.012, 0xFF000000 | CRACK), i, false, false));
                u = nu;
                v = nv;
            }
        }
    }

    public static int argb(GlyphArt.Prim p) {
        if (p instanceof GlyphArt.Line l) return l.argb();
        if (p instanceof GlyphArt.Disc d) return d.argb();
        return ((GlyphArt.Annulus) p).argb();
    }
}
