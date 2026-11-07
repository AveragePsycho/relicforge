package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneDef;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Inscription Table's script (rf191): the real runes of Runic Awling, drawn dot to dot on the slate's lattice.
 * Each affix slot of a work is inscribed with a <em>word</em> of one to three runes (more for rarer work), and the
 * more complicated the work, the more of those runes must be drawn from memory:
 * <ul>
 *   <li>{@link Mode#GUIDED}: the rune is shown on the lattice; once the quill touches it the guide fades (faster for
 *       rarer work), so a smith who knows it isn't slowed by it.</li>
 *   <li>{@link Mode#MEMORY}: the rune is only glimpsed when it comes up, and gone as soon as the quill touches the
 *       lattice. A rune the smith has drawn cleanly three times before ({@link #KNOWN}) is glimpsed half as long.</li>
 * </ul>
 * How many runes go from memory is the work's {@link #complexity}: its rank, its extra elements and a fusion's
 * extra relic each add one. A rune reads the same however it's turned or which end it's drawn from (a
 * {@link Stroke}'s canonical shape), so only the shape counts, not where it's drawn.
 *
 * <p>Each rune drawn is {@link #mark}ed: a wrong shape <b>breaks</b> it (it barely holds, and at Fabled and Mythic it
 * leaves a flaw); a right one is as strong as it is quick, against a par set by its length. A right rune drawn with
 * the guide hidden, quickly, <b>over-inscribes</b>: that slot's rolls get a second chance (see
 * {@code ArtifactGenerator.forge}). The smith may hide the guide of a guided rune themselves to try for it.
 */
public final class RuneScript {
    private RuneScript() {}

    public enum Mode { GUIDED, MEMORY }

    /** Clean draws of a rune before the smith knows it (its glimpse halves). */
    public static final int KNOWN = 3;
    /** A broken rune's strength: it barely holds. */
    public static final double BROKEN = 0.1;
    /** The slowest a right rune scores (three times its par or slower). */
    public static final double SLOWEST = 0.7;
    /** How quick (as strength) a hidden rune must be to over-inscribe. */
    public static final double OVER = 0.85;

    /**
     * Expandable stations (E8): the Inlay Bench as built. {@code size} is the desk's length (1 to 3): each section past
     * the first lets the smith swap one pair of neighbours round the binding ring before it binds ({@link Weave#seat}).
     * Bookshelves lengthen a memory rune's glimpse by a fifth each; a lectern with a written rune book shows the first
     * memory rune guided (but it can't over-inscribe); a copper tray keeps a broken rune on Fabled or Mythic work from
     * leaving a flaw, but over-inscribing then takes {@link #TRAY_OVER}; an amethyst cluster makes the ring ring louder
     * (each link {@link Weave#AMETHYST} instead of {@link Weave#LINK}).
     */
    public record Desk(int size, int shelves, boolean runeBook, boolean copperTray, boolean amethyst) {
        public static final Desk NONE = new Desk(1, 0, false, false, false);

        public static Desk of(Rig rig) {
            if (rig == null || rig.station().isEmpty()) return NONE;
            return new Desk(rig.size(), Math.min(3, rig.count("bookshelf")), rig.has("rune_book"), rig.has("copper_tray"), rig.has("amethyst"));
        }

        /** Swaps of neighbours on the ring before it binds: one a desk section past the first. */
        public int swaps() {
            return Math.max(0, Math.min(2, size - 1));
        }

        /** A memory rune's glimpse at this desk. */
        public int glimpse(Rarity r, boolean known) {
            return (int) Math.round(RuneScript.glimpse(r, known) * (1 + 0.2 * Math.max(0, Math.min(3, shelves))));
        }

        /** How quick a hidden rune must be to over-inscribe here. */
        public double over() {
            return copperTray ? TRAY_OVER : OVER;
        }

        /** Each link's pull round the ring. */
        public double link() {
            return amethyst ? Weave.AMETHYST : Weave.LINK;
        }
    }

    /** With a copper tray, how quick a hidden rune must be to over-inscribe. */
    public static final double TRAY_OVER = 0.9;

    /** The script at a desk with a rune book: the first memory rune shown guided. Returns its index (or -1) in {@code out}. */
    public static int book(List<Glyph> script, Desk desk) {
        if (desk == null || !desk.runeBook()) return -1;
        for (int i = 0; i < script.size(); i++) {
            Glyph g = script.get(i);
            if (g.mode() == Mode.MEMORY) {
                script.set(i, new Glyph(g.slot(), g.id(), g.clause(), g.shape(), Mode.GUIDED, g.known()));
                return i;
            }
        }
        return -1;
    }

    /** Marks a rune at a desk: the copper tray's higher bar, and a rune read from the book can't over-inscribe. */
    public static Mark mark(Glyph g, Drawn d, Desk desk, boolean fromBook) {
        Mark m = mark(g, d);
        if (!m.over()) return m;
        if (fromBook || (desk != null && m.strength() < desk.over())) return new Mark(m.strength(), m.broken(), false);
        return m;
    }

    /** One rune to draw: the slot it inscribes, the rune, how it's shown, and whether the smith knows it. */
    public record Glyph(int slot, String id, String clause, String shape, Mode mode, boolean known) {
        public Glyph {
            shape = Stroke.canonical(shape);
        }

        /** Turns in the rune plus two: the dots it joins. */
        public int dots() {
            return shape.length() + 2;
        }

        /** "slot|id|clause|shape|mode|known", as the open packet carries it. */
        public String encode() {
            return slot + "|" + id + "|" + clause + "|" + shape + "|" + mode.name() + "|" + (known ? 1 : 0);
        }

        public static Glyph decode(String s) {
            String[] p = s.split("\\|", -1);
            if (p.length != 6) return null;
            try {
                return new Glyph(Integer.parseInt(p[0]), p[1], p[2], p[3], Mode.valueOf(p[4]), "1".equals(p[5]));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    /** A rune as drawn: the stroke, how long it took (ticks from the first dot to the last), and whether the guide was hidden. */
    public record Drawn(Stroke stroke, int ticks, boolean hidden) {
        /** "ticks|hidden|q,r;q,r;...", as the result packet carries it. */
        public String encode() {
            return ticks + "|" + (hidden ? 1 : 0) + "|" + stroke.encode();
        }

        public static Drawn decode(String s) {
            String[] p = s.split("\\|", 3);
            if (p.length != 3) return null;
            try {
                Stroke st = p[2].isEmpty() ? new Stroke(List.of()) : Stroke.decode(p[2]);
                return st == null ? null : new Drawn(st, Math.max(0, Integer.parseInt(p[0])), "1".equals(p[1]));
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    /** How a drawn rune went. */
    public record Mark(double strength, boolean broken, boolean over) {}

    /** Runes per slot: one for Common and Uncommon work, two for Rare and Fabled, three for Mythic. */
    public static int wordLength(Rarity r) {
        return switch (r) {
            case COMMON, UNCOMMON -> 1;
            case RARE, FABLED -> 2;
            case MYTHIC -> 3;
        };
    }

    /** How many runes go from memory: the work's rank (Common 0 .. Mythic 4), one per element past the first, one for a fusion. */
    public static int complexity(Rarity r, int elements, boolean fusion) {
        return r.ordinal() + Math.max(0, elements - 1) + (fusion ? 1 : 0);
    }

    /** The longest rune (in turns) a work of this rank asks for, and the shortest. */
    static int maxTurns(Rarity r) {
        return r.atLeast(Rarity.FABLED) ? 5 : r.atLeast(Rarity.UNCOMMON) ? 4 : 3;
    }

    static int minTurns(Rarity r) {
        return r.atLeast(Rarity.RARE) ? 2 : 1;
    }

    /**
     * The script for a work: {@code slots} words of {@link #wordLength} runes, every rune different, picked from
     * {@code book} by the work's seed (so it's the same every time for the same work), with {@link #complexity} of
     * them (at most all) from memory. {@code known} is the smith's known rune ids.
     */
    public static List<Glyph> plan(long seed, Rarity rarity, int elements, boolean fusion, int slots, Collection<RuneDef> book,
                                   Set<String> known) {
        SeededRandom r = new SeededRandom(seed).fork("script");
        List<RuneDef> pool = new ArrayList<>();
        for (RuneDef d : book) {
            int turns = d.shape().length();
            if (turns >= minTurns(rarity) && turns <= maxTurns(rarity) && fits(d.shape())) pool.add(d);
        }
        if (pool.isEmpty()) for (RuneDef d : book) if (fits(d.shape())) pool.add(d);
        pool.sort(Comparator.comparing(RuneDef::id));
        int per = wordLength(rarity), total = slots * per;
        List<RuneDef> picked = new ArrayList<>();
        for (int i = 0; i < total && !pool.isEmpty(); i++) picked.add(pool.remove(r.nextInt(pool.size())));
        // Which go from memory: a seeded shuffle of the places, the first few of it.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < picked.size(); i++) order.add(i);
        for (int i = order.size() - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            int t = order.get(i);
            order.set(i, order.get(j));
            order.set(j, t);
        }
        Set<Integer> memory = new HashSet<>(order.subList(0, Math.min(order.size(), complexity(rarity, elements, fusion))));
        List<Glyph> out = new ArrayList<>();
        for (int i = 0; i < picked.size(); i++) {
            RuneDef d = picked.get(i);
            out.add(new Glyph(i / per, d.id(), d.clause().id(), d.shape(), memory.contains(i) ? Mode.MEMORY : Mode.GUIDED,
                    known.contains(d.id())));
        }
        return out;
    }

    /** Whether a shape can be laid on the slate at all. */
    static boolean fits(String shape) {
        return place(shape) != null;
    }

    /**
     * Where the guide shows a rune: drawn from whichever start and heading puts its middle nearest the slate's
     * centre (the same every time), or null if it can't fit.
     */
    public static Stroke place(String shape) {
        Stroke best = null;
        double bestD = Double.MAX_VALUE;
        for (int dir = 0; dir < 6; dir++) {
            Stroke s0 = Stroke.draw(shape, new Hex(0, 0), dir);
            double cx = 0, cy = 0;
            for (Hex h : s0.points()) {
                double[] p = h.screen(1);
                cx += p[0];
                cy += p[1];
            }
            cx /= s0.points().size();
            cy /= s0.points().size();
            Hex shift = Hex.nearest(-cx, -cy, 1);
            Stroke s = Stroke.draw(shape, shift, dir);
            if (!Slate.fits(s) || s.problem() != null) continue;
            double d = 0;
            for (Hex h : s.points()) {
                double[] p = h.screen(1);
                d += p[0] * p[0] + p[1] * p[1];
            }
            // Prefer the rune lying flat-ish (heading east or west) when it's a tie.
            d += (dir % 3 == 0 ? 0 : 0.01);
            if (d < bestD) {
                bestD = d;
                best = s;
            }
        }
        return best;
    }

    /** Glimpse of a memory rune, in ticks: two and a half seconds for Common work down to a little over one for Mythic; halved if known. */
    public static int glimpse(Rarity r, boolean known) {
        int t = 50 - 6 * r.ordinal();
        return known ? t / 2 : t;
    }

    /** How long a guided rune's guide takes to fade once the quill touches it, in ticks: four seconds for Common, under two for Mythic. */
    public static int fade(Rarity r) {
        return 80 - 12 * r.ordinal();
    }

    /** How visible a guided rune's guide is, {@code since} ticks after the quill touched it (-1: not yet): 1 down to a faint 0.15. */
    public static double guide(Rarity r, int since) {
        if (since < 0) return 1;
        return Math.max(0.15, 1 - since / (double) fade(r));
    }

    /** Par for a rune, in ticks: a breath to start and a quarter second a dot. */
    public static int par(Glyph g) {
        return 8 + 5 * g.dots();
    }

    /** How quick a right rune was: full strength within par, falling to {@link #SLOWEST} at three times it. */
    public static double speed(Glyph g, int ticks) {
        int par = par(g);
        if (ticks <= par) return 1;
        return Math.max(SLOWEST, 1 - (1 - SLOWEST) * (ticks - par) / (2.0 * par));
    }

    /** Whether {@code drawn} is {@code g}'s rune (any place, any turn, either end). */
    public static boolean reads(Glyph g, Stroke drawn) {
        return drawn != null && drawn.problem() == null && drawn.canonical().equals(g.shape());
    }

    /** Marks a rune as drawn. A memory rune is always drawn hidden. */
    public static Mark mark(Glyph g, Drawn d) {
        if (d == null || !reads(g, d.stroke())) return new Mark(BROKEN, true, false);
        double s = speed(g, d.ticks());
        boolean hidden = d.hidden() || g.mode() == Mode.MEMORY;
        return new Mark(s, false, hidden && s >= OVER);
    }

    /** Per slot, the mean strength of its runes ({@code marks} in script order). */
    public static List<Double> strengths(List<Glyph> script, List<Mark> marks, int slots) {
        double[] sum = new double[slots];
        int[] n = new int[slots];
        for (int i = 0; i < Math.min(script.size(), marks.size()); i++) {
            int s = script.get(i).slot();
            if (s < 0 || s >= slots) continue;
            sum[s] += marks.get(i).strength();
            n[s]++;
        }
        List<Double> out = new ArrayList<>();
        for (int s = 0; s < slots; s++) out.add(n[s] == 0 ? BROKEN : sum[s] / n[s]);
        return out;
    }

    /** How many candidates a slot this strong earns: three, two, or just the roll as it came. */
    public static int choices(double strength) {
        return strength >= 0.8 ? 3 : strength >= 0.55 ? 2 : 1;
    }
}
