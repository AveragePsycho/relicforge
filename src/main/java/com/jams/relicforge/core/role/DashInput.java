package com.jams.relicforge.core.role;

/**
 * Spots a double-tap of a movement key: press, release, press again within
 * {@link BoonMotion#DOUBLE_TAP_TICKS}. Fed once a tick with which keys are down; holding a key or
 * tapping two different keys never dashes.
 */
public final class DashInput {
    /** Directions, as the movement keys: forward, back, left, right. */
    public static final int FORWARD = 0, BACK = 1, LEFT = 2, RIGHT = 3;

    private final boolean[] wasDown = new boolean[4];
    private int lastKey = -1;
    private long lastTap = Long.MIN_VALUE / 2;

    /**
     * @return the direction to dash this tick, or -1
     */
    public int tick(long now, boolean forward, boolean back, boolean left, boolean right) {
        boolean[] down = {forward, back, left, right};
        int dash = -1;
        for (int k = 0; k < 4; k++) {
            if (down[k] && !wasDown[k]) {
                if (k == lastKey && now - lastTap <= BoonMotion.DOUBLE_TAP_TICKS) {
                    dash = k;
                    lastKey = -1;
                } else {
                    lastKey = k;
                    lastTap = now;
                }
            }
            wasDown[k] = down[k];
        }
        return dash;
    }

    /** Forgets half-made taps (on landing a dash, opening a screen, and so on). */
    public void reset() {
        lastKey = -1;
    }

    /**
     * The dash direction as a horizontal unit vector, given the player's yaw in degrees (Minecraft's:
     * 0 faces +Z, 90 faces -X).
     */
    public static double[] direction(int key, float yawDegrees) {
        double yaw = Math.toRadians(yawDegrees);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);     // forward
        double rx = -fz, rz = fx;                             // right (Minecraft's strafe is to the right of forward)
        return switch (key) {
            case FORWARD -> new double[]{fx, fz};
            case BACK -> new double[]{-fx, -fz};
            case LEFT -> new double[]{-rx, -rz};
            case RIGHT -> new double[]{rx, rz};
            default -> new double[]{0, 0};
        };
    }
}
