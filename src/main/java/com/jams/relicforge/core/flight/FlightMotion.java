package com.jams.relicforge.core.flight;

/**
 * The numbers behind True Flight (rf89), in blocks and ticks. Like the other movement boons the client
 * moves the player and the server charges Stamina; both read these.
 *
 * <p>Controls (agreed with Jams): flight is always ready; a double-tap of jump takes off, landing folds
 * the wings, and Stamina drains every second you're up. Wings: each press of jump is a wingbeat, sneak
 * folds them for a dive. Hover: hold jump to climb, sneak to sink, move keys to drift. Soar: point
 * where you want to go; diving builds speed, pulling up spends it, and jump beats the wings to climb.
 *
 * <p>{@link #step} takes the velocity vanilla would have carried on with had it not applied its own air
 * drag and gravity ({@link #undoAir}), so each tick moves the player exactly by what flight decided.
 */
public final class FlightMotion {
    private FlightMotion() {}

    /** Two presses of jump this close together take off. */
    public static final int DOUBLE_TAP_TICKS = 7;
    /** Ticks after take-off before touching the ground lands you (so the first tick off the floor isn't a landing). */
    public static final int LAND_GRACE = 6;
    /** Stamina a wingbeat costs on top of the flight's drain. */
    public static final double BEAT_COST = 2;
    /** Fewest ticks between wingbeats. */
    public static final int BEAT_EVERY = 6;

    // Wings.
    static final double WING_GRAVITY = 0.035, WING_FALL = 0.22, WING_BEAT_UP = 0.38, WING_BEAT_PUSH = 0.12;
    static final double DIVE_GRAVITY = 0.08, DIVE_FALL = 1.2;
    // Hover.
    static final double HOVER_CLIMB = 0.22, HOVER_SINK = 0.25;
    // Soar.
    static final double SOAR_BEAT = 0.25, SOAR_BEAT_UP = 0.15, SOAR_DIVE_CAP = 1.5;

    /** Vertical speed of each style's take-off. */
    public static double takeOffLift(FlightStyle s) {
        return switch (s) {
            case WINGS -> 0.6;
            case HOVER -> 0.35;
            case SOAR -> 0.5;
        };
    }

    /** Cruising speed in blocks per tick for a boon whose magnitude is {@code blocksPerSecond}. */
    public static double cruise(FlightStyle s, double blocksPerSecond) {
        return blocksPerSecond * s.speedShare / 20.0;
    }

    /**
     * One tick of controls. Yaw and pitch in degrees, Minecraft's convention; forward and strafe are the
     * movement keys (-1..1, strafe positive to the left); {@code beat} is a wingbeat this tick (already paid).
     */
    public record Input(double yaw, double pitch, double forward, double strafe, boolean jump, boolean sneak, boolean beat) {}

    /** Vanilla's own air step (move, then gravity 0.08 and drag) taken back out of {@code v}. */
    public static double[] undoAir(double[] v) {
        return new double[]{v[0] / 0.91, v[1] / 0.98 + 0.08, v[2] / 0.91};
    }

