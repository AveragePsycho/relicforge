package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The inscriptions a formed module wears (Runeworks polish, rf355): every open face of its frame blocks is cut with a
 * trim along the machine's outline and a sigil of its own at the middle, drawn on the same lattice as carved runes, so
 * a whole machine reads as one inscribed thing. The trim runs only along edges where the machine's face ends, so it
 * outlines the machine rather than each block; a better frame cuts more (corner notches when Tempered, a second trim
 * line and a bigger sigil when Resonant). Lines are (u0, v0, u1, v1) on the face, as {@link Slate} places them.
 */
public final class FrameGlyphs {
    private FrameGlyphs() {}

    /** How far the trim sits in from the face's edge, and the second trim line (Resonant) further in. */
    public static final double TRIM = 0.07, TRIM2 = 0.13, NOTCH = 0.12;

    /** The open edges of a face: where the machine's face ends (top v = 0, bottom v = 1, left u = 0, right u = 1). */
    public record Edges(boolean top, boolean bottom, boolean left, boolean right) {
        public static final Edges ALL = new Edges(true, true, true, true);
    }

    /** The colour a module's inscriptions burn with: what it works in (fire, water, frost, Mana, growth). */
    public static int colour(ModuleKind kind) {
        return switch (kind) {
            case CRUSH -> 0xE8A850;
            case WASH -> 0x5FC8E8;
            case SIFT -> 0xE8D08A;
            case KILN -> 0xFF7A2E;
            case CISTERN -> 0x5FB4FF;
            case ANCHOR -> 0x9A7CFF;
            case MILL -> 0xE0C890;
            case PRESS -> 0xDDE4F0;
            case MOULD -> 0xFF9A3C;
            case CHILL -> 0x9EE8FF;
            case STILL -> 0xC08AFF;
            case CAULDRON -> 0x7FE07A;
            case ETCHER -> 0xB58CFF;
            case RELIQUARY -> 0xFF6AD5;
            case BORE -> 0xFFB040;
            case REAPER -> 0x9BE05A;
            case CONCORD -> 0xF2D27A;
            case TAP -> 0xE0743A;
            case TENDER -> 0xFFF0B8;
            case TICKER -> 0xC8D4E0;
            case GOVERNOR -> 0xD9A441;
            case CONSERVATOR -> 0xE8DDB0;
            case GATEHOUSE -> 0x6FE0D8;
            case LODESTAR -> 0xB98CFF;
            case ORRERY -> 0x8FD0F8;
            case WELLSPRING -> 0x5FE0B0;
            case REACTOR -> 0xC84AE0;
            case SPIRE -> 0xF0E060;
            case WARD -> 0x9FC8FF;
            case QUICKENING -> 0xE8C070;
            case GARDEN -> 0x7CC47A;
            case DEMESNE -> 0xD9B860;
            case CHOIR -> 0xE8D9FF;
            case BREACH -> 0xB0413E;
            case APOTHEOSIS -> 0xF2D27A;
            case WITNESS -> 0xFFF1C4;
        };
    }

    /** One face's lines: its trim along its open edges and its sigil, seeded by where it is. */
    public static List<double[]> face(long seed, Edges open, int tier) {
        List<double[]> out = new ArrayList<>();
        trim(out, open, TRIM);
        if (tier >= 2) trim(out, open, TRIM2);
        if (tier >= 1) notches(out, open);
        // Some walks wedge themselves in at once: try another seed until the sigil has some shape to it.
        List<double[]> sig = new ArrayList<>();
        for (int i = 0; i < 8 && sig.size() < 4; i++) {
            sig.clear();
            sigil(sig, seed + i * 7919L, tier);
        }
        out.addAll(centred(sig, SIGIL_SCALE[Math.max(0, Math.min(2, tier))]));
        return out;
    }

    /** P14b: only the trim (and notches), no sigil: for a face a writ is cut on, where the writ is the inscription. */
    public static List<double[]> trimOnly(Edges open, int tier) {
        List<double[]> out = new ArrayList<>();
        trim(out, open, TRIM);
        if (tier >= 2) trim(out, open, TRIM2);
        if (tier >= 1) notches(out, open);
        return out;
    }

    private static void trim(List<double[]> out, Edges e, double in) {
        double a = e.left ? in : 0, b = e.right ? 1 - in : 1, c = e.top ? in : 0, d = e.bottom ? 1 - in : 1;
        if (e.top) out.add(new double[] {a, in, b, in});
        if (e.bottom) out.add(new double[] {a, 1 - in, b, 1 - in});
        if (e.left) out.add(new double[] {in, c, in, d});
        if (e.right) out.add(new double[] {1 - in, c, 1 - in, d});
    }

