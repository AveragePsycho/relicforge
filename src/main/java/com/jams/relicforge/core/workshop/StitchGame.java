package com.jams.relicforge.core.workshop;

import java.util.ArrayList;
import java.util.List;

/**
 * rf753 (forging rework step 3): the Stitching Frame. Leather or cloth is stretched on the frame with a seam marked by
 * {@link #HOLES} awl holes. For each hole the smith drives the needle through on the beat (every {@link #BEAT} ticks;
 * off it the stitch lands crooked), then pulls the thread taut: held for longer it draws tighter, and let go too soon it
 * leaves a slack loop, too late it puckers the cloth. From level 3 a spool rack gives waxed thread, which forgives the
 * pull more. The client sends "N,tick" for each drive and "P,held" for each pull, and the server replays them.
 *
 * <p>Expandable stations: the frame as built ({@link Frame}) in place of its level. A bigger frame stretches more: one
 * more hole a pass for every frame rail, and the padding it makes is that much fuller. Each spool rack (a block of wool)
 * is a thread to choose before the first stitch ("T,n"): waxed forgives the pull, silk scores higher but forgives less.
 * A loom shows where taut lies on the pull (the screen's alone).
 */
public final class StitchGame {
    public static final int HOLES = 10, BEAT = 20, PULL = 24, MAX_TICKS = 1200;
    /** The tension a pull wants (held / {@link #PULL}). */
    public static final double TAUT = 0.7;

    /** The thread on the needle: plain, waxed (the pull forgives more) or silk (finer, so it scores higher and forgives less). */
    public enum Thread {
        PLAIN(1, 1), WAXED(1.25, 1), SILK(0.8, 1.08);

        public final double tolerance, finish;

        Thread(double tolerance, double finish) {
            this.tolerance = tolerance;
            this.finish = finish;
        }
    }

    /** Expandable stations: the frame as built. {@code size} counts the frame and its rails; {@code spools} the threads past plain. */
    public record Frame(int size, int spools, boolean loom) {
        /** A frame on its level (before stations were built out, and practice): waxed thread from level 3. */
        public static Frame level(int level) {
            return new Frame(1, level >= 3 ? 1 : 0, false);
        }

        public static Frame of(Rig rig, int level) {
            if (rig == null || rig.station().isEmpty()) return level(level);
            // A partner holding the work taut stands in for the loom's tension guide.
            return new Frame(rig.size(), rig.count("spool_rack"), rig.has("loom") || rig.has(Rig.PARTNER));
        }

        public boolean has(Thread t) {
            return t.ordinal() <= spools;
        }

        public int holes() {
            return HOLES + Math.max(0, Math.min(8, size - 1));
        }

        /** How much fuller a bigger frame's padding comes out: 2% a rail. */
        public double fullness() {
            return 1 + 0.02 * Math.max(0, Math.min(8, size - 1));
        }
    }

    public final int level;
    public final Frame frame;
    public final double window;
    private final double[] spacing, tension;
    private int hole, last = -1;
    private boolean driven;
    private Thread thread = Thread.PLAIN;

    public StitchGame(int level, double window) {
        this(Frame.level(Math.max(1, level)), window);
    }

    public StitchGame(Frame frame, double window) {
        this.frame = frame;
        this.level = frame.spools() > 0 ? 3 : 1;
        this.window = Math.max(0.5, window);
        spacing = new double[frame.holes()];
        tension = new double[frame.holes()];
    }

    /** Threads the needle, before the first stitch only. */
    public void thread(Thread t) {
        if (hole == 0 && !driven && t != null && frame.has(t)) thread = t;
    }

    public Thread thread() {
        return thread;
    }

    public int holes() {
        return spacing.length;
    }

    public int slack() {
        return (int) Math.round(2.5 * window);
    }

    public boolean onBeat(int tick) {
        int m = Math.floorMod(tick, BEAT);
        return Math.min(m, BEAT - m) <= slack();
    }

    /** Drives the needle through the next hole at {@code tick}: true if it went in on the beat. */
    public boolean drive(int tick) {
        if (done() || driven || tick < last || tick > MAX_TICKS) return false;
        last = tick;
        driven = true;
        boolean beat = onBeat(tick);
        spacing[hole] = beat ? 1 : 0.4;
        return beat;
    }

    /** Pulls the thread after a drive, held for {@code held} ticks: the tension it set, 0..1. */
    public double pull(int held) {
        if (done() || !driven) return 0;
        driven = false;
        double t = Math.max(0, Math.min(1.5, held / (double) PULL));
        double tol = 0.08 * window * thread.tolerance, off = Math.abs(t - TAUT);
        tension[hole] = off <= tol ? 1 : Math.max(0, 1 - (off - tol) / 0.35);
        hole++;
        return t;
    }

    public boolean done() {
        return hole >= spacing.length;
    }

    public int hole() {
        return hole;
    }

    public boolean driven() {
        return driven;
    }

    public double spacing(int i) {
        return spacing[i];
    }

    public double tension(int i) {
        return tension[i];
    }

    private double mean(double[] a) {
        double s = 0;
        for (double d : a) s += d;
        return s / a.length;
    }

    public double spacing() {
        return mean(spacing);
    }

    public double tension() {
        return mean(tension);
    }

    public double score() {
        return Math.max(0, Math.min(1, (0.5 * spacing() + 0.5 * tension()) * thread.finish * frame.fullness()));
    }

    public StageReport report() {
        return StageReport.of(score())
                .line("report.relicforge.stitch.spacing", StageReport.pct(spacing()), StageReport.tone(spacing(), 0.9, 0.6))
                .line("report.relicforge.stitch.tension", StageReport.pct(tension()), StageReport.tone(tension(), 0.85, 0.6))
                .build();
    }

    public static StitchGame replay(int level, double window, List<String> lines) {
        return replay(Frame.level(Math.max(1, level)), window, lines);
    }

    public static StitchGame replay(Frame frame, double window, List<String> lines) {
        StitchGame g = new StitchGame(frame, window);
        for (String line : lines) {
            for (String e : line.split(";")) {
                if (e.isEmpty()) continue;
                try {
                    String[] p = e.split(",");
                    if (p[0].equals("N")) g.drive(Integer.parseInt(p[1]));
                    else if (p[0].equals("P")) g.pull(Integer.parseInt(p[1]));
                    else if (p[0].equals("T")) g.thread(Thread.values()[Math.max(0, Math.min(2, Integer.parseInt(p[1])))]);
                } catch (RuntimeException ex) {
                    return g;
                }
            }
        }
        return g;
    }

    /** Joins entries into lines of about 500 characters. */
    public static List<String> lines(List<String> entries) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (String e : entries) {
            if (b.length() + e.length() + 1 > 500) {
                out.add(b.toString());
                b.setLength(0);
            }
            if (b.length() > 0) b.append(';');
            b.append(e);
        }
        if (b.length() > 0) out.add(b.toString());
        return out;
    }
}
