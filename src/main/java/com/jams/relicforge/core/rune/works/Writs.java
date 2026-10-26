package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.Stroke;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reading a writ (design automation/inscriptions/writs-design.md): the large inscription a module needs before it
 * wakes. A writ is lines cut on its wall's lattice ({@link WritLattice}):
 * <ul>
 *   <li>the <b>seal</b>, the module's own rune;</li>
 *   <li>the <b>hub</b>, a closed line round the seal, and the <b>ring</b>, a closed line round the hub, at least
 *       {@link Spec#radius} steps out every way (a Resonant writ has a third, the <b>girdle</b>, round the ring);</li>
 *   <li><b>spokes</b>, straight lines from a dot of the hub to a dot of the ring: three at Crude, six above;</li>
 *   <li>a <b>word</b> in each chamber between two spokes, read clockwise from the one at the top;</li>
 *   <li>at Resonant, six <b>beads</b> between the ring and the girdle, each the seal again.</li>
 * </ul>
 * A grand work's writ is several of these, one per wall ({@link GrandWrits}): each folio is Tempered-style, may have an
 * <b>eye</b> (a conduit carved on its middle block) in place of a seal, and a <b>bond</b>, a straight great line from
 * its outermost loop out to the wall's edge; the crown folio's girdle holds the <b>countersign</b> as its beads.
 * Closed lines are one stroke each, ending on the dot they began on. Anything else cut inside the writ is a
 * <b>blot</b>: it doesn't stop the module, but each costs it Mana ({@link #blotCost}). What each line shows in the
 * world (lit, dim, dark, cracked, a blot) comes back with the reading, so the stone tells the carver what's wrong
 * without a word said. Pure.
 */
public final class Writs {
    private Writs() {}

    /** Longest line a writ takes, in steps (a big ring is one stroke). */
    public static final int MAX_STEPS = 160;
    /** Most lines one writ holds. */
    public static final int MAX_STROKES = 96;
    /** Mana each blot adds to a module's costs, and the most blots that count. */
    public static final double BLOT_COST = 0.10;
    public static final int MOST_BLOTS = 5;

    /**
     * How a line shows: dark (not joined up yet), lit, dim (right kind, not right), cracked (a wrong word), a blot; and
     * guttering, a word a grand work's waking rite has put out (the world draws it flickering, the Writ page not at all).
     */
    public static final byte DARK = 0, LIT = 1, DIM = 2, CRACKED = 3, BLOT = 4, GUTTER = 5;
    /** A writ-language glyph glowing white with heat (stepped on past {@link WritStone#GLOW} times a cycle). */
    public static final byte HOT = 6;
    /** Added to a writ-language cell's mark for clients: a great glyph, drawn across its whole block face. */
    public static final int GREAT = 16;

    /**
     * What a module's writ must say.
     *
     * @param seal  the module rune's shape
     * @param tier  its frame's tier, 0 Crude to 2 Resonant
     * @param words what each chamber must hold, clockwise from the top
     * @param bent  which chamber names the focus's element (it reads dim, not wrong, when it names another); -1 for none
     * @param eye   no seal is cut: the middle of the anchor block is the writ's middle (a grand folio round a conduit)
     * @param beadWords what the beads between ring and girdle must say, in any order (null: the seal, six times)
     * @param bond  it needs a bond: a straight line from its outermost loop out to the wall's edge
     * @param narrow it's cut on a narrow wall (a grand folio on a thin frame): its loops need reach two steps less
     */
    public record Spec(String seal, int tier, List<String> words, int bent, boolean eye, List<String> beadWords, boolean bond, boolean narrow) {
        public Spec {
            seal = Stroke.canonical(seal);
            words = Collections.unmodifiableList(new ArrayList<>(words));
            beadWords = beadWords == null ? null : List.copyOf(beadWords);
        }

        public Spec(String seal, int tier, List<String> words, int bent, boolean eye, List<String> beadWords, boolean bond) {
            this(seal, tier, words, bent, eye, beadWords, bond, false);
        }

        public Spec(String seal, int tier, List<String> words, int bent) {
            this(seal, tier, words, bent, false, null, false, false);
        }

        public int spokes() {
            return tier == 0 ? 3 : 6;
        }

        public int loops() {
            return tier >= 2 ? 3 : 2;
        }

        /** How far out the outermost closed line must reach every way, in steps. */
        public int radius() {
            return (tier == 0 ? 5 : tier == 1 ? 7 : 9) - (narrow && tier > 0 ? 2 : 0);
        }

        public int beads() {
            return beadWords != null ? beadWords.size() : tier >= 2 ? 6 : 0;
        }

        /**
         * A module's: its rune, its frame's tier, its focus's element (null for none). Crude chambers hold its matter,
         * the first word of its deed and its bent; above Crude, matter, both deed words, what it takes, what it gives
         * and its bent.
         */
        public static Spec of(ModuleKind kind, int tier, String element, WritBook book, RuneBook runes) {
            RuneDef seal = Writs.seal(kind, runes);
            WritBook.Entry e = book.entry(kind);
            String matter = book.mark("matter", WritBook.TIERS.get(Math.max(0, Math.min(2, tier))));
            String bent = element == null ? WritBook.NONE : book.mark("element", element);
            if (bent == null) bent = WritBook.NONE;
            String d0 = e.deed().isEmpty() ? null : e.deed().get(0), d1 = e.deed().size() < 2 ? null : e.deed().get(1);
            List<String> words = tier <= 0 ? Arrays.asList(matter, d0, bent) : Arrays.asList(matter, d0, d1, e.takes(), e.gives(), bent);
            return new Spec(seal == null ? "" : seal.shape(), tier, words, words.size() - 1);
        }
    }

    /** The rune that makes {@code kind} (its keystone's), or null. */
    public static RuneDef seal(ModuleKind kind, RuneBook runes) {
        for (RuneDef r : runes.all()) if (r.clause() == com.jams.relicforge.core.rune.Clause.WHAT && r.type().equals(kind.id)) return r;
        return null;
    }

    /**
     * A writ as read.
     *
     * @param marks    how each stroke shows ({@link #LIT}...), in carved order
     * @param whole    it says all it must: the module wakes
     * @param stale    its bent names another element than its focus's (the module runs plain)
     * @param blots    strokes inside it that aren't part of it
     * @param words    each chamber's word as read (null where it holds none), clockwise from the top; empty until the
     *                 spokes are right
     * @param seal     its seal is cut; {@code hub}, {@code ring}, {@code girdle} are closed round it; {@code spokes},
     *                 {@code beads} how many join up
     * @param small    the outermost line doesn't reach out far enough
     */
    public record Reading(byte[] marks, boolean whole, boolean stale, int blots, List<String> words, boolean seal, boolean hub, boolean ring,
                          boolean girdle, int spokes, int beads, boolean small, boolean bond, int[] chambers, List<Hex> bondEnds) {
        public static final Reading NONE = new Reading(new byte[0], false, false, 0, List.of(), false, false, false, false, 0, 0, false, false,
                new int[0], List.of());

        public Reading with(boolean whole) {
            return new Reading(marks, whole, stale, blots, words, seal, hub, ring, girdle, spokes, beads, small, bond, chambers, bondEnds);
        }

        /** The stroke that holds chamber {@code k}'s word, or -1. */
        public int chamber(int k) {
            for (int i = 0; i < chambers.length; i++) if (chambers[i] == k) return i;
            return -1;
        }

        /** Its Mana costs are multiplied by this. */
        public double cost() {
            return blotCost(blots);
        }
    }

    public static double blotCost(int blots) {
        return 1 + BLOT_COST * Math.min(MOST_BLOTS, Math.max(0, blots));
    }

    /** Null if {@code s} can be cut in a writ, else why not: a gap, a retraced edge, too long. */
    public static String problem(Stroke s) {
        List<Hex> p = s.points();
        if (p.size() < 2) return "short";
        if (p.size() - 1 > MAX_STEPS) return "long";
        Set<String> edges = new HashSet<>();
        for (int i = 1; i < p.size(); i++) {
            Hex a = p.get(i - 1), b = p.get(i);
            if (a.dirTo(b) < 0) return "gap";
            boolean ab = a.q() < b.q() || (a.q() == b.q() && a.r() < b.r());
            if (!edges.add(ab ? a + ">" + b : b + ">" + a)) return "retraced";
        }
        return null;
    }

    /** Whether {@code s} ends where it began, round at least a small ring. */
    public static boolean closed(Stroke s) {
        List<Hex> p = s.points();
        return p.size() >= 7 && p.get(0).equals(p.get(p.size() - 1));
    }

    public static Reading read(List<Stroke> strokes, Set<WritLattice.Spot> wall, Spec spec, WritBook book, RuneBook runes) {
        int n = strokes.size();
        if (n == 0) return Reading.NONE;
        byte[] mark = new byte[n];
        boolean[] valid = new boolean[n], closed = new boolean[n];
        String[] word = new String[n];
        double[][] centre = new double[n][];
        List<double[]>[] poly = polys(n);
        for (int i = 0; i < n; i++) {
            Stroke s = strokes.get(i);
            valid[i] = problem(s) == null && onWall(s, wall);
            if (!valid[i]) {
                mark[i] = BLOT;
                continue;
            }
            word[i] = s.points().size() - 1 <= Stroke.MAX_STEPS ? book.word(s, runes) : null;
            closed[i] = closed(s);
            poly[i] = uvs(s);
            centre[i] = centroid(poly[i], closed[i]);
        }
        // The seal: of the strokes that read as the module's rune, the one most closed lines go round. An eye has none:
        // the middle of the anchor block stands for it.
        String sealId = null;
        for (RuneDef r : runes.all()) if (r.shape().equals(spec.seal())) sealId = r.id();
        int seal = -1, sealRings = -1;
        double[] heart = WritLattice.uv(new Hex(0, 0));
        int[] chambered = new int[n];
        Arrays.fill(chambered, -1);
        for (int i = 0; i < n && !spec.eye(); i++) {
            if (!valid[i] || sealId == null || !sealId.equals(word[i])) continue;
            int rings = 0;
            for (int j = 0; j < n; j++) if (j != i && closed[j] && inside(poly[j], centre[i])) rings++;
            if (rings > sealRings) {
                seal = i;
                sealRings = rings;
            }
        }
        boolean[] used = new boolean[n];
        if (seal < 0 && !spec.eye()) return dark(mark, valid, n);
        if (seal >= 0) {
            used[seal] = true;
            mark[seal] = LIT;
            heart = centre[seal];
        }
        // The closed lines round it, smallest first: the hub, the ring, the girdle.
        List<Integer> round = new ArrayList<>();
        for (int j = 0; j < n; j++) if (j != seal && closed[j] && inside(poly[j], heart)) round.add(j);
        round.sort((a, b) -> Double.compare(area(poly[a]), area(poly[b])));
        int hub = round.size() > 0 ? round.get(0) : -1, ring = round.size() > 1 ? round.get(1) : -1;
        int girdle = spec.loops() > 2 && round.size() > 2 ? round.get(2) : -1;
        for (int k = spec.loops(); k < round.size(); k++) {
            used[round.get(k)] = true;
            mark[round.get(k)] = BLOT;
        }
        if (hub < 0) return finish(mark, valid, used, n, true, false, false, false, 0, 0, false, List.of(), false, false, chambered, List.of());
        used[hub] = true;
        mark[hub] = LIT;
        double[] mid = centroid(poly[hub], true);
        if (ring >= 0 && !nested(poly[hub], poly[ring])) ring = -1;
        if (girdle >= 0 && (ring < 0 || !nested(poly[ring], poly[girdle]))) girdle = -1;
        if (ring < 0) return finish(mark, valid, used, n, true, true, false, false, 0, 0, false, List.of(), false, false, chambered, List.of());
        used[ring] = true;
        int outer = spec.loops() > 2 ? girdle : ring;
        boolean small = outer >= 0 && !reaches(poly[outer], mid, spec.radius());
        mark[ring] = spec.loops() > 2 || !small ? LIT : DIM;
        if (girdle >= 0) {
            used[girdle] = true;
            mark[girdle] = small ? DIM : LIT;
        }
        // Spokes: straight lines from a dot of the hub to a dot of the ring.
        Set<Hex> hubDots = new HashSet<>(strokes.get(hub).points()), ringDots = new HashSet<>(strokes.get(ring).points());
        List<Integer> spokes = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (used[i] || !valid[i] || closed[i] || !straight(strokes.get(i))) continue;
            List<Hex> p = strokes.get(i).points();
            Hex a = p.get(0), b = p.get(p.size() - 1);
            if ((hubDots.contains(a) && ringDots.contains(b)) || (hubDots.contains(b) && ringDots.contains(a))) spokes.add(i);
        }
        boolean spokesOk = spokes.size() == spec.spokes();
        for (int i : spokes) {
            used[i] = true;
            mark[i] = spokesOk ? LIT : DIM;
        }
        // Bonds: straight great lines from the outermost loop out to the edge of the wall (a folio may run several, to
        // meet the bonds of the walls round it).
        int outerLoop = girdle >= 0 ? girdle : ring;
        boolean bond = false;
        List<Hex> bondEnds = new ArrayList<>();
        if (spec.bond() && outerLoop >= 0) {
            Set<Hex> outerDots = new HashSet<>(strokes.get(outerLoop).points());
            for (int i = 0; i < n; i++) {
                if (used[i] || !valid[i] || closed[i] || !straight(strokes.get(i))) continue;
                List<Hex> p = strokes.get(i).points();
                Hex a = p.get(0), b = p.get(p.size() - 1);
                Hex in = outerDots.contains(a) ? a : outerDots.contains(b) ? b : null;
                if (in == null) continue;
                Hex end = in == a ? b : a;
                if (!edge(wall, end) || inside(poly[outerLoop], WritLattice.uv(end))) continue;
                bond = true;
                bondEnds.add(end);
                used[i] = true;
                mark[i] = LIT;
            }
        }
        // The chambers, between spokes in turn round the middle, the one over the top first, then clockwise.
        List<String> read = new ArrayList<>();
        boolean wordsOk = spokesOk, stale = false;
        int beads = 0;
        double[] angles = new double[spokes.size()];
        for (int k = 0; k < spokes.size(); k++) {
            List<Hex> p = strokes.get(spokes.get(k)).points();
            Hex out = ringDots.contains(p.get(0)) ? p.get(0) : p.get(p.size() - 1);
            angles[k] = angle(mid, WritLattice.uv(out));
        }
        Arrays.sort(angles);
        List<List<Integer>> chambers = new ArrayList<>();
        for (int k = 0; k < spec.spokes(); k++) chambers.add(new ArrayList<>());
        List<Integer> beadCands = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (used[i] || !valid[i]) continue;
            double[] c = centre[i];
            boolean inHub = inside(poly[hub], c), inRing = inside(poly[ring], c), inGirdle = girdle >= 0 && inside(poly[girdle], c);
            if (word[i] == null || inHub || (!inRing && !inGirdle)) {
                // Inside the writ but no word of it, or a stray line in the hub: a blot. Outside it altogether: a blot too.
                used[i] = true;
                mark[i] = BLOT;
                continue;
            }
            if (!inRing) {
                beadCands.add(i);
                continue;
            }
            if (!spokesOk) continue; // dark until the spokes are right
            chambers.get(chamber(angles, angle(mid, c))).add(i);
        }
        if (spokesOk) {
            for (int k = 0; k < spec.spokes(); k++) {
                List<Integer> in = chambers.get(k);
                String want = spec.words().get(k);
                int right = -1, near = -1;
                for (int i : in) {
                    if (right < 0 && want != null && want.equals(word[i])) right = i;
                    else if (near < 0 && k == spec.bent() && bentWord(word[i], book)) near = i;
                }
                int pick = right >= 0 ? right : near >= 0 ? near : in.isEmpty() ? -1 : in.get(0);
                for (int i : in) {
                    used[i] = true;
                    mark[i] = i == pick ? (i == right ? LIT : i == near ? DIM : CRACKED) : BLOT;
                }
                if (pick >= 0) chambered[pick] = k;
                read.add(pick < 0 ? null : word[pick]);
                if (pick < 0 || (pick != right && pick != near)) wordsOk = false;
                if (pick == near && pick >= 0) stale = true;
            }
        }
        // Beads: the seal again, six times, between the ring and the girdle (a crown folio's: its countersign, in any order).
        List<String> want = new ArrayList<>();
        if (spec.beadWords() != null) want.addAll(spec.beadWords());
        else for (int k = 0; k < spec.beads(); k++) want.add(sealId);
        for (int i : beadCands) {
            used[i] = true;
            boolean isBead = want.remove(word[i]);
            if (isBead) beads++;
            // A bead of the right kind but the wrong word (another element, another rank) cracks, as a wrong word does.
            mark[i] = isBead ? LIT : spec.beadWords() != null && word[i] != null && book.marks().containsKey(word[i]) ? CRACKED : BLOT;
        }
        boolean girdleOk = spec.loops() < 3 || girdle >= 0;
        boolean whole = spokesOk && wordsOk && !small && girdleOk && beads >= spec.beads() && (bond || !spec.bond());
        return finish(mark, valid, used, n, true, true, true, girdle >= 0, spokes.size(), beads, small, read, stale && whole, bond, chambered,
                bondEnds).with(whole);
    }

    /** Nothing lights: no seal to light it from. Unreadable strokes still show as blots. */
    private static Reading dark(byte[] mark, boolean[] valid, int n) {
        int blots = 0;
        for (int i = 0; i < n; i++) if (mark[i] == BLOT) blots++;
        return new Reading(mark, false, false, blots, List.of(), false, false, false, false, 0, 0, false, false, new int[n], List.of());
    }

    private static Reading finish(byte[] mark, boolean[] valid, boolean[] used, int n, boolean seal, boolean hub, boolean ring, boolean girdle,
                                  int spokes, int beads, boolean small, List<String> words, boolean stale, boolean bond, int[] chambers,
                                  List<Hex> bondEnds) {
        int blots = 0;
        for (int i = 0; i < n; i++) {
            if (!used[i] && valid[i]) mark[i] = DARK;
            if (mark[i] == BLOT) blots++;
        }
        return new Reading(mark, false, stale, blots, Collections.unmodifiableList(new ArrayList<>(words)), seal, hub, ring, girdle, spokes, beads,
                small, bond, chambers, List.copyOf(bondEnds));
    }

    private static boolean bentWord(String w, WritBook book) {
        return w != null && (WritBook.NONE.equals(w) || book.element(w));
    }

    /** Which chamber an angle falls in, counting the one round straight up as 0 and going on clockwise. */
    private static int chamber(double[] sorted, double a) {
        int n = sorted.length, at = 0;
        for (int k = 0; k < n; k++) if (between(a, sorted[k], sorted[(k + 1) % n])) at = k;
        int top = 0;
        for (int k = 0; k < n; k++) if (between(90, sorted[k], sorted[(k + 1) % n])) top = k;
        // Sector k runs counter-clockwise from spoke k to k + 1; clockwise from the top is k = top, top - 1, ...
        return Math.floorMod(top - at, n);
    }

    private static boolean between(double a, double from, double to) {
        double span = turn(to - from), off = turn(a - from);
        if (span == 0) span = 360;
        return off > 0 && off < span;
    }

    /** Degrees brought into 0 (inclusive) to 360. */
    private static double turn(double d) {
        double t = d % 360;
        return t < 0 ? t + 360 : t;
    }

    /** Degrees counter-clockwise from the right, as the wall is seen (v grows down the wall). */
    private static double angle(double[] from, double[] to) {
        return Math.toDegrees(Math.atan2(-(to[1] - from[1]), to[0] - from[0]));
    }

    private static boolean straight(Stroke s) {
        if (s.points().size() == 2) return true;
        String sh = s.shape();
        return !sh.isEmpty() && sh.chars().allMatch(c -> c == 'w');
    }

    /** Whether a dot of the wall sits at its edge: a step on from it leaves the wall. */
    static boolean edge(Set<WritLattice.Spot> wall, Hex h) {
        if (!WritLattice.on(wall, h)) return false;
        for (int d = 0; d < 6; d++) if (!WritLattice.on(wall, h.step(d))) return true;
        return false;
    }

    private static boolean onWall(Stroke s, Set<WritLattice.Spot> wall) {
        for (Hex h : s.points()) if (!WritLattice.on(wall, h)) return false;
        return true;
    }

    @SuppressWarnings("unchecked")
    private static List<double[]>[] polys(int n) {
        return new List[n];
    }

    static List<double[]> uvs(Stroke s) {
        List<double[]> out = new ArrayList<>(s.points().size());
        for (Hex h : s.points()) out.add(WritLattice.uv(h));
        return out;
    }

    /** The middle of a line's dots (a closed line's last dot is its first, counted once). */
    static double[] centroid(List<double[]> p, boolean closed) {
        int n = closed ? p.size() - 1 : p.size();
        double x = 0, y = 0;
        for (int i = 0; i < n; i++) {
            x += p.get(i)[0];
            y += p.get(i)[1];
        }
        return new double[] {x / n, y / n};
    }

    static double area(List<double[]> p) {
        double a = 0;
        for (int i = 0; i + 1 < p.size(); i++) a += p.get(i)[0] * p.get(i + 1)[1] - p.get(i + 1)[0] * p.get(i)[1];
        return Math.abs(a) / 2;
    }

    /** Whether a closed line goes round point {@code c} (even-odd). */
    static boolean inside(List<double[]> p, double[] c) {
        if (p == null) return false;
        boolean in = false;
        for (int i = 0, j = p.size() - 1; i < p.size(); j = i++) {
            double[] a = p.get(i), b = p.get(j);
            if ((a[1] > c[1]) != (b[1] > c[1]) && c[0] < (b[0] - a[0]) * (c[1] - a[1]) / (b[1] - a[1]) + a[0]) in = !in;
        }
        return in;
    }

    /** Whether every dot of {@code small} is inside {@code big}. */
    private static boolean nested(List<double[]> small, List<double[]> big) {
        for (double[] p : small) if (!inside(big, p)) return false;
        return true;
    }

    /** Whether a closed line reaches at least {@code radius} steps out from {@code mid} along each of the six lattice ways. */
    private static boolean reaches(List<double[]> p, double[] mid, int radius) {
        double want = (radius - 0.75) * WritLattice.SPACING;
        for (int k = 0; k < 6; k++) {
            double a = Math.toRadians(60 * k), dx = Math.cos(a), dy = -Math.sin(a);
            double best = Double.MAX_VALUE;
            for (int i = 0; i + 1 < p.size(); i++) {
                double t = ray(mid, dx, dy, p.get(i), p.get(i + 1));
                if (t >= 0) best = Math.min(best, t);
            }
            if (best < want) return false;
        }
        return true;
    }

    /** How far along the ray from {@code o} it meets segment ab, or -1. */
    private static double ray(double[] o, double dx, double dy, double[] a, double[] b) {
        double ex = b[0] - a[0], ey = b[1] - a[1];
        double den = dx * ey - dy * ex;
        if (Math.abs(den) < 1e-12) return -1;
        double ax = a[0] - o[0], ay = a[1] - o[1];
        double t = (ax * ey - ay * ex) / den, u = (ax * dy - ay * dx) / den;
        return t >= 0 && u >= -1e-9 && u <= 1 + 1e-9 ? t : -1;
    }
}
