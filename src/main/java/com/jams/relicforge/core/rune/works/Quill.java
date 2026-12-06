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
    /** Heat a burst flask leaves on its Press's cell. */
    public static final int BURST_HEAT = 4;
    /** Bells on a Mana network. */
    public static final int BELLS = 6;

    /** Headings: up the wall, right, down, left (columns grow right, rows down). */
    public static final int UP = 0, RIGHT = 1, DOWN = 2, LEFT = 3;
    private static final int[] DC = {0, 1, 0, -1}, DR = {-1, 0, 1, 0};

    /**
     * What a deed is done with: how many times over (1 plain, more after Again), the element it's bent with (null: none),
     * how fast it goes and what its Mana is multiplied by (Haste, Thrift), and whether it's a great glyph (the whole hand
     * at once, turning up byproducts).
     */
    public record Bend(int times, String element, double speed, double mana, boolean great, Flask flask) {
        public static final Bend PLAIN = new Bend(1, null, 1, 1);

        public Bend(int times, String element, double speed, double mana, boolean great) {
            this(times, element, speed, mana, great, null);
        }

        public Bend(int times, String element, double speed, double mana) {
            this(times, element, speed, mana, false);
        }

        /** What one item's {@code cost} Mana comes to with the flask (paid out of it while it lasts), and what's left owing. */
        public double owed(double cost) {
            if (flask == null || flask.mana <= 0 || cost <= 0) return cost;
            double rich = cost * Glyph.GRADE_COST[Math.min(Glyph.GRADE_COST.length - 1, flask.grade)];
            if (flask.mana >= rich) {
                flask.mana -= rich;
                return 0;
            }
            return cost;
        }
    }

    /** A quill's flask of condensed Mana (design automation/writ-language, "Condensed Mana"): how much, and how rich. */
    public static final class Flask {
        public double mana;
        public int grade;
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

        /** The hand's item id ("minecraft:raw_iron"), drawn on the bead running the wall; null when it has none to show. */
        default String item(H hand) {
            return null;
        }

        /** Whether the hand is the very item on top of the Shelf (an Is on quartz); false with nothing on it. */
        default boolean same(H hand) {
            return false;
        }

        /** Whether the next stack waiting is of kind {@code kind}, without taking it (a Psychic writ's peek). */
        default boolean peekIs(String kind) {
            return false;
        }

        /** The quill stands on cell {@code cell} of writ {@code writ} (0 the crown) to work a deed there (a compound wall's partner deeds). */
        default void at(int writ, long cell) {}

        /** {@code b} added to hand {@code a} (an Ice writ's two-stack hand); null when hands can't be joined. */
        default H join(H a, H b) {
            return null;
        }

        /** How many items hand {@code hand} holds (what Tally Hand counts, and Weigh weighs). */
        default int count(H hand) {
            return 0;
        }

        /** {@code n} items split off hand {@code hand} (the hand keeps the rest), or null when it can't be parted so. */
        default H part(H hand, int n) {
            return null;
        }

        /** The module's Mana as 0 to {@link Glyph#MOST} of its cap. */
        default int gauge() {
            return 0;
        }

        /** The redstone power reaching the block cell {@code cell} of writ {@code writ} is cut on, 0 to 15. */
        default int signal(int writ, long cell) {
            return 0;
        }

        /** Cell {@code cell} of writ {@code writ} rings its block at {@code power} (0 to 15; 0 lets it go). */
        default void ring(int writ, long cell, int power) {}

        /** Bell {@code n} (1 to 6) on the module's Mana network, as last rung. */
        default int bell(int n) {
            return 0;
        }

        /** Rings bell {@code n} at {@code value}. */
        default void ringBell(int n, int value) {}

        /** The number vessel cell {@code cell} of writ {@code writ} keeps. */
        default int vessel(int writ, long cell) {
            return 0;
        }

        /** Vessel cell {@code cell} keeps {@code value}. */
        default void vessel(int writ, long cell, int value) {}

        /** Puts the hand on the Shelf: false when it's full (or the module has none). */
        default boolean stow(H hand) {
            return false;
        }

        /** The hand last put on the Shelf, taken off it, or null. */
        default H fetch() {
            return null;
        }

        /** How many hands are on the Shelf. */
        default int shelf() {
            return 0;
        }

        /** Takes up to {@code want} Mana out of the module for a flask; says how much it gave. */
        default double draw(double want) {
            return 0;
        }

        /** Puts {@code mana} back into the module. */
        default void vent(double mana) {}

        /** A grand writ's Feed: a flask of {@code grade} and {@code mana} handed to the work from writ {@code writ}. */
        default void feed(int writ, int grade, double mana) {
            vent(mana);
        }
    }

    /**
     * What the wall and the keystone bend (design automation/writ-language, "Block types and relic elements"): the stone
     * each crown cell is cut on, the keystone relic's element as the writ's dialect (null: none), and beats added to the
     * cycle (a relic's rank, netherite in the wall, beats a crying obsidian wall carried over), which cells are on a
     * chiseled block (great glyphs there cost half ink), which were stamped from a Stencil (they cost more), and the
     * module's temperament (null: none).
     */
    public record Lang(java.util.function.Function<Long, WritStone> stone, String dialect, int bonusBeats, java.util.function.Predicate<Long> chiseled,
                       java.util.function.Predicate<Long> stamped, WritTemper temper) {
        public static final Lang PLAIN = new Lang(k -> WritStone.PLAIN, null, 0);

        public Lang(java.util.function.Function<Long, WritStone> stone, String dialect, int bonusBeats, java.util.function.Predicate<Long> chiseled,
                    java.util.function.Predicate<Long> stamped) {
            this(stone, dialect, bonusBeats, chiseled, stamped, null);
        }

        public Lang(java.util.function.Function<Long, WritStone> stone, String dialect, int bonusBeats) {
            this(stone, dialect, bonusBeats, k -> false, k -> false);
        }

        public Lang(java.util.function.Function<Long, WritStone> stone, String dialect, int bonusBeats, java.util.function.Predicate<Long> chiseled) {
            this(stone, dialect, bonusBeats, chiseled, k -> false);
        }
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
     * @param tally the quill's tally after the step
     * @param grade its flask's grade after the step, or -1 when it carries none
     * @param cool  how far its flask has cooled toward its next Press, 0 to 1 (its thread runs red to white to blue)
     * @param item  the item in hand after the step ("minecraft:raw_iron"), for the bead's icon on the wall; null for none
     */
    public record Step(int quill, int col, int row, Glyph.Op op, String word, String hand, double ink, String note, int writ, int tally, int grade,
                       double cool, String item) {
        public Step(int quill, int col, int row, Glyph.Op op, String word, String hand, double ink, String note, int writ, int tally, int grade,
                    double cool) {
            this(quill, col, row, op, word, hand, ink, note, writ, tally, grade, cool, null);
        }

        public Step(int quill, int col, int row, Glyph.Op op, String word, String hand, double ink, String note, int writ, int tally) {
            this(quill, col, row, op, word, hand, ink, note, writ, tally, -1, 0);
        }

        public Step(int quill, int col, int row, Glyph.Op op, String word, String hand, double ink, String note, int writ) {
            this(quill, col, row, op, word, hand, ink, note, writ, 0);
        }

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
        /** Deeds left that {@link #element} bends. */
        int imbued;
        double speed = 1, mana = 1;
        boolean done;
        /** The cell the quill reads next for no beat (the second glyph of a ligature), or none. */
        long free = Long.MIN_VALUE;
        /** The great glyph's face it's crossing, worked as it came onto it (the rest of the face is passed over free). */
        Long face;
        /** The deed it's on is a great glyph. */
        boolean great;
        /** The grid it's on (0 the crown), and where each Call it's inside of left off: writ, column, row, heading. */
        int writ;
        final Deque<int[]> calls = new ArrayDeque<>();
        /** The flask each Call it's inside of left behind (mana, grade, chill, last turn): a folio condenses in its own. */
        final Deque<double[]> flasks = new ArrayDeque<>();
        /** Its number (0 to {@link Glyph#MOST}), and what Weigh set Take, Give and Split to move (0: everything). */
        int tally, weigh;
        /** Its flask, the chill it has gathered since its Draw or last Press, and its last turn's way (-1 left, 1 right). */
        final Flask flask = new Flask();
        double chill;
        int lastTurn;
        /** Cells crossed carrying the flask: the ways across (1 up or down, 2 sideways), how often, and which knotted. */
        final Map<Long, Integer> crossed = new HashMap<>(), passes = new HashMap<>();
        final java.util.Set<Long> knots = new java.util.HashSet<>();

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
        return run(grid, folios, m, tier, beats, element, Lang.PLAIN);
    }

    /** {@link #run} on stone and with a dialect ({@link Lang}). */
    public static <H> Trace run(WritGrid grid, Map<Integer, WritGrid> folios, Machine<H> m, int tier, int beats, String element, Lang lang) {
        if (grid.seal() == null) return Trace.NONE;
        int more = Math.max(0, lang.bonusBeats()) + (lang.temper() == WritTemper.PATIENT ? WritTemper.PATIENT_BEATS : 0);
        Run<H> run = new Run<>(grid, folios, m, tier, beats + more, element, lang);
        return run.go();
    }

    private static final class Run<H> {
        /** The crown (0) and the folios, in their numerals' order; which grid each numeral is. */
        final List<WritGrid> grids = new ArrayList<>();
        final Map<Integer, Integer> folioAt = new HashMap<>();
        final Machine<H> m;
        final int tier, limit;
        final String element;
        final Lang lang;
        final String dialect;
        /** The crown's blank end stone cells, in reading order (where a blinking quill lands). */
        final List<Long> blinks = new ArrayList<>();
        final List<Step> steps = new ArrayList<>();
        final Map<Long, Integer> heat = new LinkedHashMap<>();
        final List<Map<Long, Long>> gates = new ArrayList<>();
        /** Each wall's Gate left without a partner, or null. */
        final List<Long> lone = new ArrayList<>();
        double ink;
        int beats, quills = 1;
        String error;
        int errorStep = -1;
        String ended, holding;
        boolean hushed;

        Run(WritGrid grid, Map<Integer, WritGrid> folios, Machine<H> m, int tier, int limit, String element, Lang lang) {
            this.lang = lang;
            this.dialect = lang.dialect();
            grids.add(grid);
            for (long k : WritGrid.order(grid.cells())) if (grid.glyphs().get(k) == null && lang.stone().apply(k) == WritStone.END_STONE) blinks.add(k);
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
                lone.add(gs.size() % 2 == 1 ? gs.get(gs.size() - 1) : null);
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
                // A flask still carried goes back to the module, a third of it lost.
                if (q.flask.mana > 0) m.vent(q.flask.mana * Glyph.VENT_KEEPS);
                q.flask.mana = 0;
                if (q.hand != null) {
                    if (q.id == 0) holding = m.name(q.hand);
                    m.putBack(q.hand);
                    q.hand = null;
                }
                if (q.id == 0) ended = why;
            }
            // Crying obsidian weeps: its glyphs cost ink even when the quill never reached them. Necrotic: each dead glyph
            // on the wall lowers the living ones' ink by 2%, up to 20%.
            int dead = 0;
            for (long k : grids.get(0).glyphs().keySet()) {
                if (heat.containsKey(k)) continue;
                dead++;
                if (lang.stone().apply(k) == WritStone.CRYING_OBSIDIAN) ink += INK;
            }
            if ("necrotic".equals(dialect)) ink *= 1 - Math.min(0.2, 0.02 * dead);
            if (lang.temper() == WritTemper.ORDERLY && WritTemper.mirrored(grids.get(0).glyphs(), grids.get(0).seal())) ink *= 1 - WritTemper.ORDERLY_SAVES;
            // A restless module pays for a Hush all the same.
            boolean free = hushed && lang.temper() != WritTemper.RESTLESS;
            return new Trace(Collections.unmodifiableList(steps), free ? 0 : ink, error, errorStep, ended, holding,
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
            if (q.flask.mana > 0) q.flask.mana *= 1 - Glyph.LEAK;
            if (q.writ == 0) heat.merge(WritGrid.key(q.c, q.r), 1, Integer::sum);
            return true;
        }

        /** A beat more on the same cell (dense stone, a turn on tuff), which warms nothing. */
        boolean extraBeat() {
            if (beats >= limit) return false;
            beats++;
            return true;
        }

        /** The stone under the quill (folios are read as plain stone). */
        WritStone stone(Q<H> q) {
            return q.writ == 0 ? lang.stone().apply(WritGrid.key(q.c, q.r)) : WritStone.PLAIN;
        }

        /** The ink glyph {@code g} costs where the quill stands. */
        double inkFor(Q<H> q, Glyph g) {
            WritStone st = stone(q);
            double f = switch (st) {
                case NETHERRACK -> 0;
                case DEEPSLATE, COPPER, NETHERITE -> 0.5;
                case WEATHERED_COPPER -> 1.5;
                default -> 1;
            };
            Glyph.Op op = g == null ? null : g.op();
            if (st == WritStone.DIORITE && op == Glyph.Op.IS) f = 0;
            if (st == WritStone.TUFF && (op == Glyph.Op.LEFT || op == Glyph.Op.RIGHT)) f = 0;
            if (st == WritStone.BASALT && (q.dir == UP || q.dir == DOWN)) f = 0;
            if ("fire".equals(dialect)) f *= 2;
            if ("earth".equals(dialect) && st.stoneFamily()) f = 0;
            // A glyph stamped from a Stencil runs on more ink than one cut by hand.
            if (q.writ == 0 && lang.stamped().test(WritGrid.key(q.c, q.r))) f *= WritStencil.STAMP;
            WritTemper t = lang.temper();
            if (t == WritTemper.HASTY) f *= 1 + WritTemper.HASTY_INK;
            if (t == WritTemper.FRUGAL && op == Glyph.Op.IS) f = 0;
            if (t == WritTemper.FRUGAL && op == Glyph.Op.TAKE) f *= 2;
            return INK * f;
        }

        void note(Q<H> q, Glyph g, String note) {
            steps.add(new Step(q.id, q.c, q.r, g == null ? null : g.op(), g == null ? null : g.word(), q.hand == null ? null : m.name(q.hand), ink, note, q.writ, q.tally,
                    grade(q), cool(q), q.hand == null ? null : m.item(q.hand)));
        }

        static int grade(Q<?> q) {
            return q.flask.mana > 0 ? q.flask.grade : -1;
        }

        static double cool(Q<?> q) {
            return q.flask.mana > 0 ? Math.min(1, q.chill / (Glyph.CHILL * (q.flask.grade + 1))) : 0;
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
            Long fused = grids.get(q.writ).fused().get(WritGrid.key(q.c, q.r));
            q.c += DC[q.dir];
            q.r += DR[q.dir];
            // A ligature (Again into its numeral, Is into its mark) reads both in one beat.
            if (fused != null && fused == WritGrid.key(q.c, q.r)) {
                if (q.writ == 0) heat.merge(fused, 1, Integer::sum);
            } else if (!beat(q)) return false;
            ink += inkFor(q, g);
            note(q, g, note);
            return true;
        }

        /** The numeral after a glyph, stepped onto (0 when there's none). */
        int numeral(Q<H> q) {
            Glyph n = ahead(q, Glyph.Op.NUM);
            if (n == null) return 0;
            return onto(q, n, "read") ? n.arg() : -1;
        }

        /** The numerals in a row after a glyph, stepped onto and added up (0 when there are none, -1 when the beats ran out). */
        int number(Q<H> q) {
            int sum = 0;
            for (Glyph n = ahead(q, Glyph.Op.NUM); n != null; n = ahead(q, Glyph.Op.NUM)) {
                if (!onto(q, n, "read")) return -1;
                sum += n.arg();
            }
            return sum;
        }

        static int clamp(int v) {
            return Math.max(0, Math.min(Glyph.MOST, v));
        }

        /**
         * A blank cell crossed carrying a flask chills it by its stone (design automation/writ-language, "Coil gamification"):
         * crossing the flask's own path at a right angle knots it, twice the chill, once a cell; a cell crossed more than
         * twice has warmed and gives none.
         */
        void cool(Q<H> q, long here, WritStone st) {
            if (q.flask.mana <= 0) return;
            long at = here * 31 + q.writ;
            int way = q.dir % 2 == 0 ? 1 : 2;
            int was = q.crossed.getOrDefault(at, 0);
            q.crossed.put(at, was | way);
            if (q.passes.merge(at, 1, Integer::sum) > 2) return;
            double c = st.chill();
            if ((was & ~way & 3) != 0 && q.knots.add(at)) c *= 2;
            q.chill += c;
        }

        /** Great-glyph cells passed over for free this walk (a guard against wrapping round one forever). */
        int passed;

        /** Walks one quill until it stops; says why. */
        String walk(Q<H> q, Deque<Q<H>> todo) {
            while (true) {
                WritGrid grid = grids.get(q.writ);
                if (!grid.has(q.c, q.r)) {
                    // Spatial: running off one edge comes in at the opposite one.
                    if ("spatial".equals(dialect) && wrap(q, grid)) continue;
                    if (back(q)) continue;
                    return "edge";
                }
                WritStone st = stone(q);
                long here = WritGrid.key(q.c, q.r);
                Glyph g = grid.at(q.c, q.r);
                boolean fusedHere = q.free == here;
                q.free = Long.MIN_VALUE;
                Long face = grid.great().get(here);
                if (face != null && face.equals(q.face)) {
                    // The rest of a great glyph the quill already worked: passed over, for no beat or ink.
                    if (++passed > 4 * Math.max(1, grid.cells().size())) return "beats";
                    note(q, null, null);
                    q.c += DC[q.dir];
                    q.r += DR[q.dir];
                    continue;
                }
                q.face = face;
                q.great = face != null && g != null && g.op() == Glyph.Op.DEED;
                // Blank prismarine, or any blank cell in a Water writ, costs no beat; nor does a ligature's second glyph.
                boolean free = fusedHere || g == null && (st == WritStone.PRISMARINE || st == WritStone.DARK_PRISMARINE || "water".equals(dialect));
                if (free) {
                    if (q.writ == 0) heat.merge(WritGrid.key(q.c, q.r), 1, Integer::sum);
                } else if (!beat(q)) return "beats";
                if (g != null && st == WritStone.DEEPSLATE && usable(g) && !extraBeat()) return "beats";
                int slide = 0;
                if (g == null) {
                    cool(q, here, st);
                    note(q, null, null);
                    if (st == WritStone.END_STONE && q.writ == 0) {
                        // Blinks: thrown to the next blank end stone cell in reading order.
                        int i = blinks.indexOf(WritGrid.key(q.c, q.r));
                        if (i >= 0 && blinks.size() > 1) {
                            long to = blinks.get((i + 1) % blinks.size());
                            q.c = WritGrid.col(to);
                            q.r = WritGrid.row(to);
                            retag(q, "blinked");
                        }
                    }
                    // Drift: the quill slides on past blank prismarine.
                    slide = st == WritStone.PRISMARINE ? 1 : st == WritStone.DARK_PRISMARINE ? 2 : 0;
                } else if (!usable(g)) {
                    note(q, g, "tier");
                    fail("tier");
                } else {
                    // Chiseled stone: great glyphs there cost half ink.
                    ink += inkFor(q, g) * (q.great && lang.chiseled().test(here) ? 0.5 : 1);
                    String stop = act(q, g, todo);
                    if ("end".equals(stop) && back(q)) continue;
                    if (stop != null) return stop;
                }
                q.great = false;
                // Lightning: the quill leaps two cells a beat, and the cell it skips is never read.
                int step = ("lightning".equals(dialect) ? 2 : 1) + slide;
                // A ligature: the glyph it ran into is read in the same beat.
                Long next = grids.get(q.writ).fused().get(WritGrid.key(q.c, q.r));
                if (step == 1 && next != null && next == WritGrid.key(q.c + DC[q.dir], q.r + DR[q.dir])) q.free = next;
                q.c += DC[q.dir] * step;
                q.r += DR[q.dir] * step;
            }
        }

        /** Brings a quill that ran off {@code grid} back in at the opposite edge of its row or column: false if it can't. */
        boolean wrap(Q<H> q, WritGrid grid) {
            int c = q.c - DC[q.dir], r = q.r - DR[q.dir];
            if (!grid.has(c, r)) return false;
            while (grid.has(c - DC[q.dir], r - DR[q.dir])) {
                c -= DC[q.dir];
                r -= DR[q.dir];
            }
            q.c = c;
            q.r = r;
            return true;
        }

        /** A folio has ended: the quill goes back to the cell after its Call (false when it's on the crown). */
        boolean back(Q<H> q) {
            if (q.calls.isEmpty()) return false;
            int[] from = q.calls.pop();
            // The folio's own flask, if it never Fed it, goes back to the module less a third; the caller's is picked up again.
            if (q.flask.mana > 0) m.vent(q.flask.mana * Glyph.VENT_KEEPS);
            double[] f = q.flasks.isEmpty() ? new double[4] : q.flasks.pop();
            q.flask.mana = f[0];
            q.flask.grade = (int) f[1];
            q.chill = f[2];
            q.lastTurn = (int) f[3];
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
                    q.flasks.push(new double[] {q.flask.mana, q.flask.grade, q.chill, q.lastTurn});
                    q.flask.mana = 0;
                    q.flask.grade = 0;
                    q.chill = 0;
                    q.lastTurn = 0;
                    WritGrid f = grids.get(to);
                    q.writ = to;
                    q.dir = UP;
                    // One cell short of the Folio glyph: the walk steps onto it next.
                    q.c = WritGrid.col(f.seal());
                    q.r = WritGrid.row(f.seal()) + 1;
                }
                case LEFT, RIGHT -> {
                    WritStone st = stone(q);
                    if (st == WritStone.BASALT || st == WritStone.GILDED) {
                        // Columnar basalt and gilded blackstone can't hold a turn.
                        note(q, g, "unturned");
                        break;
                    }
                    // Blackstone is nether-turned: Left and Right swap.
                    boolean left = (g.op() == Glyph.Op.LEFT) != (st == WritStone.BLACKSTONE);
                    q.dir = (q.dir + (left ? 3 : 1)) % 4;
                    // A coil that keeps turning the same way spirals: each such turn chills the flask.
                    if (q.flask.mana > 0) {
                        int way = left ? -1 : 1;
                        if (q.lastTurn == way) q.chill += 1;
                        q.lastTurn = way;
                    }
                    note(q, g, "turned");
                    if (st == WritStone.TUFF && !extraBeat()) return "beats";
                    if (left && lang.temper() == WritTemper.STIFF && !extraBeat()) return "beats";
                }
                case END -> {
                    note(q, g, "ended");
                    // Calcite: an End there pays back 1% of the ink per beat left unused.
                    if (stone(q) == WritStone.CALCITE && q.calls.isEmpty()) ink = Math.max(0, ink * (1 - 0.01 * (limit - beats)));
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
                        // Weighed: only so many are taken, the rest waits.
                        if (q.hand != null && q.weigh > 0 && m.count(q.hand) > q.weigh) {
                            H rest = m.part(q.hand, m.count(q.hand) - q.weigh);
                            if (rest != null) m.putBack(rest);
                        }
                        // Ice: the hand holds two stacks.
                        if (q.hand != null && "ice".equals(dialect)) {
                            H more = m.take(port);
                            if (more != null) {
                                H both = m.join(q.hand, more);
                                if (both != null) q.hand = both;
                                else m.putBack(more);
                            }
                        }
                    }
                    retag(q, what);
                }
                case GIVE -> {
                    note(q, g, null);
                    int port = numeral(q);
                    if (port < 0) return "beats";
                    H out = q.hand == null ? null : q.weigh > 0 && m.count(q.hand) > q.weigh ? m.part(q.hand, q.weigh) : q.hand;
                    if (q.hand == null) retag(q, "empty_hand");
                    else if (out == null) {
                        fail("blocked", retag(q, "blocked"));
                    } else if (m.give(out, port)) {
                        // Weighed: the rest stays in hand.
                        if (out == q.hand) q.hand = null;
                        retag(q, "gave");
                    } else {
                        if (out != q.hand) {
                            H both = m.join(q.hand, out);
                            if (both != null) q.hand = both;
                            else m.putBack(out);
                        }
                        fail("blocked", retag(q, "blocked"));
                    }
                }
                case THIRD, DEED -> {
                    if (g.op() == Glyph.Op.THIRD && (q.flask.mana <= 0 || q.flask.grade < Glyph.RICH)) {
                        note(q, g, "too_thin");
                        q.again = 0;
                        q.speed = 1;
                        q.mana = 1;
                        break;
                    }
                    if (q.hand == null) {
                        note(q, g, "empty_hand");
                    } else {
                        WritStone st = stone(q);
                        double speed = q.speed * (st == WritStone.NETHER_BRICKS ? 1.25 : st == WritStone.MAGMA ? 2 : 1) * ("fire".equals(dialect) ? 1.25 : 1)
                                * (lang.temper() == WritTemper.HASTY ? 1 + WritTemper.HASTY_SPEED : lang.temper() == WritTemper.PATIENT ? 1 - WritTemper.PATIENT_SLOW : 1);
                        double mana = q.mana * (st == WritStone.GRANITE ? 0.9 : 1);
                        m.at(q.writ, WritGrid.key(q.c, q.r));
                        String bad = m.deed(q.hand, g.op() == Glyph.Op.THIRD ? 2 : g.arg(), new Bend(1 + q.again, q.element, speed, mana, q.great, q.flask.mana > 0 ? q.flask : null));
                        note(q, g, bad == null ? "worked" : bad);
                        if (bad != null) fail(bad);
                        // Amethyst echoes: the nearest same deed elsewhere on the wall works the hand once more, as its own stone bends it.
                        Long echo = bad == null && g.op() == Glyph.Op.DEED && q.hand != null ? echo(q, g) : null;
                        if (echo != null) {
                            WritStone at = lang.stone().apply(echo);
                            double es = (at == WritStone.NETHER_BRICKS ? 1.25 : at == WritStone.MAGMA ? 2 : 1) * ("fire".equals(dialect) ? 1.25 : 1);
                            m.at(q.writ, echo);
                            String eb = m.deed(q.hand, g.arg(), new Bend(1, q.element, es, at == WritStone.GRANITE ? 0.9 : 1, false, null));
                            if (eb == null) retag(q, "echoed");
                            m.at(q.writ, WritGrid.key(q.c, q.r));
                        }
                    }
                    // Purpur floats: after a deed there, the quill turns to face up.
                    if (stone(q) == WritStone.PURPUR) q.dir = UP;
                    q.again = 0;
                    if (--q.imbued <= 0) q.element = null;
                    q.speed = 1;
                    q.mana = 1;
                }
                case IS -> {
                    note(q, g, null);
                    WritStone st = stone(q);
                    Glyph mark = ahead(q, Glyph.Op.MARK);
                    // Quartz is precise: with something on the Shelf, an Is there asks for that very item, not its kind (no mark needed).
                    boolean precise = st == WritStone.QUARTZ && m.shelf() > 0;
                    if (!precise && (mark == null || mark.element() || mark.source())) {
                        fail("no_mark", retag(q, "no_mark"));
                        break;
                    }
                    if (precise) {
                        boolean yes = q.hand != null && m.same(q.hand);
                        // A mark after it is passed over as usual, so a sorter's layout holds; the turn is made at it.
                        if (mark != null && !mark.element() && !mark.source()) {
                            if (!onto(q, mark, yes ? "matched" : "unmatched")) return "beats";
                        } else retag(q, yes ? "matched" : "unmatched");
                        if (g.arg() == 1 && "corrosive".equals(dialect)) yes = !yes;
                        if (yes) q.dir = (q.dir + 1) % 4;
                        break;
                    }
                    boolean yes = test(q, mark.of());
                    // Gilded blackstone reads the next two marks: either one counts.
                    if (st == WritStone.GILDED) {
                        if (!onto(q, mark, yes ? "matched" : "unmatched")) return "beats";
                        Glyph second = ahead(q, Glyph.Op.MARK);
                        if (second != null && !second.element()) {
                            yes |= test(q, second.of());
                            if (!onto(q, second, yes ? "matched" : "unmatched")) return "beats";
                        }
                    } else if (!onto(q, mark, yes ? "matched" : "unmatched")) return "beats";
                    // Corrosive: an Is cut mirrored means "is not".
                    if (g.arg() == 1 && "corrosive".equals(dialect)) yes = !yes;
                    // Obsidian is inert: an Is there never branches.
                    if (yes && st != WritStone.OBSIDIAN) q.dir = (q.dir + 1) % 4;
                }
                case AGAIN -> {
                    note(q, g, null);
                    WritStone st = stone(q);
                    int n = numeral(q);
                    if (n < 0) return "beats";
                    // Blackstone and dripstone count one higher (up to V); a Force writ's Again goes up to VI.
                    boolean higher = st == WritStone.BLACKSTONE || st == WritStone.DRIPSTONE;
                    int most = "force".equals(dialect) ? 6 : higher ? 5 : 4;
                    q.again = Math.min(most, Math.max(1, n) + (higher ? 1 : 0));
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
                    H other = q.hand == null ? null : q.weigh > 0 ? m.part(q.hand, q.weigh) : m.split(q.hand);
                    note(q, g, "split");
                    if (quills < MOST_QUILLS) {
                        Q<H> twin = new Q<>(quills++, q.c, q.r, (q.dir + 1) % 4, other);
                        twin.writ = q.writ;
                        twin.calls.addAll(q.calls);
                        for (int i = 0; i < q.calls.size(); i++) twin.flasks.push(new double[4]);
                        twin.tally = q.tally;
                        twin.weigh = q.weigh;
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
                    WritStone st = stone(q);
                    // Red nether bricks: Imbue Fire costs no ink there, and Water or Ice won't take.
                    boolean quenched = st == WritStone.RED_NETHER_BRICKS && ("water".equals(mark.of()) || "ice".equals(mark.of()));
                    if (st == WritStone.RED_NETHER_BRICKS && "fire".equals(mark.of())) ink -= inkFor(q, g);
                    boolean ours = mark.of().equals(element) && !quenched;
                    if (!onto(q, mark, ours ? "imbued" : "imbue_dim")) return "beats";
                    if (ours) {
                        q.element = mark.of();
                        // Amethyst: an Imbue there bends the next two deeds.
                        q.imbued = st == WritStone.AMETHYST ? 2 : 1;
                    }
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
                case TALLY -> {
                    note(q, g, null);
                    Glyph bell = ahead(q, Glyph.Op.BELL);
                    if (bell != null) {
                        if (!onto(q, bell, null)) return "beats";
                        int n = number(q);
                        if (n < 0) return "beats";
                        if (n < 1 || n > BELLS) {
                            fail("no_bell", retag(q, "no_bell"));
                            break;
                        }
                        q.tally = clamp(m.bell(n));
                        retag(q, "counted");
                        break;
                    }
                    Glyph mark = ahead(q, Glyph.Op.MARK);
                    if (mark == null || !mark.source()) {
                        fail("no_mark", retag(q, "no_mark"));
                        break;
                    }
                    long at = WritGrid.key(q.c + DC[q.dir], q.r + DR[q.dir]);
                    q.tally = clamp(switch (mark.of()) {
                        case "hand" -> q.hand == null ? 0 : m.count(q.hand);
                        case "wait" -> m.waiting();
                        case "mana" -> m.gauge();
                        case "heat" -> q.writ == 0 ? heat.getOrDefault(at, 0) : 0;
                        case "signal" -> Math.max(0, Math.min(15, m.signal(q.writ, at)));
                        case "shelf" -> m.shelf();
                        default -> 0;
                    });
                    if (!onto(q, mark, "counted")) return "beats";
                }
                case ADD, LESS -> {
                    note(q, g, null);
                    int n = number(q);
                    if (n < 0) return "beats";
                    q.tally = clamp(q.tally + (g.op() == Glyph.Op.ADD ? n : -n));
                    retag(q, "counted");
                }
                case OVER -> {
                    note(q, g, null);
                    int n = number(q);
                    if (n < 0) return "beats";
                    boolean more = q.tally > n;
                    if (more) q.dir = (q.dir + 1) % 4;
                    retag(q, more ? "matched" : "unmatched");
                }
                case WEIGH -> {
                    q.weigh = q.tally;
                    note(q, g, "weighed");
                }
                case VESSEL -> {
                    long here = WritGrid.key(q.c, q.r);
                    int kept = clamp(m.vessel(q.writ, here));
                    m.vessel(q.writ, here, q.tally);
                    q.tally = kept;
                    note(q, g, "swapped");
                }
                case SKIP -> {
                    note(q, g, "skipped");
                    WritGrid grid = grids.get(q.writ);
                    for (int left = q.tally; left > 0; ) {
                        int c = q.c + DC[q.dir], r = q.r + DR[q.dir];
                        if (!grid.has(c, r)) break;
                        q.c = c;
                        q.r = r;
                        if (grid.at(c, r) != null) left--;
                    }
                }
                case STOW -> {
                    if (q.hand == null) note(q, g, "empty_hand");
                    else if (m.stow(q.hand)) {
                        q.hand = null;
                        note(q, g, "stowed");
                    } else note(q, g, "shelf_full");
                }
                case FETCH -> {
                    if (q.hand != null) note(q, g, "hand_full");
                    else {
                        q.hand = m.fetch();
                        note(q, g, q.hand == null ? "shelf_empty" : "fetched");
                    }
                }
                case RING -> {
                    m.ring(q.writ, WritGrid.key(q.c, q.r), Math.min(15, q.tally));
                    Long echo = echo(q, g);
                    if (echo != null) m.ring(q.writ, echo, Math.min(15, q.tally));
                    note(q, g, echo != null ? "echoed" : "rang");
                }
                case DRAW -> {
                    double want = q.tally > 0 ? q.tally : Glyph.DRAW_PLAIN;
                    double got = m.draw(want);
                    // A Draw into a richer flask thins it all back to grade 0.
                    q.flask.mana += got;
                    q.flask.grade = 0;
                    q.chill = 0;
                    q.lastTurn = 0;
                    note(q, g, got > 0 ? "drew" : "no_mana");
                }
                case PRESS -> {
                    long here = WritGrid.key(q.c, q.r);
                    if (q.flask.mana <= 0) note(q, g, "no_flask");
                    else if (q.flask.grade >= (q.writ == 0 ? Math.min(Glyph.CROWN_GRADE, Glyph.mostGrade(tier)) : Glyph.mostGrade(tier)))
                        note(q, g, "pressed_full");
                    else if (q.chill + 1e-9 >= Glyph.CHILL * (q.flask.grade + 1)) {
                        q.flask.grade++;
                        q.chill = 0;
                        q.lastTurn = 0;
                        note(q, g, "pressed");
                    } else {
                        // Pressed while hot: the flask bursts, its Mana lost and the cell scorched.
                        q.flask.mana = 0;
                        q.flask.grade = 0;
                        q.chill = 0;
                        if (q.writ == 0) heat.merge(here, BURST_HEAT, Integer::sum);
                        note(q, g, "burst");
                    }
                }
                case FEED -> {
                    if (q.flask.mana <= 0) {
                        note(q, g, "no_flask");
                        break;
                    }
                    // Noted first, so the step keeps the grade it fed.
                    note(q, g, "fed");
                    m.feed(q.writ, q.flask.grade, q.flask.mana);
                    q.flask.mana = 0;
                    q.flask.grade = 0;
                    q.chill = 0;
                    q.lastTurn = 0;
                }
                case VENT -> {
                    if (q.flask.mana > 0) m.vent(q.flask.mana * Glyph.VENT_KEEPS);
                    q.flask.mana = 0;
                    q.flask.grade = 0;
                    note(q, g, "vented");
                }
                case BELL -> {
                    note(q, g, null);
                    int n = number(q);
                    if (n < 0) return "beats";
                    if (n < 1 || n > BELLS) {
                        fail("no_bell", retag(q, "no_bell"));
                        break;
                    }
                    m.ringBell(n, q.tally);
                    retag(q, "rang");
                }
                case GATE -> {
                    WritStone st = stone(q);
                    long here = WritGrid.key(q.c, q.r);
                    Long to = gates.get(q.writ).get(here);
                    if (to == null && Long.valueOf(here).equals(lone.get(q.writ))) to = loneGate(q, here, st);
                    note(q, g, to == null ? "unpaired" : "gate");
                    if (to != null) {
                        q.c = WritGrid.col(to);
                        q.r = WritGrid.row(to);
                        // Purpur: stepping through a Gate there costs no beat.
                        if (st != WritStone.PURPUR && !beat(q)) return "beats";
                        Glyph there = grids.get(q.writ).glyphs().get(to);
                        ink += inkFor(q, there);
                        note(q, there, "gate");
                    }
                }
            }
            return null;
        }

        /** Whether the hand is of {@code kind}; a Psychic writ's empty hand peeks at the next stack waiting. */
        boolean test(Q<H> q, String kind) {
            if (q.hand != null) return m.is(q.hand, kind);
            return "psychic".equals(dialect) && m.peekIs(kind);
        }

        /**
         * The cell an amethyst glyph echoes to: the nearest other cell of the crown with the same glyph (same deed, same
         * numeral-less Ring), or null off amethyst or when there's none.
         */
        Long echo(Q<H> q, Glyph g) {
            if (q.writ != 0 || stone(q) != WritStone.AMETHYST) return null;
            long here = WritGrid.key(q.c, q.r);
            Long best = null;
            int bd = Integer.MAX_VALUE;
            for (Map.Entry<Long, Glyph> e : grids.get(0).glyphs().entrySet()) {
                Glyph o = e.getValue();
                if (e.getKey() == here || o.op() != g.op() || o.arg() != g.arg() || !usable(o)) continue;
                int d = Math.abs(WritGrid.col(e.getKey()) - q.c) + Math.abs(WritGrid.row(e.getKey()) - q.r);
                if (d < bd) {
                    bd = d;
                    best = e.getKey();
                }
            }
            return best;
        }

        /**
         * Where a Gate with no partner sends the quill: on end stone, to the nearest other Gate on the wall; in a Void writ,
         * to the mirror cell across the wall. Null: nowhere.
         */
        Long loneGate(Q<H> q, long here, WritStone st) {
            WritGrid grid = grids.get(q.writ);
            if (st == WritStone.END_STONE) {
                Long best = null;
                int bestD = Integer.MAX_VALUE;
                for (Map.Entry<Long, Glyph> e : grid.glyphs().entrySet()) {
                    if (e.getKey() == here || e.getValue().op() != Glyph.Op.GATE) continue;
                    int d = Math.abs(WritGrid.col(e.getKey()) - q.c) + Math.abs(WritGrid.row(e.getKey()) - q.r);
                    if (d < bestD) {
                        bestD = d;
                        best = e.getKey();
                    }
                }
                if (best != null) return best;
            }
            if ("void".equals(dialect)) {
                int lc = Integer.MAX_VALUE, hc = Integer.MIN_VALUE, lr = Integer.MAX_VALUE, hr = Integer.MIN_VALUE;
                for (long k : grid.cells()) {
                    lc = Math.min(lc, WritGrid.col(k));
                    hc = Math.max(hc, WritGrid.col(k));
                    lr = Math.min(lr, WritGrid.row(k));
                    hr = Math.max(hr, WritGrid.row(k));
                }
                long mirror = WritGrid.key(lc + hc - q.c, lr + hr - q.r);
                if (mirror != here && grid.cells().contains(mirror)) return mirror;
            }
            return null;
        }

        /** Gives the last step (the glyph the quill acted on, before any numeral it read) its outcome; says which step. */
        int retag(Q<H> q, String note) {
            for (int i = steps.size() - 1; i >= 0; i--) {
                Step s = steps.get(i);
                if (s.quill() != q.id || s.op() == Glyph.Op.NUM) continue;
                steps.set(i, new Step(s.quill(), s.col(), s.row(), s.op(), s.word(), q.hand == null ? null : m.name(q.hand), s.ink(), note, s.writ(), q.tally,
                        grade(q), cool(q), q.hand == null ? null : m.item(q.hand)));
                return i;
            }
            return steps.size() - 1;
        }
    }
}