    /** The velocity for next tick, in blocks per tick, from this tick's ({@code v}) and the controls. */
    public static double[] step(FlightStyle style, double[] v, Input in, double blocksPerSecond) {
        double top = cruise(style, blocksPerSecond);
        double yaw = Math.toRadians(in.yaw), pitch = Math.toRadians(in.pitch);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);           // flat forward
        double lx = fz, lz = -fx;                                 // left
        double vx = v[0], vy = v[1], vz = v[2];
        switch (style) {
            case HOVER -> {
                // Precise: drift where the keys point, hold height unless told otherwise.
                double wx = (fx * in.forward + lx * in.strafe), wz = (fz * in.forward + lz * in.strafe);
                double wl = Math.hypot(wx, wz);
                if (wl > 1) {
                    wx /= wl;
                    wz /= wl;
                }
                vx += (wx * top - vx) * 0.25;
                vz += (wz * top - vz) * 0.25;
                double want = in.jump ? HOVER_CLIMB : in.sneak ? -HOVER_SINK : 0;
                vy += (want - vy) * 0.3;
            }
            case WINGS -> {
                if (in.sneak) {
                    // Wings folded: a dive along the look, picking up speed.
                    vy = Math.max(vy - DIVE_GRAVITY, -DIVE_FALL);
                    double h = Math.hypot(vx, vz), want = Math.max(h, top * 0.6);
                    vx += (fx * want - vx) * 0.08;
                    vz += (fz * want - vz) * 0.08;
                } else {
                    vy = Math.max(vy - WING_GRAVITY, -WING_FALL);
                    double glide = top * (0.55 + 0.45 * Math.max(0, in.forward));
                    double wx = fx * glide + lx * in.strafe * top * 0.3, wz = fz * glide + lz * in.strafe * top * 0.3;
                    if (in.forward < 0) {
                        wx = fx * glide * 0.2;
                        wz = fz * glide * 0.2;
                    }
                    vx += (wx - vx) * 0.06;
                    vz += (wz - vz) * 0.06;
                }
                if (in.beat) {
                    vy = Math.max(vy, 0) + WING_BEAT_UP;
                    vx += fx * WING_BEAT_PUSH;
                    vz += fz * WING_BEAT_PUSH;
                }
            }
            case SOAR -> {
                // An elytra's glide (vanilla's own sums), bounded by the boon's speed.
                double lookX = -Math.sin(yaw) * Math.cos(pitch), lookY = -Math.sin(pitch), lookZ = Math.cos(yaw) * Math.cos(pitch);
                double d = Math.hypot(lookX, lookZ), h = Math.hypot(vx, vz);
                double f = Math.cos(pitch) * Math.cos(pitch);
                vy += 0.08 * (-1 + f * 0.75);
                if (vy < 0 && d > 0) {
                    double k = vy * -0.1 * f;
                    vx += lookX * k / d;
                    vy += k;
                    vz += lookZ * k / d;
                }
                if (pitch < 0 && d > 0) {
                    double k = h * -Math.sin(pitch) * 0.04;
                    vx -= lookX * k / d;
                    vy += k * 3.2;
                    vz -= lookZ * k / d;
                }
                if (d > 0) {
                    vx += (lookX / d * h - vx) * 0.1;
                    vz += (lookZ / d * h - vz) * 0.1;
                }
                vx *= 0.99;
                vy *= 0.98;
                vz *= 0.99;
                if (in.beat) {
                    vx += lookX * SOAR_BEAT;
                    vy += lookY * SOAR_BEAT + SOAR_BEAT_UP;
                    vz += lookZ * SOAR_BEAT;
                }
                // From a standstill a soarer still gets going.
                if (h < top * 0.3) {
                    vx += fx * 0.02;
                    vz += fz * 0.02;
                }
            }
        }
        // The boon's speed caps the whole of it (a soarer's dive may go half again as fast).
        double cap = style == FlightStyle.SOAR ? top * SOAR_DIVE_CAP : style == FlightStyle.WINGS && in.sneak ? DIVE_FALL : top * 1.4;
        double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (speed > cap && speed > 0) {
            double k = cap / speed;
            vx *= k;
            vy *= k;
            vz *= k;
        }
        return new double[]{vx, vy, vz};
    }

    /**
     * Keeps a dedicated server from taking flight for cheating: it kicks a survival player who hasn't
     * dropped at least 1/32 of a block in one tick for 80 ticks while nothing is under them. Every
     * {@link #DIP_EVERY} ticks without such a drop, one tick dips a touch, too small to see as more than a
     * hover's bob. One per flier (or hovering form).
     */
    public static final class KickGuard {
        public static final int DIP_EVERY = 60;
        public static final double DIP = -0.05;
        private int since;
        private boolean owed;

        /** This tick's vertical speed, dipped if it has been too long since the last drop (and the dip given back after). */
        public double vy(double vy) {
            if (owed) {
                owed = false;
                return vy - DIP;
            }
            if (vy < -0.04) {
                since = 0;
                return vy;
            }
            if (++since >= DIP_EVERY) {
                since = 0;
                owed = true;
                return DIP;
            }
            return vy;
        }

        public void reset() {
            since = 0;
            owed = false;
        }
    }
}
