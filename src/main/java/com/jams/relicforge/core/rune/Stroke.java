package com.jams.relicforge.core.rune;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One line drawn on a slate (rf85): dots joined neighbour to neighbour, never running along the same
 * edge twice. Its <b>shape</b> is the turns it makes between steps, one letter each, as Hex Casting
 * writes them: w straight on, q left, a sharp left, d sharp right, e right (a turn straight back would
 * retrace an edge). The shape ignores where it's drawn and which way it faces, and {@link #canonical}
 * also ignores which end it was drawn from, so a rune reads the same however it's turned.
 */
public record Stroke(List<Hex> points) {
    /** Turn letters by turn amount (counter-clockwise sixths): 0 straight, 1 left, ... 5 right. */
    private static final char[] TURNS = {'w', 'q', 'a', 's', 'd', 'e'};
    /** No stroke is longer than this many steps (a slate is only so big). */
    public static final int MAX_STEPS = 24;

    public Stroke {
        points = List.copyOf(points);
    }

    /** Null if it's a stroke that can be read, else why not (a translation key under rune.relicforge.error). */
    public String problem() {
        if (points.size() < 3) return "short";
        if (points.size() - 1 > MAX_STEPS) return "long";
        Set<String> edges = new HashSet<>();
        for (int i = 1; i < points.size(); i++) {
            Hex a = points.get(i - 1), b = points.get(i);
            if (a.dirTo(b) < 0) return "gap";
            String e = a.q() < b.q() || (a.q() == b.q() && a.r() < b.r())
                    ? a.q() + "," + a.r() + ">" + b.q() + "," + b.r() : b.q() + "," + b.r() + ">" + a.q() + "," + a.r();
            if (!edges.add(e)) return "retraced";
        }
        return null;
    }

    /** The turns as drawn (empty for a stroke that can't be read). */
    public String shape() {
        if (problem() != null) return "";
        StringBuilder b = new StringBuilder();
        int prev = points.get(0).dirTo(points.get(1));
        for (int i = 2; i < points.size(); i++) {
            int d = points.get(i - 1).dirTo(points.get(i));
            b.append(TURNS[Math.floorMod(d - prev, 6)]);
            prev = d;
        }
        return b.toString();
    }

    /** The shape read from whichever end gives the smaller string: the rune's key. */
    public String canonical() {
        return canonical(shape());
    }

    /** A shape the same from either end: the lesser of it and its {@link #reversed} form. */
    public static String canonical(String shape) {
        String r = reversed(shape);
        return r.compareTo(shape) < 0 ? r : shape;
    }

    /** The shape of the same line drawn from its other end: turns in reverse order, left and right swapped. */
    public static String reversed(String shape) {
        StringBuilder b = new StringBuilder();
        for (int i = shape.length() - 1; i >= 0; i--) {
            b.append(switch (shape.charAt(i)) {
                case 'q' -> 'e';
                case 'e' -> 'q';
                case 'a' -> 'd';
                case 'd' -> 'a';
                default -> shape.charAt(i);
            });
        }
        return b.toString();
    }

    /** A stroke drawing {@code shape} from {@code start}, setting off in {@code dir} (for guides and tests). */
    public static Stroke draw(String shape, Hex start, int dir) {
        List<Hex> pts = new ArrayList<>();
        pts.add(start);
        Hex at = start.step(dir);
        pts.add(at);
        for (char c : shape.toCharArray()) {
            int turn = new String(TURNS).indexOf(c);
            if (turn < 0) throw new IllegalArgumentException("not a turn: " + c);
            dir += turn;
            at = at.step(dir);
            pts.add(at);
        }
        return new Stroke(pts);
    }

    /** "q,r;q,r;..." as the slate sends it. */
    public String encode() {
        StringBuilder b = new StringBuilder();
        for (Hex h : points) {
            if (b.length() > 0) b.append(';');
            b.append(h.q()).append(',').append(h.r());
        }
        return b.toString();
    }

    /** Reads {@link #encode}d text; null if it isn't one. */
    public static Stroke decode(String text) {
        return decode(text, 512);
    }

    /** {@link #decode} for longer lines (a writ's ring), at most {@code most} characters. */
    public static Stroke decode(String text, int most) {
        if (text == null || text.isEmpty() || text.length() > most) return null;
        List<Hex> pts = new ArrayList<>();
        try {
            for (String p : text.split(";")) {
                String[] xy = p.split(",");
                if (xy.length != 2) return null;
                pts.add(new Hex(Integer.parseInt(xy[0].trim()), Integer.parseInt(xy[1].trim())));
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return new Stroke(pts);
    }
}
