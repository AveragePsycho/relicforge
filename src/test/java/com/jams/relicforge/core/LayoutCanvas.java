package com.jams.relicforge.core;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Icon;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;

/**
 * Visual QA layer 2 (2026-12-07): a canvas that lays text out as the game would, with vanilla's real glyph widths
 * ({@code src/test/resources/font_widths.txt}, read from the default font) and the shipped English text, and remembers
 * where every line landed. A screen drawn on it can then be checked for text that runs out of its window and text that
 * runs into other text, the two layout faults a person otherwise finds only by opening the screen at every size.
 */
public final class LayoutCanvas implements Canvas {
    /** One line of text as drawn: its key, its words, and its box [x0, x1) by [y0, y1). */
    public record Line(String key, String text, double x0, double y0, double x1, double y1) {}

    public final List<Line> lines = new ArrayList<>();
    public final Set<String> problems = new LinkedHashSet<>();
    final double bx0, by0, bx1, by1;
    String where = "";

    public LayoutCanvas(double x0, double y0, double x1, double y1) {
        bx0 = x0;
        by0 = y0;
        bx1 = x1;
        by1 = y1;
    }

    public LayoutCanvas at(String where) {
        this.where = where;
        return this;
    }

    /** Starts a new frame: the overlap check runs per frame, so lines of an earlier state don't meet later ones. */
    public void frame(String where) {
        overlaps();
        lines.clear();
        this.where = where;
    }

    // ---- the canvas ----------------------------------------------------------------------------------------------

    /** An opaque fill covers the text under it (a dialog drawn over rows): those lines are no longer seen. */
    @Override
    public void fill(int x0, int y0, int x1, int y1, int argb) {
        if ((argb >>> 24) != 255) return;
        double ax = Math.min(x0, x1), ay = Math.min(y0, y1), bx = Math.max(x0, x1), by = Math.max(y0, y1);
        lines.removeIf(l -> l.x0 < bx && l.x1 > ax && l.y0 < by && l.y1 > ay);
    }

    @Override
    public int text(String key, int x, int y, int argb, Object... args) {
        String s = resolve(key, args);
        int w = width(s);
        add(key, s, x, y, x + w, y + 8);
        return w;
    }

    @Override
    public int width(String key, Object... args) {
        return width(resolve(key, args));
    }

    @Override
    public void scaled(String key, float x, float y, float scale, int argb, Object... args) {
        String s = resolve(key, args);
        add(key, s, x, y, x + width(s) * scale, y + 8 * scale);
    }

    @Override
    public int paragraph(String key, int x, int y, int w, int argb) {
        List<String> wrapped = wrap(resolve(key), w);
        for (int i = 0; i < wrapped.size(); i++) add(key, wrapped.get(i), x, y + i * 10, x + width(wrapped.get(i)), y + i * 10 + 8);
        return wrapped.size() * 10;
    }

    @Override
    public int paragraph(String key, int x, int y, int w, int argb, float scale) {
        List<String> wrapped = wrap(resolve(key), Math.max(1, Math.round(w / scale)));
        for (int i = 0; i < wrapped.size(); i++)
            add(key, wrapped.get(i), x, y + i * 10 * scale, x + width(wrapped.get(i)) * scale, y + (i * 10 + 8) * scale);
        return Math.round(wrapped.size() * 10 * scale);
    }

    @Override
    public void icon(Icon icon, int x, int y, float scale) {}

    @Override
    public void tip(int x, int y, int w, int h, String key, Object... args) {}

    // ---- checks --------------------------------------------------------------------------------------------------

    /** Lines only drawn offline, where the game would draw something else (the Ponder scene's stand-in). */
    static final Set<String> OFFLINE_ONLY = Set.of("guide.relicforge.scene.none");

    void add(String key, String text, double x0, double y0, double x1, double y1) {
        if (text.isBlank() || OFFLINE_ONLY.contains(key)) return;
        if (x0 < bx0 - 0.5 || y0 < by0 - 0.5 || x1 > bx1 + 0.5 || y1 > by1 + 0.5)
            problems.add(where + ": \"" + clip(text) + "\" (" + key + ") runs out of the window, " + box(x0, y0, x1, y1));
        lines.add(new Line(key, text, x0, y0, x1, y1));
    }

    /** Text boxes that cross by more than a pixel each way; a line drawn twice (shadows, redraws) is not a crossing. */
    public void overlaps() {
        for (int i = 0; i < lines.size(); i++) for (int j = i + 1; j < lines.size(); j++) {
            Line a = lines.get(i), b = lines.get(j);
            if (a.text.equals(b.text) && Math.abs(a.x0 - b.x0) <= 1 && Math.abs(a.y0 - b.y0) <= 1) continue;
            double ox = Math.min(a.x1, b.x1) - Math.max(a.x0, b.x0), oy = Math.min(a.y1, b.y1) - Math.max(a.y0, b.y0);
            if (ox > 1 && oy > 1) problems.add(where + ": \"" + clip(a.text) + "\" (" + a.key + ") runs into \"" + clip(b.text)
                    + "\" (" + b.key + ") at " + box(Math.max(a.x0, b.x0), Math.max(a.y0, b.y0), Math.min(a.x1, b.x1), Math.min(a.y1, b.y1)));
        }
    }

    static String box(double x0, double y0, double x1, double y1) {
        return (int) x0 + "," + (int) y0 + ".." + (int) x1 + "," + (int) y1;
    }

    static String clip(String s) {
        return s.length() > 40 ? s.substring(0, 37) + "..." : s;
    }

    // ---- text ----------------------------------------------------------------------------------------------------

    static String resolve(String key, Object... args) {
        if (key.startsWith("=")) return key.substring(1);
        String v = TestLang.map().get(key);
        if (v == null) return key;
        v = v.replace("\\\"", "\"").replaceAll("\\{key\\.[a-z0-9_.]+\\}", "B");
        for (Object a : args) v = v.replaceFirst("%s", Matcher.quoteReplacement(String.valueOf(a)));
        return v;
    }

    static int[] WIDTHS;

    /** Width in GUI pixels with vanilla's glyph advances; section-sign codes take none; characters past ASCII 6. */
    public static int width(String s) {
        if (WIDTHS == null) {
            int[] w = new int[128];
            java.util.Arrays.fill(w, 6);
            try {
                for (String l : Files.readAllLines(Path.of("src/test/resources/font_widths.txt"))) {
                    if (l.isBlank() || l.startsWith("#")) continue;
                    String[] p = l.split("\t");
                    w[Integer.parseInt(p[0])] = Integer.parseInt(p[1]);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            WIDTHS = w;
        }
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '§') { i++; continue; }
            w += ch < 128 ? WIDTHS[ch] : 6;
        }
        return w;
    }

    /** Vanilla's word wrap (Font.split): whole words to the width, a word wider than the line broken where it must. */
    public static List<String> wrap(String text, int w) {
        List<String> out = new ArrayList<>();
        for (String para : text.split("\\\\n|\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ")) {
                String cand = line.length() == 0 ? word : line + " " + word;
                if (width(cand) > w && line.length() > 0) {
                    out.add(line.toString());
                    line = new StringBuilder(word);
                } else line = new StringBuilder(cand);
            }
            out.add(line.toString());
        }
        return out;
    }
}
