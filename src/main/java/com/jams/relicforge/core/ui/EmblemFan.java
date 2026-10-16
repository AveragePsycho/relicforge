package com.jams.relicforge.core.ui;

/**
 * Where an emblem's fan opens in the radial menu (Emblems step 4, Jams's 7A as changed): the main wheel shrinks and
 * slides away from the emblem's side, and the emblem's members open as a ring of their own, larger and near the
 * middle of the screen, turned so the member last used faces the way the pointer came in. Release on the spot picks
 * that member, as a number key or the plain wedge would.
 *
 * <p>Pure, so offline previews and tests place it exactly as the screen does.
 */
public final class EmblemFan {
    private EmblemFan() {}

    /** The main wheel's size while a fan is open. */
    public static final float WHEEL_SCALE = 0.72f;
    /** How long the pointer must rest on an emblem's wedge before its fan opens (so sweeping past doesn't flash it). */
    public static final long DWELL_MS = 80;
    /** How long the fan takes to open. */
    public static final long OPEN_MS = 140;
    /** Room between the fan and the shrunken wheel. */
    static final int GAP = 6;

    /**
     * One open fan.
     *
     * @param wheelX     where the main wheel's centre moves to
     * @param wheelScale the main wheel's size
     * @param fan        the fan's own ring (its centre, radii, and the plaque's line under it)
     * @param turn       how far the fan's ring is turned clockwise, radians (see {@link RadialArt#TURN_STEP})
     */
    public record Geometry(int wheelX, int wheelY, float wheelScale, RadialArt.Layout fan, double turn, int members) {
        /** The member under a point, -1 for the fan's hub (which picks the member last used). */
        public int memberAt(double x, double y) {
            return RadialArt.slotAt(fan, members, x, y, turn);
        }

        /** Whether a point is on the fan (its wedges, numbers or hub). */
        public boolean onFan(double x, double y) {
            double dx = x - fan.cx(), dy = y - fan.cy(), r = fan.rOut() + RadialArt.PUSH + RadialArt.NUMBERS;
            return dx * dx + dy * dy <= r * r;
        }

        /** A point on the screen as the unshrunk wheel would see it (for picking its wedges while the fan is open). */
        public double[] toWheel(RadialArt.Layout wheel, double x, double y) {
            return new double[] {wheel.cx() + (x - wheelX) / wheelScale, wheel.cy() + (y - wheelY) / wheelScale};
        }

        /** Whether a point is on the shrunken wheel. */
        public boolean onWheel(RadialArt.Layout wheel, double x, double y) {
            double dx = x - wheelX, dy = y - wheelY, r = (wheel.rOut() + RadialArt.PUSH + RadialArt.NUMBERS) * wheelScale;
            return dx * dx + dy * dy <= r * r;
        }
    }

    /**
     * The fan for the emblem in slot {@code slot} of {@code slots}, with {@code members} members of which {@code last}
     * was used last, on a {@code width} by {@code height} screen whose wheel is {@code wheel}.
     */
    public static Geometry of(RadialArt.Layout wheel, int slot, int slots, int members, int last, int width, int height) {
        // A short screen may not have room for both side by side: both shrink a little until they fit (to 60%).
        Geometry g = null;
        for (double k = 1; k >= 0.6 - 1e-9; k -= 0.05) {
            g = place(wheel, slot, slots, members, last, width, height, k);
            if (g != null) return g;
        }
        return place(wheel, slot, slots, members, last, width, height, -0.6);
    }

    /** The fan at size {@code k} (of the wheel's own), or null when it doesn't fit; a negative {@code k} places it anyway. */
    private static Geometry place(RadialArt.Layout wheel, int slot, int slots, int members, int last, int width, int height, double k) {
        boolean force = k < 0;
        k = Math.abs(k);
        double a = RadialArt.angle(slot, slots), dx = Math.sin(a), dy = -Math.cos(a);
        int rOut = (int) Math.round(wheel.rOut() * k), rIn = (int) Math.round(wheel.rIn() * k);
        float wheelScale = (float) (WHEEL_SCALE * k);
        double wheelR = (wheel.rOut() + RadialArt.PUSH + RadialArt.NUMBERS) * wheelScale;
        double fanR = rOut + RadialArt.PUSH + RadialArt.NUMBERS;
        double apart = fanR + wheelR + GAP;
        // The fan stays near the middle: it moves a quarter of the way, the wheel the rest, each as far as the screen lets it.
        double fanRoom = room(wheel.cx(), wheel.cy(), dx, dy, fanR, width, height);
        double fanMove = Math.min(apart * 0.25, fanRoom);
        double wheelMove = Math.min(apart - fanMove, room(wheel.cx(), wheel.cy(), -dx, -dy, wheelR, width, height));
        // The wheel couldn't go far enough: the fan makes up what it can.
        if (fanMove + wheelMove < apart) fanMove = Math.min(apart - wheelMove, fanRoom);
        if (!force && fanMove + wheelMove < apart - 0.5) return null;
        int fx = (int) Math.round(wheel.cx() + dx * fanMove), fy = (int) Math.round(wheel.cy() + dy * fanMove);
        int wx = (int) Math.round(wheel.cx() - dx * wheelMove), wy = (int) Math.round(wheel.cy() - dy * wheelMove);
        int plaqueY = fy + rOut + RadialArt.PUSH + RadialArt.NUMBERS + 2;
        int n = Math.max(1, members);
        double turn = a - Math.floorMod(last, n) * Math.PI * 2 / n;
        return new Geometry(wx, wy, wheelScale, new RadialArt.Layout(fx, fy, rIn, rOut, plaqueY), turn, n);
    }

