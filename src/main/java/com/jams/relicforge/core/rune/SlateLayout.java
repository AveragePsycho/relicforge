package com.jams.relicforge.core.rune;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Lays runes out on a slate the way a carver would (rf148, for arrays the world carves itself): each
 * shape drawn somewhere on the face, turned any way, kept clear of the others so every groove reads on
 * its own. A rune is tried with a dot of space around it first, then touching, and only when the slate is
 * crowded crossing another (never sharing a groove, which would read as one stroke).
 */
public final class SlateLayout {
    private SlateLayout() {}

    /** Starts tried per rune at each strictness before easing off. */
    static final int TRIES = 160;

    /** The shapes drawn on one slate, in order; null if they can't all be fitted. */
    public static List<Stroke> lay(List<String> shapes, SeededRandom rng) {
        List<Hex> dots = Slate.dots();
        Set<Hex> used = new HashSet<>();
        Set<String> edges = new HashSet<>();
        List<Stroke> out = new ArrayList<>();
        for (String shape : shapes) {
            Stroke placed = null;
            for (int strict = 2; strict >= 0 && placed == null; strict--) {
                for (int i = 0; i < TRIES && placed == null; i++) {
                    String s = rng.chance(0.5) ? shape : Stroke.reversed(shape);
                    Stroke st = Stroke.draw(s, rng.pick(dots), rng.nextInt(6));
                    if (Slate.fits(st) && st.problem() == null && clear(st, used, edges, strict)) placed = st;
                }
            }
            if (placed == null) return null;
            out.add(placed);
            used.addAll(placed.points());
            edges.addAll(edges(placed));
        }
        return out;
    }

    /** 2: no dot on or beside another rune's; 1: no dot shared; 0: no groove shared. */
    private static boolean clear(Stroke s, Set<Hex> used, Set<String> edges, int strict) {
        for (String e : edges(s)) if (edges.contains(e)) return false;
        if (strict == 0) return true;
        for (Hex h : s.points()) {
            if (used.contains(h)) return false;
            if (strict == 2) for (int d = 0; d < 6; d++) if (used.contains(h.step(d))) return false;
        }
        return true;
    }

    private static List<String> edges(Stroke s) {
        List<String> out = new ArrayList<>();
        List<Hex> p = s.points();
        for (int i = 1; i < p.size(); i++) {
            Hex a = p.get(i - 1), b = p.get(i);
            boolean ab = a.q() < b.q() || (a.q() == b.q() && a.r() < b.r());
            Hex lo = ab ? a : b, hi = ab ? b : a;
            out.add(lo.q() + "," + lo.r() + ">" + hi.q() + "," + hi.r());
        }
        return out;
    }
}
