package com.jams.relicforge.core.rune.works;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A grand work's writ in the writ language (design automation/writ-language, "Grand writs"): a main program and its
 * subroutines. The crown, on the keystone's wall, starts at the seal; every other wall holds a folio, which starts at a
 * Folio glyph with its numeral above it. A Call with a numeral runs that folio and comes back. The writ holds when one
 * run of it speaks the countersign before its first Call, speaks every word of the crown on the crown, calls every
 * folio and speaks every word of each folio on it, each folio Feeds the work a flask, and nothing goes wrong on the way.
 * Pure.
 */
public final class GrandLang {
    private GrandLang() {}

    /** Beats a grand writ's run has, across all its walls. */
    public static final int BEATS = 256;

    /**
     * How a grand writ reads: whole, or the first thing it lacks ("no_seal", "no_relic", "error", "countersign",
     * "uncalled", "missing", "lost", "unfed") with the word it lacks (null where naming it would give a lost word away) and which
     * of its writs (0 the crown, else the folio's numeral) it's on.
     */
    public record Verdict(boolean whole, String problem, String word, int writ) {
        public static final Verdict NO_SEAL = new Verdict(false, "no_seal", null, 0);
        public static final Verdict WHOLE = new Verdict(true, null, null, 0);
    }

    /**
     * A machine with nothing in it: a grand work's writ moves no items, it only speaks. Its run is a reading, so a Draw
     * reads as filled and nothing is spent (a work short of Mana stops for that, not for its writ).
     */
    public static final Quill.Machine<Object> DRY = new Quill.Machine<>() {
        public double draw(double want) {
            return want;
        }

        public int waiting() {
            return 0;
        }

        public Object take(int port) {
            return null;
        }

        public String deed(Object hand, int which, Quill.Bend bend) {
            return "cant_work";
        }

        public boolean give(Object hand, int port) {
            return true;
        }

        public boolean is(Object hand, String kind) {
            return false;
        }

        public Object split(Object hand) {
            return null;
        }

        public void putBack(Object hand) {}

        public String name(Object hand) {
            return null;
        }
    };

    /** A folio's grid: its wall's cells, its quill starting from the first Folio glyph in reading order (none: no start). */
    public static WritGrid folio(Set<WritLattice.Spot> wall, Map<Long, Glyph> glyphs) {
        Set<Long> cells = WritGrid.cells(wall);
        Map<Long, Glyph> kept = new LinkedHashMap<>();
        Long start = null;
        for (long k : WritGrid.order(glyphs.keySet())) {
            Glyph g = glyphs.get(k);
            if (!cells.contains(k) || g == null || g.op() == Glyph.Op.SEAL) continue;
            if (g.op() == Glyph.Op.FOLIO && start == null) start = k;
            kept.put(k, g);
        }
        return new WritGrid(cells, kept, start);
    }

    /** A folio's numeral: the numeral cut just above its Folio glyph, or 0. */
    public static int numeral(WritGrid folio) {
        if (folio.seal() == null) return 0;
        Glyph above = folio.at(WritGrid.col(folio.seal()), WritGrid.row(folio.seal()) - 1);
        return above != null && above.op() == Glyph.Op.NUM ? above.arg() : 0;
    }

    /** Which folio numeral each grid of a run is, after the crown: the grids {@link Quill#run} makes of {@code folios}. */
    public static List<Integer> numerals(Map<Integer, WritGrid> folios) {
        List<Integer> out = new java.util.ArrayList<>();
        for (int n : new java.util.TreeSet<>(folios.keySet())) if (folios.get(n).seal() != null) out.add(n);
        return out;
    }

    /**
     * Whether a run reads whole.
     *
     * @param folios      the folios it ran with, by numeral
     * @param countersign the three words the core asks for (null: no relic set, it can't hold)
     * @param wanted      the words each writ must speak: 0 the crown's, then each folio's by numeral
     * @param secret      words this world has lost, never named when missing
     */
    public static Verdict check(Quill.Trace t, Map<Integer, WritGrid> folios, List<String> countersign, List<List<String>> wanted, Set<String> secret) {
        if (t.steps().isEmpty()) return Verdict.NO_SEAL;
        List<Integer> nums = numerals(folios);
        if (countersign == null) return new Verdict(false, "no_relic", null, 0);
        if (t.error() != null) {
            Quill.Step at = t.steps().get(t.errorStep());
            return new Verdict(false, "error", t.error(), at.writ() == 0 ? 0 : nums.get(at.writ() - 1));
        }
        Set<String> beforeCall = new HashSet<>();
        boolean called = false;
        Map<Integer, Set<String>> spoken = new LinkedHashMap<>();
        for (Quill.Step s : t.steps()) {
            int writ = s.writ() == 0 ? 0 : nums.get(s.writ() - 1);
            spoken.computeIfAbsent(writ, k -> new HashSet<>());
            if (s.op() == Glyph.Op.CALL && s.writ() == 0 && "called".equals(s.note())) called = true;
            if (s.op() != Glyph.Op.WORD) continue;
            spoken.get(writ).add(s.word());
            if (writ == 0 && !called) beforeCall.add(s.word());
        }
        for (String w : countersign) if (!beforeCall.contains(w)) return new Verdict(false, "countersign", w, 0);
        for (int k = 0; k < wanted.size(); k++) {
            Set<String> said = spoken.get(k);
            if (said == null) return new Verdict(false, "uncalled", null, k);
            for (String w : wanted.get(k)) {
                if (w == null || said.contains(w)) continue;
                return secret.contains(w) ? new Verdict(false, "lost", null, k) : new Verdict(false, "missing", w, k);
            }
        }
        // Folios are its condensers (writ logic step 5): each must Feed the work a flask.
        Map<Integer, Integer> fed = fed(t, folios);
        for (int k = 1; k < wanted.size(); k++) if (!fed.containsKey(k)) return new Verdict(false, "unfed", null, k);
        return Verdict.WHOLE;
    }

    /** The richest grade each writ of a run Fed the work (0 the crown, else the folio's numeral); writs that never Fed are left out. */
    public static Map<Integer, Integer> fed(Quill.Trace t, Map<Integer, WritGrid> folios) {
        List<Integer> nums = numerals(folios);
        Map<Integer, Integer> out = new java.util.TreeMap<>();
        for (Quill.Step s : t.steps()) {
            if (s.op() != Glyph.Op.FEED || !"fed".equals(s.note())) continue;
            int writ = s.writ() == 0 ? 0 : nums.get(s.writ() - 1);
            out.merge(writ, Math.max(0, s.grade()), Math::max);
        }
        return out;
    }

    /**
     * The grade a grand work runs at, which cuts its upkeep (GrandRules.fed): the average of what each of its {@code folios}
     * folios Fed (one that never Fed counts 0), or with no folios, what its crown Fed.
     */
    public static double grade(Quill.Trace t, Map<Integer, WritGrid> folios, int count) {
        Map<Integer, Integer> fed = fed(t, folios);
        if (count <= 0) return fed.getOrDefault(0, 0);
        double sum = 0;
        for (int k = 1; k <= count; k++) sum += fed.getOrDefault(k, 0);
        return sum / count;
    }

    /** The order its writs were first reached in: 0 the crown, then each folio's numeral. */
    public static List<Integer> reached(Quill.Trace t, Map<Integer, WritGrid> folios) {
        List<Integer> nums = numerals(folios), out = new java.util.ArrayList<>();
        for (Quill.Step s : t.steps()) {
            int writ = s.writ() == 0 ? 0 : nums.get(s.writ() - 1);
            if (!out.contains(writ)) out.add(writ);
        }
        return out;
    }
}