    /**
     * Where the readout plaque ({@code w} by {@code h}) goes while a fan is open: under the fan, over it, or beside it,
     * or in a corner of the screen, the first that stays on it and clear of both rings; null when none does (see {@link #sideRoom}).
     * Returns {x, y}.
     */
    public static int[] spot(Geometry f, RadialArt.Layout wheel, int w, int h, int width, int height) {
        RadialArt.Layout fl = f.fan();
        int fanR = fanReach(f), wheelR = wheelReach(f, wheel);
        int[][] spots = {
                {fl.cx() - w / 2, fl.cy() + fanR + 2},
                {fl.cx() - w / 2, fl.cy() - fanR - 2 - h},
                {fl.cx() + fanR + 4, fl.cy() - h / 2},
                {fl.cx() - fanR - 4 - w, fl.cy() - h / 2}};
        for (int[] s : spots) {
            int x = Math.max(4, Math.min(width - 4 - w, s[0]));
            if (Math.abs(x - s[0]) > w / 3) continue; // pushed too far from where it belongs
            int y = Math.max(2, Math.min(height - RadialArt.HOTBAR - h, s[1]));
            if (Math.abs(y - s[1]) > h / 2) continue;
            if (hits(x, y, w, h, fl.cx(), fl.cy(), fanR) || hits(x, y, w, h, f.wheelX(), f.wheelY(), wheelR)) continue;
            return new int[] {x, y};
        }
        // Failing those, a corner of the screen (a small screen with the fan off to one side).
        int bottom = height - RadialArt.HOTBAR - h;
        for (int[] c : new int[][] {{4, 2}, {width - 4 - w, 2}, {4, bottom}, {width - 4 - w, bottom}}) {
            if (c[0] < 4 || c[1] < 2) continue;
            if (hits(c[0], c[1], w, h, fl.cx(), fl.cy(), fanR) || hits(c[0], c[1], w, h, f.wheelX(), f.wheelY(), wheelR)) continue;
            return c;
        }
        return null;
    }

    /** {@link #spot}, or failing that under the fan as far as the screen lets it. */
    public static int[] plaque(Geometry f, RadialArt.Layout wheel, int w, int h, int width, int height) {
        int[] at = spot(f, wheel, w, h, width, height);
        if (at != null) return at;
        RadialArt.Layout fl = f.fan();
        return new int[] {Math.max(4, Math.min(width - 4 - w, fl.cx() - w / 2)), Math.max(2, Math.min(fl.cy() + fanReach(f) + 2, height - 2 - h))};
    }

    /**
     * How wide a plaque beside the fan may be: when the fan and wheel stand one over the other there's no room above or
     * below, so the plaque is wrapped this narrow and set to one side.
     */
    public static int sideRoom(Geometry f, int width) {
        RadialArt.Layout fl = f.fan();
        int r = fanReach(f);
        return Math.max(width - 4 - (fl.cx() + r + 4), fl.cx() - r - 4 - 4);
    }

    private static int fanReach(Geometry f) {
        return f.fan().rOut() + RadialArt.PUSH + RadialArt.NUMBERS;
    }

    private static int wheelReach(Geometry f, RadialArt.Layout wheel) {
        return (int) Math.ceil((wheel.rOut() + RadialArt.PUSH + RadialArt.NUMBERS) * f.wheelScale());
    }

    /** Whether a box touches a disc. */
    static boolean hits(int x, int y, int w, int h, int cx, int cy, int r) {
        int nx = Math.max(x, Math.min(cx, x + w)), ny = Math.max(y, Math.min(cy, y + h));
        return (nx - cx) * (nx - cx) + (ny - cy) * (ny - cy) < r * r;
    }

    /** How far a disc of radius {@code r} at (x, y) can move along (dx, dy) and stay on the screen (above the hotbar). */
    static double room(double x, double y, double dx, double dy, double r, int width, int height) {
        double best = Double.MAX_VALUE;
        if (dx > 1e-6) best = Math.min(best, (width - 2 - r - x) / dx);
        if (dx < -1e-6) best = Math.min(best, (x - r - 2) / -dx);
        if (dy > 1e-6) best = Math.min(best, (height - RadialArt.HOTBAR - r - y) / dy);
        if (dy < -1e-6) best = Math.min(best, (y - r - 2) / -dy);
        return Math.max(0, best);
    }
}
