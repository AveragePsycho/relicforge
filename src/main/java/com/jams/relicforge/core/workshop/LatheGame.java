package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * rf753 (forging rework step 3): the Lathe. A blank spins; the target profile is a ghost over it. The smith rests the
 * chisel at a column and holds it in toward a radius: it cuts the blank down toward it, faster the faster the work
 * spins. Reaching too far below the surface at once catches the tool: a gouge, and the spin stalls. A pole lathe (levels
 * 1-2) only turns while the treadle is pumped; a flywheel (level 3) keeps it turning between pumps; from level 4 it is
 * powered. Every tick's input is logged ({@link Input#encode}, three characters) and the server replays it.
 *
 * <p>Expandable stations: the lathe as built ({@link Turner}) in place of its level. Its bed must be as long as the part
 * ({@link #bedFor}); each tool rest (a barrel of chisels) adds a chisel to choose (a skew cuts its own column clean, a
 * parting tool cuts fast but catches sooner, a scraper is slow and never catches); a flywheel (a stonecutter's wheel)
 * keeps the spin between pumps, a treadle (a wooden pressure plate) makes each pump count for more, and a water wheel
 * (flowing water against the bed) turns it by itself.
 */
public final class LatheGame {
    public static final int COLUMNS = 24, AIM_STEPS = 32, MAX_TICKS = 600;
    public static final double RATE = 0.04, CATCH = 0.22;

    /** A chisel: how fast it cuts, how soon it catches (against the gouge), and whether it takes its neighbours. */
    public enum Chisel {
        GOUGE(1, 1, true), SKEW(1, 1, false), PARTING(2, 0.7, false), SCRAPER(0.5, 99, true);

        public final double rate, catchAt;
        public final boolean wide;

        Chisel(double rate, double catchAt, boolean wide) {
            this.rate = rate;
            this.catchAt = catchAt;
            this.wide = wide;
        }
    }

    /** Expandable stations: the lathe as built. {@code rests} is how many tool rests stand by it (each a chisel past the gouge). */
    public record Turner(int bed, int rests, boolean flywheel, boolean treadle, boolean powered) {
        /** A lathe on its level (before stations were built out, and practice): 3 flywheel, 4 powered, any part fits. */
        public static Turner level(int level) {
            return new Turner(4, 0, level >= 3, false, level >= 4);
        }

        public static Turner of(Rig rig, int level) {
            if (rig == null || rig.station().isEmpty()) return level(level);
            return new Turner(rig.size(), rig.count("tool_rest"), rig.has("flywheel"), rig.has("treadle") || rig.has(Rig.PARTNER),
                    rig.has("water_wheel")); // a partner works the treadle
        }

        public boolean has(Chisel c) {
            return c.ordinal() <= rests;
        }

        public boolean fits(FittingSlot slot) {
            return bed >= bedFor(slot);
        }
    }

    /** How long a bed a part needs: a haft three blocks, a guard two, a grip or pommel one. */
    public static int bedFor(FittingSlot slot) {
        return slot == FittingSlot.HAFT ? 3 : slot == FittingSlot.GUARD ? 2 : 1;
    }

    /** One tick: the treadle's pump (0..15), the chisel held in, its column, the radius it reaches for (0..31) and the chisel. */
    public record Input(int pump, boolean press, int x, int aim, Chisel chisel) {
        public Input {
            pump = Math.max(0, Math.min(15, pump));
            x = Math.max(0, Math.min(COLUMNS - 1, x));
            aim = Math.max(0, Math.min(AIM_STEPS - 1, aim));
            chisel = chisel == null ? Chisel.GOUGE : chisel;
        }

        public Input(int pump, boolean press, int x, int aim) {
            this(pump, press, x, aim, Chisel.GOUGE);
        }

        public String encode() {
            return "" + (char) ('@' + pump + (press ? 16 : 0)) + (char) ('@' + x) + (char) ('@' + aim + 32 * chisel.ordinal());
        }

        public static Input decode(String s, int i) {
            int a = s.charAt(i) - '@', c = s.charAt(i + 2) - '@';
            return new Input(a & 15, (a & 16) != 0, s.charAt(i + 1) - '@', c & 31, Chisel.values()[Math.max(0, Math.min(3, c / 32))]);
        }
    }

    public final FittingSlot slot;
    public final int level;
    public final Turner turner;
    public final double window;
    private final double[] radius = new double[COLUMNS], target = new double[COLUMNS];
    private double spin;
    private int ticks, catches;
    private final List<Input> log = new ArrayList<>();

    public LatheGame(long seed, FittingSlot slot, int level, double window) {
        this(seed, slot, Turner.level(Math.max(1, level)), window, Math.max(1, level));
    }

    public LatheGame(long seed, FittingSlot slot, Turner turner, double window) {
        this(seed, slot, turner, window, turner.powered() ? 4 : turner.flywheel() ? 3 : 1);
    }

    private LatheGame(long seed, FittingSlot slot, Turner turner, double window, int level) {
        this.slot = slot;
        this.turner = turner;
        this.level = level;
        this.window = Math.max(0.5, window);
        SeededRandom r = new SeededRandom(seed).fork("lathe");
        double wobble = 0.04 + 0.04 * r.nextDouble(), phase = r.nextDouble() * Math.PI * 2;
        for (int c = 0; c < COLUMNS; c++) {
            double u = c / (double) (COLUMNS - 1);
            double t = switch (slot) {
                case GRIP -> 0.6 - 0.12 * Math.sin(u * Math.PI) + (c % 6 == 0 ? 0.08 : 0);
                case HAFT -> 0.62 - 0.12 * u;
                case GUARD -> 0.45 + 0.4 * Math.exp(-Math.pow((u - 0.5) * 5, 2));
                case POMMEL -> 0.35 + 0.5 * Math.sqrt(Math.max(0, 1 - Math.pow((u - 0.55) * 2.2, 2)));
                default -> 0.75 - 0.25 * Math.abs(Math.sin(u * Math.PI * 2));
            };
            target[c] = Math.max(0.2, Math.min(0.9, t + wobble * Math.sin(phase + u * 7)));
            radius[c] = 1;
        }
    }

    public static double aimRadius(int aim) {
        return aim / (double) (AIM_STEPS - 1);
    }

    public void tick(Input in) {
        if (done()) return;
        ticks++;
        log.add(in);
        double pump = in.pump() / 15.0 * (turner.treadle() ? 1.5 : 1);
        if (turner.powered()) spin = 1;
        else if (turner.flywheel()) spin = Math.min(1, spin * 0.985 + pump * 0.1);
        else spin = Math.min(1, spin * 0.85 + pump * 0.3);
        if (!in.press() || spin < 0.05) return;
        Chisel chisel = turner.has(in.chisel()) ? in.chisel() : Chisel.GOUGE;
        int x = in.x();
        double gap = radius[x] - aimRadius(in.aim());
        if (gap <= 0) return;
        if (gap > CATCH * window * chisel.catchAt) {
            // The tool catches: it digs in past where it was aimed, and the work all but stops.
            gouge(x, gap * 0.6);
            gouge(x - 1, gap * 0.25);
            gouge(x + 1, gap * 0.25);
            catches++;
            spin *= 0.2;
            return;
        }
        cut(x, in.aim(), RATE * spin * chisel.rate);
        if (chisel.wide) {
            cut(x - 1, in.aim(), RATE * spin * chisel.rate * 0.5);
            cut(x + 1, in.aim(), RATE * spin * chisel.rate * 0.5);
        }
    }

    /** The chisel's edge is wider than a column: it takes its neighbours down too, never below where it's aimed. */
    private void cut(int x, int aim, double by) {
        if (x < 0 || x >= COLUMNS) return;
        double floor = aimRadius(aim);
        if (radius[x] > floor) radius[x] = Math.max(floor, radius[x] - by);
    }

    private void gouge(int x, double by) {
        if (x >= 0 && x < COLUMNS) radius[x] = Math.max(0.05, radius[x] - by);
    }

    public boolean done() {
        return ticks >= MAX_TICKS;
    }

    public double radius(int c) {
        return radius[c];
    }

    public double target(int c) {
        return target[c];
    }

    public double spin() {
        return spin;
    }

    public int ticks() {
        return ticks;
    }

    public int catches() {
        return catches;
    }

    /** How closely the work follows the profile, 0..1. */
    public double match() {
        double e = 0;
        for (int c = 0; c < COLUMNS; c++) e += Math.abs(radius[c] - target[c]);
        return Math.max(0, 1 - e / COLUMNS * 4);
    }

    public double score() {
        return Math.max(0, Math.min(1, match() - 0.08 * catches));
    }

    public StageReport report() {
        return StageReport.of(score())
                .line("report.relicforge.lathe.match", StageReport.pct(match()), StageReport.tone(match(), 0.85, 0.6))
                .line("report.relicforge.lathe.catches", catches, catches == 0 ? StageReport.Tone.GOOD : StageReport.Tone.POOR)
                .build();
    }

    /** The log as text lines (about 500 characters each). */
    public List<String> encode() {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (Input in : log) {
            b.append(in.encode());
            if (b.length() >= 498) {
                out.add(b.toString());
                b.setLength(0);
            }
        }
        if (b.length() > 0) out.add(b.toString());
        return out;
    }

    public static LatheGame replay(long seed, FittingSlot slot, int level, double window, List<String> lines) {
        return replay(seed, slot, Turner.level(Math.max(1, level)), window, lines);
    }

    public static LatheGame replay(long seed, FittingSlot slot, Turner turner, double window, List<String> lines) {
        LatheGame g = new LatheGame(seed, slot, turner, window);
        for (String s : lines) {
            for (int i = 0; i + 2 < s.length() && !g.done(); i += 3) {
                try {
                    g.tick(Input.decode(s, i));
                } catch (RuntimeException e) {
                    return g;
                }
            }
        }
        return g;
    }
}
