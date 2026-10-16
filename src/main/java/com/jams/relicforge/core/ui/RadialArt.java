package com.jams.relicforge.core.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The radial menu's ring, drawn with filled rectangles only (so the screen and offline previews draw the
 * same thing): one walnut wedge per core slot around a brass-ringed hub, a rim on each wedge saying its
 * state (gold selected, green toggled or channelling, the relic's rank colour while pointed at), the
 * pointed-at wedge pushed outwards, cooldowns as a shade sinking out of the wedge and switched-off relics
 * dimmed red. The screen adds items and text at {@link #at}.
 *
 * <p>Wedges are rasterised once per size into horizontal runs and cached, so a frame is a few hundred fills.
 */
public final class RadialArt {
    private RadialArt() {}

    /** Largest and smallest outer radius; the ring shrinks to fit short windows. */
    public static final int MAX_OUT = 90, MIN_OUT = 54;
    /** How far the pointed-at wedge moves out, and the room outside the ring for slot numbers. */
    public static final int PUSH = 4, NUMBERS = 10;
    /** Room under the ring for the readout plaque (relic lines and key hints), and kept clear for the hotbar. */
    public static final int PLAQUE_H = 62, HOTBAR = 26;
    /** The widest the plaque's key hints run before wrapping. */
    public static final int HINT_W = 320;
    private static final double GAP = 2.0;
    private static final int HUB_INSET = 5;

    public record Layout(int cx, int cy, int rIn, int rOut, int plaqueY) {
        /** Where a wedge's item sits, from the centre. */
        public int iconRadius() {
            return (rIn + rOut) / 2;
        }

        public int numberRadius() {
            return rOut + NUMBERS / 2 + 1;
        }

        /** The hub's radius (the disc the pointed-at relic shows in). */
        public int hub() {
            return rIn - HUB_INSET;
        }
    }

    /** What one wedge shows. {@code rgb} is the relic's rank colour; {@code cooldown} the share still to wait. */
    public record Slot(boolean filled, int rgb, boolean selected, boolean active, boolean muted, double cooldown) {
        public static final Slot EMPTY = new Slot(false, 0xFFFFFF, false, false, false, 0);
    }

    public static Layout layout(int width, int height) {
        int ring = 2 * (PUSH + NUMBERS);
        int fitH = (height - PLAQUE_H - HOTBAR - ring - 6) / 2;
        int fitW = width / 2 - PUSH - NUMBERS - 4;
        int rOut = Math.max(MIN_OUT, Math.min(MAX_OUT, Math.min(fitH, fitW)));
        int rIn = Math.round(rOut * 0.5f);
        int span = 2 * rOut + ring;
        int top = Math.max(2, (height - HOTBAR - PLAQUE_H - span) / 2);
        int cy = top + span / 2;
        return new Layout(width / 2, cy, rIn, rOut, cy + rOut + PUSH + NUMBERS + 2);
    }

    /** Clockwise from the top, in radians, of slot {@code i}'s middle. */
    public static double angle(int i, int n) {
        return i * Math.PI * 2 / n;
    }

    /**
     * A whole ring may be turned (an emblem's fan turns so its last-used member faces the pointer), in steps of
     * {@link #TURN_STEP} (6 degrees: every emblem's turn is a whole number of them).
     */
    public static final double TURN_STEP = Math.PI / 30;

    /** {@code turn} snapped to whole steps, 0 to 59. */
    public static int turnSteps(double turn) {
        return Math.floorMod((int) Math.round(turn / TURN_STEP), 60);
    }

    /** Slot {@code i}'s middle on a ring turned {@code turn} radians clockwise. */
    public static double angle(int i, int n, double turn) {
        return angle(i, n) + turnSteps(turn) * TURN_STEP;
    }

    /** The point {@code r} out from the centre along slot {@code i}'s middle, as {x, y}. */
    public static int[] at(Layout l, int i, int n, double r) {
        return at(l, i, n, r, 0);
    }

    public static int[] at(Layout l, int i, int n, double r, double turn) {
        double a = angle(i, n, turn);
        return new int[] {l.cx() + (int) Math.round(Math.sin(a) * r), l.cy() - (int) Math.round(Math.cos(a) * r)};
    }

    /**
     * The slot under a point: any wedge direction once past a small dead zone (so a flick picks without
     * landing on the wedge itself), -1 in the middle.
     */
    public static int slotAt(Layout l, int n, double x, double y) {
        return slotAt(l, n, x, y, 0);
    }

    /** {@link #slotAt(Layout, int, double, double)} on a ring turned {@code turn} radians clockwise. */
    public static int slotAt(Layout l, int n, double x, double y, double turn) {
        double dx = x - l.cx(), dy = y - l.cy();
        double dead = Math.min(22, l.rIn() - 4);
        if (dx * dx + dy * dy < dead * dead) return -1;
        double t = -turnSteps(turn) * TURN_STEP, c = Math.cos(t), sn = Math.sin(t);
        return wedgeOf(dx * c - dy * sn, dx * sn + dy * c, n);
    }

    static int wedgeOf(double dx, double dy, int n) {
        double step = Math.PI * 2 / n;
        double a = (Math.atan2(dx, -dy) + step / 2 + Math.PI * 4) % (Math.PI * 2);
        return (int) (a / step) % n;
    }

    /**
     * The whole ring. {@code push[i]} is how far out wedge i sits (0 to 1, eased by the caller);
     * {@code hovered} is -1 when nothing is pointed at.
     */
    public static void draw(StackCellArt.Filler g, Layout l, Slot[] slots, int hovered, float[] push) {
        draw(g, l, slots, hovered, push, 0);
    }

    /** {@link #draw(StackCellArt.Filler, Layout, Slot[], int, float[])} turned {@code turn} radians clockwise. */
    public static void draw(StackCellArt.Filler g, Layout l, Slot[] slots, int hovered, float[] push, double turn) {
        int n = slots.length, cx = l.cx(), cy = l.cy(), rIn = l.rIn(), rOut = l.rOut(), ts = turnSteps(turn);
        // A soft dark halo fading out past the numbers, so the ring reads over any sky.
        int halo = rOut + PUSH + NUMBERS + 6;
        for (int k = 0; k < 4; k++) runs(g, cx, cy, disc(halo - k * 4, halo - k * 4 - 4), 0x0C000000 * (k + 1));
        runs(g, cx, cy, disc(halo - 16, 0), 0x40000000);

        for (int i = 0; i < n; i++) {
            Slot s = slots[i];
            boolean over = i == hovered;
            double a = angle(i, n, turn), p = PUSH * Math.max(0, Math.min(1, push[i]));
            int x = cx + (int) Math.round(Math.sin(a) * p), y = cy - (int) Math.round(Math.cos(a) * p);

            int body = s.filled() ? ForgeFrame.mix(over ? 0xF0302418 : 0xE8241A12, 0xF0000000 | s.rgb(), over ? 0.28 : 0.10)
                    : over ? 0xE02C2219 : 0xC0161009;
            runs(g, x, y, wedge(n, i, rIn, rOut, ts), body);
            runs(g, x, y, wedge(n, i, rOut - 4, rOut - 2, ts), 0x14FFFFFF);
            runs(g, x, y, wedge(n, i, rIn, rIn + 2, ts), 0x50000000);
            if (s.cooldown() > 0) {
                int k = (int) Math.ceil((rOut - 2 - rIn) * Math.min(1, s.cooldown()));
                runs(g, x, y, wedge(n, i, rOut - 2 - k, rOut - 2, ts), 0x9A000000);
            }
            if (s.muted()) runs(g, x, y, wedge(n, i, rIn, rOut, ts), 0x70300A0A);

            int rim = s.active() ? 0xFF55FF77
                    : s.selected() ? 0xFFFFD24A
                    : over ? (s.filled() ? 0xFF000000 | s.rgb() : 0xFFB0A080)
                    : s.filled() ? ForgeFrame.BRASS_DARK : 0xFF2A2018;
            runs(g, x, y, wedge(n, i, rOut - 2, rOut, ts), rim);
            if (s.selected() && s.active()) runs(g, x, y, wedge(n, i, rOut - 3, rOut - 2, ts), 0xFFFFD24A);
        }

        // The hub: dark glass in a brass ring, with a notch aiming at the pointed-at wedge.
        int hub = l.hub();
        runs(g, cx, cy, disc(hub, 0), 0xF0120D09);
        runs(g, cx, cy, disc(hub, hub - 1), ForgeFrame.BRASS);
        runs(g, cx, cy, disc(hub - 1, hub - 2), 0x60000000);
        if (hovered >= 0) {
            int accent = slots[hovered].filled() ? 0xFF000000 | slots[hovered].rgb() : ForgeFrame.BRASS_LIGHT;
            runs(g, cx, cy, disc(hub - 2, hub - 5), 0x18000000 | (accent & 0xFFFFFF));
            double a = angle(hovered, n, turn);
            for (int k = 0; k < 3; k++) {
                int px = cx + (int) Math.round(Math.sin(a) * (hub + 2 - k)), py = cy - (int) Math.round(Math.cos(a) * (hub + 2 - k));
                g.fill(px - k, py - k, px + k + 1, py + k + 1, k == 0 ? ForgeFrame.BRASS_LIGHT : ForgeFrame.BRASS);
            }
        }
    }

    /**
     * An emblem's resonance ring (Emblems step 5) in the gap between the hub and the wedges: the purpose's colour,
     * {@code light} 0 (two members) to 1 (a full six, which also breathes with {@code pulse}, 0 to 1).
     */
    public static void resonance(StackCellArt.Filler g, Layout l, int rgb, double light, double pulse) {
        int hub = l.hub(), cx = l.cx(), cy = l.cy();
        double glow = 0.35 + 0.45 * light + (light >= 1 ? 0.2 * pulse : 0);
        int a = (int) Math.round(255 * Math.max(0, Math.min(1, glow)));
        runs(g, cx, cy, disc(l.rIn() - 1, hub + 1), a << 24 | (rgb & 0xFFFFFF));
        if (light >= 1) runs(g, cx, cy, disc(l.rIn() + 3, l.rIn() - 1), (int) (0x30 * (0.5 + 0.5 * pulse)) << 24 | (rgb & 0xFFFFFF));
    }

    // --- rasterising -------------------------------------------------------------------------------

    private static final Map<Long, int[]> CACHE = new ConcurrentHashMap<>();

    /** Every pixel of wedge {@code i} of {@code n} between radii r0 and r1, as runs {dy, dx0, dx1, ...}. */
    static int[] wedge(int n, int i, int r0, int r1) {
        return wedge(n, i, r0, r1, 0);
    }

    /** {@link #wedge(int, int, int, int)} on a ring turned {@code ts} {@link #TURN_STEP}s clockwise. */
    static int[] wedge(int n, int i, int r0, int r1, int ts) {
        long key = ((long) (ts & 0x3F) << 56) | ((long) n << 48) | ((long) (i & 0xFF) << 40) | ((long) (r0 & 0xFFFFF) << 20) | (r1 & 0xFFFFF);
        return CACHE.computeIfAbsent(key, k -> raster(n, i, r0, r1, ts * TURN_STEP));
    }

    /** A full ring between r0 and r (r0 = 0 for a disc). */
    static int[] disc(int r, int r0) {
        long key = (1L << 63) | ((long) (r0 & 0xFFFFF) << 20) | (r & 0xFFFFF);
        return CACHE.computeIfAbsent(key, k -> raster(0, -1, r0, r, 0));
    }

    private static int[] raster(int n, int wedge, int r0, int r1, double turn) {
        List<Integer> out = new ArrayList<>();
        double step = n > 0 ? Math.PI * 2 / n : 0;
        for (int y = -r1; y < r1; y++) {
            int start = Integer.MIN_VALUE;
            for (int x = -r1; x <= r1; x++) {
                boolean in = x < r1 && inside(x + 0.5, y + 0.5, n, wedge, r0, r1, step, turn);
                if (in && start == Integer.MIN_VALUE) start = x;
                else if (!in && start != Integer.MIN_VALUE) {
                    out.add(y);
                    out.add(start);
                    out.add(x);
                    start = Integer.MIN_VALUE;
                }
            }
        }
        int[] a = new int[out.size()];
        for (int k = 0; k < a.length; k++) a[k] = out.get(k);
        return a;
    }

    private static boolean inside(double px, double py, int n, int wedge, int r0, int r1, double step, double turn) {
        double d = Math.sqrt(px * px + py * py);
        if (d < r0 || d >= r1) return false;
        if (wedge < 0) return true;
        double a = (Math.atan2(px, -py) - turn + step / 2 + Math.PI * 4) % (Math.PI * 2);
        int w = (int) (a / step) % n;
        if (w != wedge) return false;
        double off = a - w * step;
        return Math.min(off, step - off) * d >= GAP / 2;
    }

    private static void runs(StackCellArt.Filler g, int x, int y, int[] runs, int argb) {
        for (int k = 0; k < runs.length; k += 3) g.fill(x + runs[k + 1], y + runs[k], x + runs[k + 2], y + runs[k] + 1, argb);
    }
}
