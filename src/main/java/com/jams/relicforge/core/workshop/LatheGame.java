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
 */
public final class LatheGame {
    public static final int COLUMNS = 24, AIM_STEPS = 32, MAX_TICKS = 600;
    public static final double RATE = 0.04, CATCH = 0.22;

    /** One tick: the treadle's pump (0..15), the chisel held in, its column and the radius it reaches for (0..31). */
    public record Input(int pump, boolean press, int x, int aim) {
        public Input {
            pump = Math.max(0, Math.min(15, pump));
            x = Math.max(0, Math.min(COLUMNS - 1, x));
            aim = Math.max(0, Math.min(AIM_STEPS - 1, aim));
        }

        public String encode() {
            return "" + (char) ('@' + pump + (press ? 16 : 0)) + (char) ('@' + x) + (char) ('@' + aim);
        }

        public static Input decode(String s, int i) {
            int a = s.charAt(i) - '@';
            return new Input(a & 15, (a & 16) != 0, s.charAt(i + 1) - '@', s.charAt(i + 2) - '@');
        }
    }

    public final FittingSlot slot;
    public final int level;
    public final double window;
    private final double[] radius = new double[COLUMNS], target = new double[COLUMNS];
    private double spin;
    private int ticks, catches;
    private final List<Input> log = new ArrayList<>();

    public LatheGame(long seed, FittingSlot slot, int level, double window) {
        this.slot = slot;
        this.level = Math.max(1, level);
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
        if (level >= 4) spin = 1;
        else if (level >= 3) spin = Math.min(1, spin * 0.985 + in.pump() / 15.0 * 0.1);
        else spin = Math.min(1, spin * 0.85 + in.pump() / 15.0 * 0.3);
        if (!in.press() || spin < 0.05) return;
        int x = in.x();
        double gap = radius[x] - aimRadius(in.aim());
        if (gap <= 0) return;
        if (gap > CATCH * window) {
            // The tool catches: it digs in past where it was aimed, and the work all but stops.
            gouge(x, gap * 0.6);
            gouge(x - 1, gap * 0.25);
            gouge(x + 1, gap * 0.25);
            catches++;
            spin *= 0.2;
            return;
        }
        cut(x, in.aim(), RATE * spin);
        cut(x - 1, in.aim(), RATE * spin * 0.5);
        cut(x + 1, in.aim(), RATE * spin * 0.5);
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
        LatheGame g = new LatheGame(seed, slot, level, window);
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
