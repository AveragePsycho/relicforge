package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * Relic forging rework step 2 (R8-R10 A): the Jeweller's Bench. The rough crystal is cut face by face.
 *
 * <ul>
 *   <li><b>Cleave.</b> Each face has a grain line (seeded). The smith turns the chisel and strikes: along the grain the
 *       face parts clean; across it a chip flies and the face is dulled. From level 2 the grain shows clearer (a loupe).</li>
 *   <li><b>Grind.</b> The face is then held to the lap. Its shine climbs while held, faster and slower as the lap
 *       wobbles; let go when it peaks. Short of the peak it stays dull, past it the face burns flat.</li>
 *   <li><b>Recut</b> (R9 A, from level 2, once a relic, only where {@link #recuttable} allows): a strike across the
 *       grain on purpose, with the recut armed, shatters that face and its part rerolls ({@link Recut}). It costs
 *       {@link #RECUT_COST} clarity and can't be undone.</li>
 * </ul>
 *
 * Clarity is the average of each face's cleave times its grind, less the recut's cost. The log is one event a line
 * ({@link #encode}): {@code C<face>:<angle step>[:r]} for a strike, {@code G<face>:<ticks held>} for a grind; the server
 * replays it ({@link #replay}). The same game cuts a plain gem (no parts, no recut).
 *
 * <p>Expandable stations (E8): the bench as built is a {@link Lapidary}. Its board's length is the largest stone it
 * holds (faces past it are cut blind, no grain shown); loupe glasses clear the grain (three show a face's part before
 * the strike); a cleaving block allows the recut; an iron lap or a felt buff changes the shine (Tab between laps, the
 * lap is logged on the grind line as {@code :i} or {@code :f}); an angle plate turns the chisel in half steps.
 */
public final class FacetGame {
    public static final int ANGLE_STEPS = 36, MAX_FACES = 6, MIN_FACES = 2;
    /** Degrees per angle step (half a turn: grain has no direction). */
    public static final double STEP = 180.0 / ANGLE_STEPS;
    public static final double RECUT_COST = 0.12, TOLERANCE = 9, PEAK = 0.9, SHINE = 0.011;
    /** The longest a face can be held to the lap (it has burned flat well before). */
    public static final int MAX_HOLD = 400;

    /** The laps a face can be held to: the plain lap, an iron one (fast, burns fast), a felt buff (forgiving, duller). */
    public enum Lap {
        PLAIN('p', 1, PEAK, 3.5), IRON('i', 1.5, PEAK, 7), FELT('f', 1, 0.85, 1.75);

        public final char code;
        /** How fast the shine climbs, the best shine, and how hard a burn past it costs. */
        public final double rate, peak, burn;

        Lap(char code, double rate, double peak, double burn) {
            this.code = code;
            this.rate = rate;
            this.peak = peak;
            this.burn = burn;
        }

        public static Lap of(char c) {
            for (Lap l : values()) if (l.code == c) return l;
            return PLAIN;
        }
    }

    /**
     * Expandable stations (E8): the Jeweller's Bench as built. {@code size} is the board's length (1 to 3), {@code loupe}
     * the tinted glasses (0 to 3).
     */
    public record Lapidary(int size, int loupe, boolean cleaver, boolean ironLap, boolean feltBuff, boolean anglePlate) {
        /** A bench on its level (before stations were built out, and practice): the loupe and the recut from level 2. */
        public static Lapidary level(int level) {
            return new Lapidary(3, level >= 2 ? 2 : 0, level >= 2, false, false, false);
        }

        public static Lapidary of(Rig rig, int level) {
            if (rig == null || rig.station().isEmpty()) return level(level);
            return new Lapidary(rig.size(), rig.count("loupe"), rig.has("cleaving_block"), rig.has("iron_lap"), rig.has("felt_buff"),
                    rig.has("angle_plate"));
        }

        /** How many faces the board holds in sight: 3 on one section, 5 on two, all 6 on three. */
        public int holds() {
            return size >= 3 ? MAX_FACES : size == 2 ? 5 : 3;
        }

        /** Chisel steps over half a turn: twice as many with the angle plate. */
        public int steps() {
            return anglePlate ? ANGLE_STEPS * 2 : ANGLE_STEPS;
        }

        /** Whether this bench has {@code lap}. */
        public boolean has(Lap lap) {
            return lap == Lap.PLAIN || (lap == Lap.IRON && ironLap) || (lap == Lap.FELT && feltBuff);
        }

        /** The lap after {@code lap}, among those this bench has. */
        public Lap next(Lap lap) {
            Lap l = lap;
            for (int i = 0; i < Lap.values().length; i++) {
                l = Lap.values()[(l.ordinal() + 1) % Lap.values().length];
                if (has(l)) return l;
            }
            return lap;
        }
    }

    public final int faces, level;
    public final double window;
    public final Lapidary bench;
    private final boolean[] recuttable;
    private final double[] grain, wobble, cleave, grind;
    private final boolean[] chipped;
    private int face, recut = -1;
    private boolean cleaved;
    private final List<String> log = new ArrayList<>();

    /**
     * @param recuttable per face, whether its part may be recut (empty or short: none). Its length sets the face count,
     *                   clamped to {@link #MIN_FACES}..{@link #MAX_FACES}; a plain gem passes {@code faces} falses.
     */
    public FacetGame(long seed, int level, double window, boolean[] recuttable) {
        this(seed, level, window, recuttable, Lapidary.level(level));
    }

    public FacetGame(long seed, int level, double window, boolean[] recuttable, Lapidary bench) {
        this.level = Math.max(1, level);
        this.bench = bench == null ? Lapidary.level(this.level) : bench;
        this.window = Math.max(0.5, window);
        this.faces = Math.max(MIN_FACES, Math.min(MAX_FACES, recuttable == null ? 0 : recuttable.length));
        this.recuttable = new boolean[faces];
        if (recuttable != null) for (int i = 0; i < Math.min(faces, recuttable.length); i++) this.recuttable[i] = recuttable[i];
        grain = new double[faces];
        wobble = new double[faces];
        cleave = new double[faces];
        grind = new double[faces];
        chipped = new boolean[faces];
        SeededRandom r = new SeededRandom(seed).fork("facet");
        for (int i = 0; i < faces; i++) {
            grain[i] = r.nextDouble() * 180;
            wobble[i] = r.nextDouble() * Math.PI * 2;
        }
    }

    /** A plain gem: {@code faces} faces, nothing to recut. */
    public static FacetGame gem(long seed, int level, double window, int faces) {
        return new FacetGame(seed, level, window, new boolean[faces]);
    }

    public static FacetGame gem(long seed, int level, double window, int faces, Lapidary bench) {
        return new FacetGame(seed, level, window, new boolean[faces], bench);
    }

    /** Whether face {@code f} lies past the board, cut blind (no grain to see). */
    public boolean blind(int f) {
        return f >= bench.holds();
    }

    // --- play ---------------------------------------------------------------------------------

    /** The face being worked (== {@link #faces} once done). */
    public int face() {
        return face;
    }

    /** Whether the face being worked has been cleaved and waits for the lap. */
    public boolean cleaved() {
        return cleaved;
    }

    public boolean done() {
        return face >= faces;
    }

    /** Whether the recut can still be armed on the face being worked. */
    public boolean canRecut() {
        return !done() && !cleaved && bench.cleaver() && recut < 0 && recuttable[face];
    }

    /** Strikes the face being worked at {@code step} (0..{@link Lapidary#steps}-1), the recut armed or not. */
    public void strike(int step, boolean recutArmed) {
        if (done() || cleaved) return;
        step = Math.floorMod(step, bench.steps());
        boolean r = recutArmed && canRecut();
        log.add("C" + face + ":" + step + (r ? ":r" : ""));
        double err = error(face, step), tol = TOLERANCE * window;
        if (r && err >= 45) {
            // The face shatters on purpose: its part rerolls; the new face is rough but whole.
            recut = face;
            cleave[face] = 0.7;
        } else if (err <= tol) {
            cleave[face] = 1 - 0.25 * err / tol;
        } else {
            chipped[face] = true;
            cleave[face] = Math.max(0.2, 0.75 * (1 - (err - tol) / 60));
        }
        cleaved = true;
    }

    /** Lets go of the lap after holding the face to it for {@code ticks}: the face is done. */
    public void grind(int ticks) {
        grind(ticks, Lap.PLAIN);
    }

    /** Lets go of {@code lap} (the plain lap if the bench hasn't it) after {@code ticks}: the face is done. */
    public void grind(int ticks, Lap lap) {
        if (done() || !cleaved) return;
        if (lap == null || !bench.has(lap)) lap = Lap.PLAIN;
        ticks = Math.max(0, Math.min(MAX_HOLD, ticks));
        log.add("G" + face + ":" + ticks + (lap == Lap.PLAIN ? "" : ":" + lap.code));
        grind[face] = grindScore(shine(face, ticks, lap), lap);
        cleaved = false;
        face++;
    }

    /** The shine of face {@code f} after {@code ticks} on the lap (above 1: burned). */
    public double shine(int f, int ticks) {
        return shine(f, ticks, Lap.PLAIN);
    }

    /** The shine on {@code lap}: an iron lap climbs half again as fast. */
    public double shine(int f, int ticks, Lap lap) {
        double s = 0;
        for (int t = 0; t < ticks; t++) s += SHINE * lap.rate * (1 + 0.6 * Math.sin(wobble[f] + t * 0.17));
        return s;
    }

    /** A grind's score from the shine it was left at: best at {@link #PEAK}, within a band the window widens. */
    public double grindScore(double shine) {
        return grindScore(shine, Lap.PLAIN);
    }

    /** On {@code lap}: its own peak (the felt buff's is duller, so it scores at most 85/90), its own burn. */
    public double grindScore(double shine, Lap lap) {
        double band = 0.06 * window, off = Math.abs(shine - lap.peak), top = lap.peak / PEAK;
        if (off <= band) return top;
        if (shine > lap.peak) return Math.max(0.15, top - (off - band) * lap.burn);
        return Math.max(0.1, top - (off - band) * 1.6);
    }

    // --- reading --------------------------------------------------------------------------------

    /** How far {@code step} is from face {@code f}'s grain, 0..90 degrees. */
    public double error(int f, int step) {
        double d = Math.abs(step * (180.0 / bench.steps()) - grain[f]) % 180;
        return Math.min(d, 180 - d);
    }

    public double grain(int f) {
        return grain[f];
    }

    public boolean chipped(int f) {
        return chipped[f];
    }

    public double cleave(int f) {
        return cleave[f];
    }

    public double grindOf(int f) {
        return grind[f];
    }

    public boolean recuttable(int f) {
        return recuttable[f];
    }

    /** The face recut, or -1. */
    public int recut() {
        return recut;
    }

    public int chips() {
        int n = 0;
        for (boolean c : chipped) if (c) n++;
        return n;
    }

    /** Clarity, 0..1, over the faces finished so far. */
    public double score() {
        int n = Math.min(face, faces);
        if (n == 0) return 0;
        double sum = 0;
        for (int i = 0; i < n; i++) sum += cleave[i] * grind[i];
        return Math.max(0, Math.min(1, sum / faces - (recut >= 0 ? RECUT_COST : 0)));
    }

    public StageReport report() {
        double clean = 1 - chips() / (double) faces;
        double lap = 0;
        for (int i = 0; i < faces; i++) lap += grind[i];
        lap /= faces;
        StageReport.Builder b = StageReport.of(score())
                .line("report.relicforge.facet.clean", (faces - chips()) + "/" + faces, StageReport.tone(clean, 0.99, 0.6))
                .line("report.relicforge.facet.shine", StageReport.pct(lap), StageReport.tone(lap, 0.85, 0.6));
        if (recut >= 0) b.line("report.relicforge.facet.recut", String.valueOf(recut + 1), StageReport.Tone.PLAIN);
        return b.build();
    }

    // --- the log --------------------------------------------------------------------------------

    public List<String> encode() {
        return List.copyOf(log);
    }

    /** Plays a log back. Bad or out-of-order lines are skipped. */
    public static FacetGame replay(long seed, int level, double window, boolean[] recuttable, List<String> lines) {
        return replay(seed, level, window, recuttable, Lapidary.level(level), lines);
    }

    public static FacetGame replay(long seed, int level, double window, boolean[] recuttable, Lapidary bench, List<String> lines) {
        FacetGame g = new FacetGame(seed, level, window, recuttable, bench);
        for (String s : lines) {
            if (g.done()) break;
            try {
                String[] p = s.substring(1).split(":");
                int f = Integer.parseInt(p[0]);
                if (f != g.face) continue;
                if (s.charAt(0) == 'C') g.strike(Integer.parseInt(p[1]), p.length > 2 && p[2].equals("r"));
                else if (s.charAt(0) == 'G') g.grind(Integer.parseInt(p[1]), p.length > 2 && !p[2].isEmpty() ? Lap.of(p[2].charAt(0)) : Lap.PLAIN);
            } catch (RuntimeException ignored) {
            }
        }
        return g;
    }

    /** The least time an honest cut takes: about a second to cleave and two on the lap, a face. */
    public static int least(int faces) {
        return 50 * Math.max(MIN_FACES, Math.min(MAX_FACES, faces));
    }
}
