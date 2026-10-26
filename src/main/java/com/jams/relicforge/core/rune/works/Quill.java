package com.jams.relicforge.core.rune.works;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The writ language's reader (design automation/writ-language): runs a writ's grid for one cycle. The quill leaves the
 * seal heading up the wall, steps one cell a beat in a straight line and does what each glyph says, carrying one hand
 * (empty, or what it took). Empty cells are passed over, so blank space is wiring. It stops at an End, at the wall's
 * edge, when its beats run out, or at a Hush with nothing to do. Whatever is still in hand then goes back to wait.
 * Every glyph it steps on costs a little ink ({@link #INK} Mana); a glyph it never reaches costs nothing.
 * <p>What a hand is, and what taking, working and giving do to it, is the {@link Machine}'s business: the reader only
 * walks the grid. Pure.
 */
public final class Quill {
    private Quill() {}

    /** Mana each glyph stepped on costs. */
    public static final double INK = 0.05;
    /** Beats a cycle by frame tier. */
    public static final int[] BEATS = {16, 32, 64};
    /** Most quills a writ can split into. */
    public static final int MOST_QUILLS = 8;

    /** Headings: up the wall, right, down, left (columns grow right, rows down). */
    public static final int UP = 0, RIGHT = 1, DOWN = 2, LEFT = 3;
    private static final int[] DC = {0, 1, 0, -1}, DR = {-1, 0, 1, 0};

    /**
     * What a deed is done with: how many times over (1 plain, more after Again), the element it's bent with (null: none),
     * how fast it goes and what its Mana is multiplied by (Haste, Thrift).
     */
    public record Bend(int times, String element, double speed, double mana) {
        public static final Bend PLAIN = new Bend(1, null, 1, 1);
    }

    /** What the quill works on: the module's buffers, seen through hands of type {@code H}. */
    public interface Machine<H> {
        /** How many stacks wait to be taken. */
        int waiting();

        /** Takes the next stack waiting (through Intake {@code port}, 0 for any), or null when nothing does. */
        H take(int port);

        /** Works the hand with deed {@code which} (0 Deed I, 1 Deed II) as {@code bend} says: null, or why it couldn't. */
        String deed(H hand, int which, Bend bend);

        /** Gives the hand out (through Outflow {@code port}, 0 for any): false when there's no room. */
        boolean give(H hand, int port);

        /** Whether the hand is of kind {@code kind} (ore, stone, metal, crop, gear, relic, fluid). */
        boolean is(H hand, String kind);

        /** Half the hand, split off (null when it can't be halved; the hand keeps the rest). */
        H split(H hand);

        /** The hand goes back to wait. */
        void putBack(H hand);

        /** The hand's name, for the trace ("Raw Iron x8"). */
        String name(H hand);
    }

    /**
     * One beat of the trace.
     *
     * @param quill which quill (0 the first; a Split adds more)
     * @param op    what it did there; null for an empty cell
     * @param word  the glyph's rune or mark id, null for an empty cell
     * @param hand  the hand's name after the step, null for empty
     * @param ink   ink spent so far
     * @param note  what happened, a key: "took", "gave", "worked", "nothing_waiting", "turned", ... or why it failed
     * @param writ  which writ the cell is on: 0 the crown (a module's one writ), else the grid of the folio a Call ran
     */
    public record Step(int quill, int col, int row, Glyph.Op op, String word, String hand, double ink, String note, int writ) {
        public Step(int quill, int col, int row, Glyph.Op op, String word, String hand, double ink, String note) {
            this(quill, col, row, op, word, hand, ink, note, 0);
        }
    }

    /**
     * A cycle as read.
     *
     * @param steps     every beat, in order (quill 0 to its end, then each split quill)
     * @param ink       the Mana its glyphs cost (0 when it hushed)
     * @param error     the first thing that went wrong (a key), or null
     * @param errorStep the index in {@code steps} where it did, or -1
     * @param ended     why quill 0 stopped: "end", "edge", "beats", "hush", "no_seal"
     * @param holding   what quill 0 still held when it stopped (gone back to wait), or null
     * @param heat      how many times each cell was stepped on this cycle
     */
    public record Trace(List<Step> steps, double ink, String error, int errorStep, String ended, String holding, Map<Long, Integer> heat, int beats) {
        public static final Trace NONE = new Trace(List.of(), 0, null, -1, "no_seal", null, Map.of(), 0);

        public boolean hushed() {
            return "hush".equals(ended);
        }
    }

    private static final class Q<H> {
        final int id;
        int c, r, dir;
        H hand;
        int again;
        String element;
        double speed = 1, mana = 1;
        boolean done;
        /** The grid it's on (0 the crown), and where each Call it's inside of left off: writ, column, row, heading. */
        int writ;
        final Deque<int[]> calls = new ArrayDeque<>();

        Q(int id, int c, int r, int dir, H hand) {
            this.id = id;
            this.c = c;
            this.r = r;
            this.dir = dir;
            this.hand = hand;
        }
    }

    /**
     * Runs {@code grid} for one cycle on {@code m}.
     *
     * @param tier    the frame's tier (glyphs above it read as nothing, and say so)
     * @param beats   beats the cycle has
     * @param element the keystone relic's element (Imbue works only with it), or null
     */
    public static <H> Trace run(WritGrid grid, Machine<H> m, int tier, int beats, String element) {
        return run(grid, Map.of(), m, tier, beats, element);
    }

    /** Most Calls a quill can be inside of at once. */
    public static final int MOST_CALLS = 6;

    /**
     * {@link #run} for a grand work's writ: {@code grid} the crown, {@code folios} each folio's grid by its numeral (its
     * seal the Folio glyph it starts from). A Call with a numeral runs that folio from its Folio glyph, heading up, and
     * when the folio ends (an End or its wall's edge) the quill comes back to the cell after the Call.
     */
    public static <H> Trace run(WritGrid grid, Map<Integer, WritGrid> folios, Machine<H> m, int tier, int beats, String element) {
        if (grid.seal() == null) return Trace.NONE;
        Run<H> run = new Run<>(grid, folios, m, tier, beats, element);
        return run.go();
    }

    private static final class Run<H> {
        /** The crown (0) and the folios, in their numerals' order; which grid each numeral is. */
        final List<WritGrid> grids = new ArrayList<>();
        final Map<Integer, Integer> folioAt = new HashMap<>();
        final Machine<H> m;
        final int tier, limit;
        final String element;
        final List<Step> steps = new ArrayList<>();
        final Map<Long, Integer> heat = new LinkedHashMap<>();
        final List<Map<Long, Long>> gates = new ArrayList<>();
        double ink;
        int beats, quills = 1;
        String error;
        int errorStep = -1;
        String ended, holding;
        boolean hushed;

        Run(WritGrid grid, Map<Integer, WritGrid> folios, Machine<H> m, int tier, int limit, String element) {
            grids.add(grid);
            for (int n : new java.util.TreeSet<>(folios.keySet())) {
                if (folios.get(n).seal() == null) continue;
                folioAt.put(n, grids.size());
                grids.add(folios.get(n));
            }
            this.m = m;
            this.tier = tier;
            this.limit = limit;
            this.element = element;
            // Gates pair up in reading order, on each wall: the first with the second, the third with the fourth.
            for (WritGrid gr : grids) {
                Map<Long, Long> pairs = new HashMap<>();
                List<Long> gs = new ArrayList<>();
                for (long k : WritGrid.order(gr.glyphs().keySet())) if (gr.glyphs().get(k).op() == Glyph.Op.GATE && usable(gr.glyphs().get(k))) gs.add(k);
                for (int i = 0; i + 1 < gs.size(); i += 2) {
                    pairs.put(gs.get(i), gs.get(i + 1));
                    pairs.put(gs.get(i + 1), gs.get(i));
                }
                gates.add(pairs);
            }
        }

        boolean usable(Glyph g) {
            return g.tier() <= tier;
        }

        Trace go() {
            Deque<Q<H>> todo = new ArrayDeque<>();
            WritGrid crown = grids.get(0);
            todo.add(new Q<>(0, WritGrid.col(crown.seal()), WritGrid.row(crown.seal()), UP, null));
            while (!todo.isEmpty()) {
                Q<H> q = todo.poll();
                String why = walk(q, todo);
                if (q.hand != null) {
                    if (q.id == 0) holding = m.name(q.hand);
                    m.putBack(q.hand);
                    q.hand = null;
                }
                if (q.id == 0) ended = why;
            }
            return new Trace(Collections.unmodifiableList(steps), hushed ? 0 : ink, error, errorStep, ended, holding,
                    Collections.unmodifiableMap(heat), beats);
        }

        void fail(String why) {
            fail(why, steps.size() - 1);
        }

        void fail(String why, int at) {
            if (error == null) {
                error = why;
                errorStep = at;
            }
        }

        /** Spends a beat on the cell the quill stands on: false when the beats are gone. */
        boolean beat(Q<H> q) {
            if (beats >= limit) return false;
            beats++;
            if (q.writ == 0) heat.merge(WritGrid.key(q.c, q.r), 1, Integer::sum);
            return true;
        }

        void note(Q<H> q, Glyph g, String note) {
            steps.add(new Step(q.id, q.c, q.r, g == null ? null : g.op(), g == null ? null : g.word(), q.hand == null ? null : m.name(q.hand), ink, note, q.writ));
        }

        /** The glyph straight ahead of the quill, if it's {@code op} and the frame can read it. */
        Glyph ahead(Q<H> q, Glyph.Op op) {
            int c = q.c + DC[q.dir], r = q.r + DR[q.dir];
            WritGrid grid = grids.get(q.writ);
            if (!grid.has(c, r)) return null;
            Glyph g = grid.at(c, r);
            return g != null && g.op() == op && usable(g) ? g : null;
        }

        /** Steps onto the cell ahead to read the {@code g} there: false when the beats ran out. */
        boolean onto(Q<H> q, Glyph g, String note) {
            q.c += DC[q.dir];
            q.r += DR[q.dir];
            if (!beat(q)) return false;
            ink += INK;
            note(q, g, note);
            return true;
        }

        /** The numeral after a glyph, stepped onto (0 when there's none). */
        int numeral(Q<H> q) {
            Glyph n = ahead(q, Glyph.Op.NUM);
            if (n == null) return 0;
            return onto(q, n, "read") ? n.arg() : -1;
        }

        /** Walks one quill until it stops; says why. */
        String walk(Q<H> q, Deque<Q<H>> todo) {
            while (true) {
                WritGrid grid = grids.get(q.writ);
                if (!grid.has(q.c, q.r)) {
                    if (back(q)) continue;
                    return "edge";
                }
                if (!beat(q)) return "beats";
                Glyph g = grid.at(q.c, q.r);
                if (g == null) {
                    note(q, null, null);
                } else if (!usable(g)) {
                    note(q, g, "tier");
                    fail("tier");
                } else {
                    ink += INK;
                    String stop = act(q, g, todo);
                    if ("end".equals(stop) && back(q)) continue;
                    if (stop != null) return stop;
                }
                q.c += DC[q.dir];
                q.r += DR[q.dir];
            }
        }

        /** A folio has ended: the quill goes back to the cell after its Call (false when it's on the crown). */
        boolean back(Q<H> q) {
            if (q.calls.isEmpty()) return false;
            int[] from = q.calls.pop();
            q.writ = from[0];
            q.dir = from[3];
            q.c = from[1] + DC[q.dir];
            q.r = from[2] + DR[q.dir];
            return true;
        }

        /** Does what glyph {@code g} says: null to go on, else why the quill stops. */
        String act(Q<H> q, Glyph g, Deque<Q<H>> todo) {
            switch (g.op()) {
                case SEAL, MARK, NUM, FOLIO -> note(q, g, null);
                case WORD -> note(q, g, "spoke");
                case CALL -> {
                    note(q, g, null);
                    int n = numeral(q);
                    if (n < 0) return "beats";
                    Integer to = folioAt.get(n);
                    if (n == 0 || to == null) {
                        fail("no_folio", retag(q, "no_folio"));
                        break;
                    }
                    if (q.calls.size() >= MOST_CALLS) {
                        fail("deep", retag(q, "deep"));
                        break;
                    }
                    retag(q, "called");
                    q.calls.push(new int[] {q.writ, q.c, q.r, q.dir});
                    WritGrid f = grids.get(to);
                    q.writ = to;
                    q.dir = UP;
                    // One cell short of the Folio glyph: the walk steps onto it next.
                    q.c = WritGrid.col(f.seal());
                    q.r = WritGrid.row(f.seal()) + 1;
                }
                case LEFT -> {
                    q.dir = (q.dir + 3) % 4;
                    note(q, g, "turned");
                }
                case RIGHT -> {
                    q.dir = (q.dir + 1) % 4;
                    note(q, g, "turned");
                }
                case END -> {
                    note(q, g, "ended");
                    return "end";
                }
                case TAKE -> {
                    note(q, g, null);
                    int port = numeral(q);
                    if (port < 0) return "beats";
                    String what;
                    if (q.hand != null) what = "hand_full";
                    else {
                        q.hand = m.take(port);
                        what = q.hand == null ? "nothing_waiting" : "took";
                    }
                    retag(q, what);
                }
                case GIVE -> {
                    note(q, g, null);
                    int port = numeral(q);
                    if (port < 0) return "beats";
                    if (q.hand == null) retag(q, "empty_hand");
                    else if (m.give(q.hand, port)) {
                        q.hand = null;
                        retag(q, "gave");
                    } else {
                        fail("blocked", retag(q, "blocked"));
                    }
                }
                case DEED -> {
                    if (q.hand == null) {
                        note(q, g, "empty_hand");
                    } else {
                        String bad = m.deed(q.hand, g.arg(), new Bend(1 + q.again, q.element, q.speed, q.mana));
                        note(q, g, bad == null ? "worked" : bad);
                        if (bad != null) fail(bad);
                    }
                    q.again = 0;
                    q.element = null;
                    q.speed = 1;
                    q.mana = 1;
                }
                case IS -> {
                    note(q, g, null);
                    Glyph mark = ahead(q, Glyph.Op.MARK);
                    if (mark == null || mark.element()) {
                        fail("no_mark", retag(q, "no_mark"));
                        break;
                    }
                    boolean yes = q.hand != null && m.is(q.hand, mark.of());
                    if (!onto(q, mark, yes ? "matched" : "unmatched")) return "beats";
                    if (yes) q.dir = (q.dir + 1) % 4;
                }
                case AGAIN -> {
                    note(q, g, null);
                    int n = numeral(q);
                    if (n < 0) return "beats";
                    q.again = Math.max(1, n);
                }
                case HUSH -> {
                    if (q.hand == null && m.waiting() == 0) {
                        note(q, g, "hushed");
                        if (q.id == 0) hushed = true;
                        return "hush";
                    }
                    note(q, g, null);
                }
                case SPLIT -> {
                    H other = q.hand == null ? null : m.split(q.hand);
                    note(q, g, "split");
                    if (quills < MOST_QUILLS) {
                        Q<H> twin = new Q<>(quills++, q.c, q.r, (q.dir + 1) % 4, other);
                        twin.writ = q.writ;
                        twin.calls.addAll(q.calls);
                        twin.c += DC[twin.dir];
                        twin.r += DR[twin.dir];
                        todo.add(twin);
                    } else if (other != null) {
                        m.putBack(other);
                    }
                    q.dir = (q.dir + 3) % 4;
                }
                case IMBUE -> {
                    note(q, g, null);
                    Glyph mark = ahead(q, Glyph.Op.MARK);
                    if (mark == null || !mark.element()) {
                        fail("no_mark", retag(q, "no_mark"));
                        break;
                    }
                    boolean ours = mark.of().equals(element);
                    if (!onto(q, mark, ours ? "imbued" : "imbue_dim")) return "beats";
                    if (ours) q.element = mark.of();
                }
                case HASTE -> {
                    q.speed = 2;
                    q.mana = 3;
                    note(q, g, null);
                }
                case THRIFT -> {
                    q.speed = 0.5;
                    q.mana = 0.5;
                    note(q, g, null);
                }
                case GATE -> {
                    Long to = gates.get(q.writ).get(WritGrid.key(q.c, q.r));
                    note(q, g, to == null ? "unpaired" : "gate");
                    if (to != null) {
                        q.c = WritGrid.col(to);
                        q.r = WritGrid.row(to);
                        if (!beat(q)) return "beats";
                        ink += INK;
                        note(q, grids.get(q.writ).glyphs().get(to), "gate");
                    }
                }
            }
            return null;
        }

        /** Gives the last step (the glyph the quill acted on, before any numeral it read) its outcome; says which step. */
        int retag(Q<H> q, String note) {
            for (int i = steps.size() - 1; i >= 0; i--) {
                Step s = steps.get(i);
                if (s.quill() != q.id || s.op() == Glyph.Op.NUM) continue;
                steps.set(i, new Step(s.quill(), s.col(), s.row(), s.op(), s.word(), q.hand == null ? null : m.name(q.hand), s.ink(), note, s.writ()));
                return i;
            }
            return steps.size() - 1;
        }
    }
}
