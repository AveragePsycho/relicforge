package com.jams.relicforge.core.fight;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * rf485: a boss that reads the fight instead of the build (difficulty/build-aware-difficulty.md, Jams's answers D1-D8,
 * all A). Nothing here looks at what a player carries: only how fast the boss is losing, what is hurting it and how.
 *
 * <ul>
 *   <li><b>Pace (D4A).</b> Each boss has a shortest fight it means to give ({@link #paceSeconds}). While its bar falls
 *       faster than that it is under {@link #pressure}, and only then does anything below happen. A player who is
 *       slower than the pace (a new one, a weak build) never meets any of it (D6A).</li>
 *   <li><b>Stage gates (D3A).</b> A blow can't carry it past its next stage line ({@link #gateFloor}): it stops on the
 *       line, changes, and only then can be pushed toward the next.</li>
 *   <li><b>Plating (D4A).</b> Under pressure it shores itself up: a pool of plating that takes a share of every blow
 *       until it's broken, and breaks twice as fast to anything but what it has hardened against.</li>
 *   <li><b>Adaptation (D5A).</b> The element (or plain physical harm) doing most of the work is the one it hardens
 *       against, up to {@link #ADAPT_MAX}; switching to something else halves what it had built.</li>
 *   <li><b>Tactics (D5A).</b> It keeps a share of how it's being fought (from the air, from range, through summons) and,
 *       under pressure, answers the habit with a {@link Tactic} counter. Control chains are {@link ControlShrug}'s.</li>
 * </ul>
 * Everything is per fight: a reset or a death forgets it all. Pure.
 */
public final class FightRead {
    /** How far ahead of pace (as a share of its bar) counts as full pressure. */
    public static final double AHEAD_FULL = 0.15;
    /** Plating: grown each second at full pressure, its most, the share of a blow it takes, and its fade each second off pace (shares of max health). */
    public static final double PLATING_RATE = 0.12, PLATING_CAP = 0.30, PLATING_ABSORB = 0.7, PLATING_FADE = 0.03;
    /** A blow of anything but what it has hardened against breaks this many times its share of plating. */
    public static final double OFF_ELEMENT_BREAK = 2.0;
    /** Adaptation: the most it cuts the element it's hardened against, seconds to full at full pressure, seconds to lose it off pace. */
    public static final double ADAPT_MAX = 0.5, ADAPT_SECONDS = 9, UNADAPT_SECONDS = 24;
    /** What it keeps of its adaptation when the element doing most of the work changes. */
    public static final double SWITCH_KEEP = 0.5;
    /** The share of recent harm an element needs to be the one it hardens against; recent harm fades by this each second. */
    public static final double DOMINANT = 0.5, SHARE_FADE = 0.93;
    /** Tactics: each sample's weight, the share that counts as a habit, and ticks between two answers to one habit. */
    public static final double TACTIC_WEIGHT = 0.15, HABIT = 0.5;
    public static final int COUNTER_COOLDOWN = 300;
    /** What an opt-in writ (D7A) does: the fight it means to give runs half again as long (so it's pushed sooner), plating deeper, adaptation and answers quicker. */
    public static final double WRIT_PACE = 0.65, WRIT_PLATING = 1.5, WRIT_QUICKER = 0.65;

    /** How it's being fought, as it answers (control chains are {@link ControlShrug}'s). */
    public enum Tactic {
        /** From the air: it pulls them down. */
        AIR,
        /** From out of reach: it reels them in. */
        RANGE,
        /** Through summons: it sweeps them away. */
        SUMMONS
    }

    /**
     * The shortest fight a boss with {@code health} on its sheet means to give, seconds: 75 for the Lobby's 240, 150 for
     * the Library's 500, along the line between (never under 45 nor over 180). rf511: was 45-90 (Jams 2026-10-23: bosses
     * still went down a little too fast).
     */
    public static double paceSeconds(double health) {
        return Math.max(45, Math.min(180, 75 + 75 * (health - 240) / 260.0));
    }

    private final double paceTicks;
    private boolean writ;
    private long start = -1;
    private final Map<String, Double> shares = new LinkedHashMap<>();
    private String adapted = "";
    private double adapt, plating;
    private final double[] tactics = new double[Tactic.values().length];
    private final long[] ready = new long[Tactic.values().length];
    private final ControlShrug control = new ControlShrug();
    /** For the fight report. */
    private final Map<String, Double> dealt = new LinkedHashMap<>();
    private double gated, plated, resisted;
    /** rf489: the generic stage lines (bosses with no stages of their own): lines passed, and when the one held lets go (-1: none held). */
    private int linesPassed;
    private long lineUntil = -1;
    private final int[] answered = new int[Tactic.values().length];
    private int shrugs;
    private double peak;
    /** rf511: whether its phase ward is up, the share of max health of the line it was last raised on (wards go up once a line), and wards raised. */
    private boolean warded;
    private double wardLine = 2;
    private int wards;

    public FightRead(double paceSeconds, boolean writ) {
        this.paceTicks = Math.max(20, paceSeconds * 20);
        this.writ = writ;
    }

    public boolean writ() {
        return writ;
    }

    /** Files a writ on it (only before the fight starts). */
    public boolean file() {
        if (writ || started()) return false;
        writ = true;
        return true;
    }

    public boolean started() {
        return start >= 0;
    }

    public long start() {
        return start;
    }

    private double pace() {
        return writ ? paceTicks / WRIT_PACE : paceTicks;
    }

    /**
     * How far ahead of its pace it is losing, 0 (on pace or behind it) to 1, given the share of its bar gone. 0 before the
     * first blow.
     */
    public double pressure(long now, double lostShare) {
        if (start < 0) return 0;
        double expected = (now - start) / pace();
        return clamp((lostShare - expected) / AHEAD_FULL);
    }

    /** Once a second while the fight's on. */
    public void second(long now, double lostShare) {
        double p = pressure(now, lostShare);
        peak = Math.max(peak, p);
        double cap = PLATING_CAP * (writ ? WRIT_PLATING : 1);
        plating = p > 0 ? Math.min(cap, plating + p * PLATING_RATE) : Math.max(0, plating - PLATING_FADE);
        double quick = writ ? WRIT_QUICKER : 1;
        adapt = p > 0 ? Math.min(1, adapt + p / (ADAPT_SECONDS * quick)) : Math.max(0, adapt - 1 / UNADAPT_SECONDS);
        shares.replaceAll((k, v) -> v * SHARE_FADE);
        String d = dominant(shares, DOMINANT);
        if (!d.isEmpty() && !d.equals(adapted)) {
            if (!adapted.isEmpty()) adapt *= SWITCH_KEEP;
            adapted = d;
        }
    }

    /** What a blow does after it: its damage left, and what took the rest. */
    public record Blow(double amount, double resisted, double plated, boolean broke) {}

    /**
     * A blow of {@code element} ("physical" for plain harm) for {@code amount}, its max health {@code max}: starts the
     * fight's clock, counts toward what it hardens against, then its adaptation and plating take their share.
     */
    public Blow take(long now, String element, double amount, double max) {
        if (amount <= 0) return new Blow(amount, 0, 0, false);
        if (start < 0) start = now;
        shares.merge(element, amount, Double::sum);
        dealt.merge(element, amount, Double::sum);
        double cut = element.equals(adapted) ? ADAPT_MAX * adapt : 0;
        double left = amount * (1 - cut);
        double pool = plating * max, took = 0;
        boolean broke = false;
        if (pool > 0) {
            took = Math.min(left * PLATING_ABSORB, pool);
            double cost = took * (!adapted.isEmpty() && !element.equals(adapted) ? OFF_ELEMENT_BREAK : 1);
            pool = Math.max(0, pool - cost);
            broke = pool <= 0;
            plating = max > 0 ? pool / max : 0;
            left -= took;
        }
        resisted += amount - amount * (1 - cut);
        plated += took;
        return new Blow(left, amount * cut, took, broke);
    }

    /** rf489: the shares of max health a boss with no stages of its own is held on, highest first, and ticks each holds. */
    public static final double[] LINES = {2.0 / 3.0, 1.0 / 3.0};
    public static final int LINE_HOLD = 80;

    /**
     * rf489: for a boss with no stages of its own (D3A across the mod), the lowest its health may go now, or -1 for none:
     * a burst stops on each of {@link #LINES} and is held there {@link #LINE_HOLD} ticks (its phase beat) before the
     * next can be reached.
     */
    public double lineFloor(double max, long now) {
        if (lineUntil >= 0 && now >= lineUntil) {
            linesPassed++;
            lineUntil = -1;
        }
        if (linesPassed >= LINES.length) return -1;
        return Math.max(1, max * LINES[linesPassed] - 0.5);
    }

    /** rf489: a blow was stopped on the current line; true the first time (its hold starts now, and the tell plays). */
    public boolean lineHeld(long now) {
        if (lineUntil >= 0) return false;
        lineUntil = now + LINE_HOLD;
        return true;
    }

    // --- phase wards (rf511) ------------------------------------------------------------------------------------------

    /** Most ward knots a ward calls up (before a writ's one more), and each knot's health: its share of the boss's max, never under the least. */
    public static final int KNOTS_MAX = 4;
    public static final double KNOT_SHARE = 0.04, KNOT_LEAST = 20;
    /** Each live knot mends the boss this share of its max health a second. */
    public static final double KNOT_MEND = 0.005;
    /** A line counts as new for a ward when it's this far (share of max) under the last one warded. */
    static final double WARD_GAP = 0.05;

    /** How many knots a ward calls up for {@code fighters} players: two, one more for each fighter past the first. */
    public static int knots(int fighters, boolean writ) {
        return Math.min(KNOTS_MAX, 2 + Math.max(0, fighters - 1)) + (writ ? 1 : 0);
    }

    public int knots(int fighters) {
        return knots(fighters, writ);
    }

    /** A knot's health for a boss of {@code max}. */
    public static double knotHealth(double max) {
        return Math.max(KNOT_LEAST, max * KNOT_SHARE);
    }

    /**
     * A blow was stopped on the line at {@code floor} (health) of {@code max}: true when that raises its ward (the
     * first time on this line), and it takes no harm until {@link #unward}.
     */
    public boolean ward(double floor, double max) {
        if (warded || max <= 0) return false;
        double line = floor / max;
        if (line > wardLine - WARD_GAP) return false;
        warded = true;
        wardLine = line;
        wards++;
        return true;
    }

    public boolean warded() {
        return warded;
    }

    /** Its knots are all gone: the ward breaks. */
    public void unward() {
        warded = false;
    }

    public int wards() {
        return wards;
    }

    /** Notes damage a stage line held back, for the report. */
    public void gated(double amount) {
        gated += Math.max(0, amount);
    }

    /**
     * The lowest its health may go now, or -1 for no line (its last stage). {@code thresholds} are its stage lines as
     * shares of max, highest first; {@code stage} the stage it's on; while it's changing the line is the next one down.
     */
    public static double gateFloor(double max, int stage, boolean changing, double[] thresholds) {
        int i = stage + (changing ? 1 : 0);
        if (i < 0 || i >= thresholds.length) return -1;
        return Math.max(1, max * thresholds[i] - 0.5);
    }

    /** Its health after a blow that took it from {@code before} to {@code after}, held at {@code floor} (-1: no line). */
    public static double gate(double before, double after, double floor) {
        if (floor < 0 || after >= floor) return after;
        return Math.min(before, floor);
    }

    /** One look (a second) at how it's being fought. */
    public void sample(boolean air, boolean range, boolean summons) {
        boolean[] seen = {air, range, summons};
        for (int i = 0; i < tactics.length; i++) tactics[i] = tactics[i] * (1 - TACTIC_WEIGHT) + (seen[i] ? TACTIC_WEIGHT : 0);
    }

    public double habit(Tactic t) {
        return tactics[t.ordinal()];
    }

    /** The habit to answer now, if it's under pressure and one is due; noted as answered. Null for none. */
    public Tactic counter(long now, double pressure) {
        if (pressure <= 0) return null;
        Tactic best = null;
        for (Tactic t : Tactic.values()) {
            int i = t.ordinal();
            if (tactics[i] < HABIT || now < ready[i]) continue;
            if (best == null || tactics[i] > tactics[best.ordinal()]) best = t;
        }
        if (best != null) {
            ready[best.ordinal()] = now + (long) (COUNTER_COOLDOWN * (writ ? WRIT_QUICKER : 1));
            answered[best.ordinal()]++;
        }
        return best;
    }

    /** A fresh control landing on it now. */
    public ControlShrug.Answer hold(long now, double pressure) {
        ControlShrug.Answer a = control.hold(now, pressure > 0);
        if (a == ControlShrug.Answer.SHRUG) shrugs++;
        return a;
    }

    public String adapted() {
        return adapted;
    }

    /** Its adaptation, 0 to 1. */
    public double adaptation() {
        return adapt;
    }

    /** What it cuts of {@code element} now. */
    public double cut(String element) {
        return element.equals(adapted) ? ADAPT_MAX * adapt : 0;
    }

    /** Its plating as a share of its max health. */
    public double plating() {
        return plating;
    }

    /** Forgets the fight (a reset): the writ stays filed. */
    public void reset() {
        start = -1;
        shares.clear();
        dealt.clear();
        adapted = "";
        adapt = plating = gated = plated = resisted = peak = 0;
        linesPassed = 0;
        lineUntil = -1;
        warded = false;
        wardLine = 2;
        wards = 0;
        java.util.Arrays.fill(tactics, 0);
        java.util.Arrays.fill(ready, 0);
        java.util.Arrays.fill(answered, 0);
        shrugs = 0;
    }

    /** The element (key) with at least {@code at} of the total, or "" for none. */
    public static String dominant(Map<String, Double> shares, double at) {
        double total = 0;
        for (double v : shares.values()) total += v;
        if (total <= 0) return "";
        for (Map.Entry<String, Double> e : shares.entrySet()) if (e.getValue() / total >= at) return e.getKey();
        return "";
    }

    /** One line for the server log: how long, how hard it was pushed, what hurt it and what it did about it. */
    public String report(long now, String outcome) {
        double total = 0;
        for (double v : dealt.values()) total += v;
        StringBuilder by = new StringBuilder();
        for (Map.Entry<String, Double> e : dealt.entrySet()) {
            if (by.length() > 0) by.append(", ");
            by.append(e.getKey()).append(' ').append(Math.round(100 * e.getValue() / Math.max(1e-9, total))).append('%');
        }
        return String.format(Locale.ROOT, "%s after %.1fs (pace %.0fs%s), peak pressure %.2f; harm by element [%s]; held back:"
                        + " stage lines %.0f, plating %.0f, adaptation %.0f (%s); wards %d; answered air %d, range %d, summons %d; shrugged control %d",
                outcome, start < 0 ? 0 : (now - start) / 20.0, pace() / 20, writ ? ", writ" : "", peak, by, gated, plated, resisted,
                adapted.isEmpty() ? "none" : adapted, wards, answered[0], answered[1], answered[2], shrugs);
    }

    // --- saving ----------------------------------------------------------------------------------------------------

    /** Its numbers, to save (the element shares under "share:" keys). */
    public Map<String, Double> numbers() {
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("start", (double) start);
        m.put("writ", writ ? 1.0 : 0.0);
        m.put("adapt", adapt);
        m.put("plating", plating);
        m.put("gated", gated);
        m.put("plated", plated);
        m.put("resisted", resisted);
        m.put("peak", peak);
        m.put("shrugs", (double) shrugs);
        m.put("lines", (double) linesPassed);
        m.put("line_until", (double) lineUntil);
        m.put("warded", warded ? 1.0 : 0.0);
        m.put("ward_line", wardLine);
        m.put("wards", (double) wards);
        for (Tactic t : Tactic.values()) {
            m.put("habit:" + t.name(), tactics[t.ordinal()]);
            m.put("ready:" + t.name(), (double) ready[t.ordinal()]);
            m.put("answered:" + t.name(), (double) answered[t.ordinal()]);
        }
        m.put("control_prev", (double) control.prev());
        m.put("control_last", (double) control.last());
        m.put("control_until", (double) control.until());
        for (Map.Entry<String, Double> e : shares.entrySet()) m.put("share:" + e.getKey(), e.getValue());
        for (Map.Entry<String, Double> e : dealt.entrySet()) m.put("dealt:" + e.getKey(), e.getValue());
        return m;
    }

    /** A saved one back. */
    public static FightRead load(double paceSeconds, Map<String, Double> m, String adapted) {
        FightRead f = new FightRead(paceSeconds, m.getOrDefault("writ", 0.0) > 0);
        f.start = (long) (double) m.getOrDefault("start", -1.0);
        f.adapt = m.getOrDefault("adapt", 0.0);
        f.plating = m.getOrDefault("plating", 0.0);
        f.gated = m.getOrDefault("gated", 0.0);
        f.plated = m.getOrDefault("plated", 0.0);
        f.resisted = m.getOrDefault("resisted", 0.0);
        f.peak = m.getOrDefault("peak", 0.0);
        f.shrugs = (int) (double) m.getOrDefault("shrugs", 0.0);
        f.linesPassed = (int) (double) m.getOrDefault("lines", 0.0);
        f.lineUntil = (long) (double) m.getOrDefault("line_until", -1.0);
        f.warded = m.getOrDefault("warded", 0.0) > 0;
        f.wardLine = m.getOrDefault("ward_line", 2.0);
        f.wards = (int) (double) m.getOrDefault("wards", 0.0);
        for (Tactic t : Tactic.values()) {
            f.tactics[t.ordinal()] = m.getOrDefault("habit:" + t.name(), 0.0);
            f.ready[t.ordinal()] = (long) (double) m.getOrDefault("ready:" + t.name(), 0.0);
            f.answered[t.ordinal()] = (int) (double) m.getOrDefault("answered:" + t.name(), 0.0);
        }
        long none = Long.MIN_VALUE / 2;
        f.control.restore(m.containsKey("control_prev") ? (long) (double) m.get("control_prev") : none,
                m.containsKey("control_last") ? (long) (double) m.get("control_last") : none,
                m.containsKey("control_until") ? (long) (double) m.get("control_until") : none);
        for (Map.Entry<String, Double> e : m.entrySet()) {
            if (e.getKey().startsWith("share:")) f.shares.put(e.getKey().substring(6), e.getValue());
            if (e.getKey().startsWith("dealt:")) f.dealt.put(e.getKey().substring(6), e.getValue());
        }
        f.adapted = adapted == null ? "" : adapted;
        return f;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
