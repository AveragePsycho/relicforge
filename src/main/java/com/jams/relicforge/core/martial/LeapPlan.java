package com.jams.relicforge.core.martial;

/**
 * The launch speeds that carry a leaping body a given distance and drop. Minecraft's air is thick: each tick a body
 * in the air keeps 91% of its horizontal speed and 98% of its vertical speed after gravity takes 0.08, so a leap
 * can't be aimed with schoolbook ballistics. The flight takes longer the further it goes; the plan simulates it.
 */
public final class LeapPlan {
    private LeapPlan() {}

    public static final double GRAVITY = 0.08, AIR_DRAG = 0.98, AIR_FRICTION = 0.91;

    /** @param horizontal launch speed along the ground (blocks a tick) @param ticks how long the flight takes */
    public record Plan(double horizontal, double vertical, int ticks) {}

    /** How far a body launched at {@code v} along the ground travels in {@code ticks} ticks. */
    public static double distance(double v, int ticks) {
        return v * (1 - Math.pow(AIR_FRICTION, ticks)) / (1 - AIR_FRICTION);
    }

    /** How high a body launched at {@code vy} is after {@code ticks} ticks. */
    public static double height(double vy, int ticks) {
        double y = 0;
        for (int i = 0; i < ticks; i++) {
            y += vy;
            vy = (vy - GRAVITY) * AIR_DRAG;
        }
        return y;
    }

    /** Launch speeds to cover {@code distance} along the ground and {@code drop} up (negative: down) in one arc. */
    public static Plan plan(double distance, double drop) {
        int ticks = (int) Math.round(10 + Math.max(0, distance) * 0.7);
        double h = Math.max(0, distance) * (1 - AIR_FRICTION) / (1 - Math.pow(AIR_FRICTION, ticks));
        // Height is monotonic in the launch speed: bisect for the one that ends at the drop.
        double lo = -1, hi = 3;
        for (int i = 0; i < 50; i++) {
            double mid = (lo + hi) / 2;
            if (height(mid, ticks) < drop) lo = mid;
            else hi = mid;
        }
        // Never a flat skid: the body always rises off the ground first.
        double vy = Math.max(0.42, (lo + hi) / 2);
        return new Plan(h, Math.min(vy, 1.6), ticks);
    }
}
