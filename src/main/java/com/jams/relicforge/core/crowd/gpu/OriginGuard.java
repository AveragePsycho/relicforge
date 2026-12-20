package com.jams.relicforge.core.crowd.gpu;

/**
 * Keeps the Flywheel crowd's instances from outliving a render-origin move (round 7 fix, Jams 2026-12-20: "the flying
 * infected are back").
 *
 * <p>Flywheel 1.0.6 moves its render origin to the camera once the camera is more than {@link #MAX_ORIGIN_DISTANCE}
 * blocks from it (EngineImpl.updateRenderOrigin, Backends: 256) and then clears every instancer and recreates every
 * visual. Its indirect backend's IndirectInstancer.clear empties the page list but neither counts the instances out
 * nor rewrites the GPU's page table, so: instances nobody deletes keep being drawn from their old data, which is
 * relative to the OLD origin, so they show displaced by the origin's move (rows of bodies in the sky along the flight
 * line), and their instancer is never deleted (its count never reaches 0). Deleting each instance through its handle
 * still counts it out and marks its page changed, which clears the page table. So the backend deletes every instance it
 * made when the origin moved under it, and, where it can see the move coming, the frame before it.
 *
 * <p>Pure: the backend passes the origin and the camera. No allocation.
 */
public final class OriginGuard {
    /** Flywheel 1.0.6's distance from origin to camera past which it moves the origin (Backends, both backends). */
    public static final double MAX_ORIGIN_DISTANCE = 256;
    /** Frames after an early release before another (a camera hovering near the line doesn't release every frame). */
    public static final int QUIET_FRAMES = 60;

    private double px = Double.NaN, py, pz;
    private int quiet;

    /** Counts: early releases (moves seen coming), and instances deleted after a move (for count.crowd.gpu.orphans). */
    public long early, late;

    /**
     * This frame's camera against the render origin: true when the next frame's camera, at this frame's speed, will be
     * past {@link #MAX_ORIGIN_DISTANCE} (and farther than now): release the instances now, a frame ahead of the move.
     */
    public boolean moveComing(double ox, double oy, double oz, double cx, double cy, double cz) {
        boolean first = Double.isNaN(px);
        double vx = first ? 0 : cx - px, vy = first ? 0 : cy - py, vz = first ? 0 : cz - pz;
        px = cx;
        py = cy;
        pz = cz;
        if (quiet > 0) quiet--;
        double nx = cx + vx - ox, ny = cy + vy - oy, nz = cz + vz - oz;
        double dx = cx - ox, dy = cy - oy, dz = cz - oz;
        double next2 = nx * nx + ny * ny + nz * nz, now2 = dx * dx + dy * dy + dz * dz;
        double line = MAX_ORIGIN_DISTANCE - 2;
        if (quiet == 0 && next2 > line * line && next2 > now2) {
            quiet = QUIET_FRAMES;
            early++;
            return true;
        }
        return false;
    }

    /** The origin moved (or the camera was put somewhere else): start the speed over. */
    public void moved() {
        px = Double.NaN;
        quiet = 0;
    }
}