    /** A notch cut across each corner where two open edges meet. */
    private static void notches(List<double[]> out, Edges e) {
        double n = NOTCH + TRIM;
        if (e.top && e.left) out.add(new double[] {TRIM, n, n, TRIM});
        if (e.top && e.right) out.add(new double[] {1 - n, TRIM, 1 - TRIM, n});
        if (e.bottom && e.left) out.add(new double[] {TRIM, 1 - n, n, 1 - TRIM});
        if (e.bottom && e.right) out.add(new double[] {1 - n, 1 - TRIM, 1 - TRIM, 1 - n});
    }

    /** How much bigger than a carved rune each tier's sigil is cut. */
    private static final double[] SIGIL_SCALE = {1.9, 1.8, 1.6};

    /** The sigil moved to the face's middle and scaled about it. */
    static List<double[]> centred(List<double[]> segs, double scale) {
        if (segs.isEmpty()) return segs;
        double u0 = 1, u1 = 0, v0 = 1, v1 = 0;
        for (double[] s : segs) {
            u0 = Math.min(u0, Math.min(s[0], s[2]));
            u1 = Math.max(u1, Math.max(s[0], s[2]));
            v0 = Math.min(v0, Math.min(s[1], s[3]));
            v1 = Math.max(v1, Math.max(s[1], s[3]));
        }
        double cu = (u0 + u1) / 2, cv = (v0 + v1) / 2;
        // Never so big it reaches the trim.
        double k = Math.min(scale, 0.56 / Math.max(1e-6, Math.max(u1 - u0, v1 - v0)));
        List<double[]> out = new ArrayList<>(segs.size());
        for (double[] s : segs) {
            out.add(new double[] {0.5 + (s[0] - cu) * k, 0.5 + (s[1] - cv) * k, 0.5 + (s[2] - cu) * k, 0.5 + (s[3] - cv) * k});
        }
        return out;
    }

    /** Steps the sigil's walk takes by tier, and how far from the middle it may wander (lattice steps). */
    private static final int[] STEPS = {3, 4, 6};
    private static final int[] REACH = {2, 3, 3};

    /**
     * A small sigil, mirrored left to right like the runes a smith would cut: a walk on the lattice from the middle's
     * spine out to one side, then the same walk mirrored.
     */
    private static void sigil(List<double[]> out, long seed, int tier) {
        int t = Math.max(0, Math.min(2, tier));
        Random rnd = new Random(seed * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L);
        // Starts on the spine (x = 0: q = -r / 2), above, at or below the middle.
        int r0 = 2 * (rnd.nextInt(3) - 1);
        Hex at = new Hex(-r0 / 2, r0);
        Set<Long> used = new LinkedHashSet<>();
        int dir = rnd.nextInt(6);
        for (int i = 0; i < STEPS[t]; i++) {
            Hex next = null;
            for (int tries = 0; tries < 6 && next == null; tries++) {
                // Mostly straight on or a gentle turn, now and then a sharp one.
                int turn = new int[] {0, 0, 1, -1, 1, -1, 2, -2}[rnd.nextInt(8)];
                int d = Math.floorMod(dir + turn + tries, 6);
                Hex h = at.step(d);
                double[] s = h.screen(1);
                // Stays on its own side of the spine (x >= 0) and near the middle.
                if (s[0] < -1e-9 || dist(h) > REACH[t]) continue;
                long key = edgeKey(at, h);
                if (used.contains(key)) continue;
                used.add(key);
                next = h;
                dir = d;
            }
            if (next == null) break;
            out.add(seg(at, next));
            out.add(seg(mirror(at), mirror(next)));
            at = next;
        }
    }

    /** The lattice point mirrored across the face's vertical middle line. */
    static Hex mirror(Hex h) {
        return new Hex(-h.q() - h.r(), h.r());
    }

    private static int dist(Hex h) {
        return (Math.abs(h.q()) + Math.abs(h.r()) + Math.abs(-h.q() - h.r())) / 2;
    }

    private static long edgeKey(Hex a, Hex b) {
        long ka = ((long) a.q() << 16) ^ (a.r() & 0xFFFF), kb = ((long) b.q() << 16) ^ (b.r() & 0xFFFF);
        return Math.min(ka, kb) * 0x100000001L + Math.max(ka, kb);
    }

    private static double[] seg(Hex a, Hex b) {
        double[] p = Slate.uv(a), q = Slate.uv(b);
        return new double[] {p[0], p[1], q[0], q[1]};
    }
}
