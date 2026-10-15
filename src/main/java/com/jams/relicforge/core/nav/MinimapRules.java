package com.jams.relicforge.core.nav;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * The numbers and the geometry of the minimap (the {@code minimap} boon and its {@link MapMotif}s), kept out of the
 * client so they can be tested: how much land it shows, how a spot in the world lands on it (north up, or turned with
 * you), where a mark that's off the map sits on its rim, how the land is shaded, and the footsteps trail.
 *
 * <p>Screen coordinates here are the GUI's: x to the right, y down. North up means world +x is right and world +z
 * (south) is down.
 */
public final class MinimapRules {
    private MinimapRules() {}

    /** The land texture's side (texels). */
    public static final int TEXTURE = 160;
    /** The texture covers this much more than the radius shown, so turning and walking never show its edge. */
    public static final double COVER = 1.5;
    /** Client ticks one pass over the whole texture takes (rows are sampled a few a tick). */
    public static final int PASS_TICKS = 10;
    /** Rows of the texture sampled each client tick. */
    public static final int ROWS_PER_TICK = (TEXTURE + PASS_TICKS - 1) / PASS_TICKS;
    /** Map side on screen (GUI pixels): the client setting's default, least and most. */
    public static final int SIZE = 80, MIN_SIZE = 48, MAX_SIZE = 160;
    /** Contour lines every this many blocks of height. */
    public static final int CONTOUR_STEP = 4;
    /** Under a roof the map is a slice of your level: how far down it looks for a floor. */
    public static final int SLICE_DEPTH = 8;
    /** How far above or below you a creature may be and still get a full-strength pip (they fade past it). */
    public static final double PIP_DEPTH = 8;
    /** A vanilla spawner wakes when a player is this close (the ring the cages motif draws). */
    public static final double SPAWNER_RANGE = 16;
    /** Footsteps: a step is kept every this many blocks, for this many ticks (five minutes), at most this many. */
    public static final double STEP_SPACING = 2;
    public static final int STEP_TICKS = 6000, MAX_STEPS = 600;
    /** Warning: monsters within this many blocks and outside this half-angle of your view flash on the rim. */
    public static final double BEHIND_REACH = 12, VIEW_HALF_ANGLE = 60;
    /** Players' names show when they're this close (blocks). */
    public static final double NAME_REACH = 24;

    /** The radius of land shown (blocks): the boon's magnitude, twice that with Horizons. */
    public static double radius(double magnitude, List<MapMotif> motifs) {
        return Math.max(8, magnitude) * (motifs.contains(MapMotif.HORIZONS) ? 2 : 1);
    }

    /** Blocks per texel for a map of this radius. */
    public static double blocksPerTexel(double radius) {
        return 2 * radius * COVER / TEXTURE;
    }

    /**
     * How far (radians, clockwise on screen) the map is turned: 0 north up; with the helm, so the way you face
     * (Minecraft yaw: 0 south, 90 west, 180 north) points up.
     */
    public static double turn(double yawDegrees, boolean helm) {
        if (!helm) return 0;
        double yaw = Math.toRadians(yawDegrees);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        return -Math.PI / 2 - Math.atan2(fz, fx);
    }

    /** Where a spot {@code dx, dz} blocks from you lands on the map (GUI pixels from its middle), at {@code scale} pixels a block. */
    public static double[] toScreen(double dx, double dz, double turn, double scale) {
        double c = Math.cos(turn), s = Math.sin(turn);
        return new double[] {(dx * c - dz * s) * scale, (dx * s + dz * c) * scale};
    }

    /**
     * A mark that's off a square map of half-side {@code half} slides in along its line from the middle to sit on the rim:
     * {x, y, 1} on the rim, {x, y, 0} where it is.
     */
    public static double[] rim(double x, double y, double half) {
        double far = Math.max(Math.abs(x), Math.abs(y));
        if (far <= half) return new double[] {x, y, 0};
        double f = half / far;
        return new double[] {x * f, y * f, 1};
    }

    /** Whether a spot is on a square map of half-side {@code half} (screen pixels from its middle). */
    public static boolean onMap(double x, double y, double half) {
        return Math.abs(x) <= half && Math.abs(y) <= half;
    }

    /** Vanilla map relief: a column higher than the one north of it is lit, lower is shadowed. */
    public static double relief(int height, int north) {
        if (height > north) return 1.0;
        if (height == north) return 0.86;
        return height < north - 2 ? 0.62 : 0.71;
    }

    /** Whether a contour line runs through a column (its height step differs from its north or west neighbour's). */
    public static boolean contour(int height, int north, int west) {
        int step = Math.floorDiv(height, CONTOUR_STEP);
        return step != Math.floorDiv(north, CONTOUR_STEP) || step != Math.floorDiv(west, CONTOUR_STEP);
    }

    /** With contours, land is tinted by height: deep blue-grey low down, warm and pale up high. */
    public static int heightTint(int rgb, int height, int seaLevel) {
        double t = Math.max(-1, Math.min(1, (height - seaLevel) / 64.0));
        return t >= 0 ? mix(rgb, 0xF2E3B8, t * 0.45) : mix(rgb, 0x2A3550, -t * 0.4);
    }

    /** Water's colour by how deep it is (blocks), darker the deeper. */
    public static int water(int rgb, int depth) {
        return shade(rgb, depth <= 1 ? 1.0 : depth <= 3 ? 0.86 : depth <= 7 ? 0.71 : 0.55);
    }

    /** A floor found {@code depth} blocks below your feet on a slice map, darker the further down. */
    public static int sliceFloor(int rgb, int depth) {
        return shade(rgb, Math.max(0.35, 1.0 - depth * 0.09));
    }

    /** What a wall at head height looks like on a slice map: its block's colour, sunk dark. */
    public static int sliceWall(int rgb) {
        return mix(shade(rgb, 0.4), 0x1A140F, 0.4);
    }

    /** The shadows motif's red hatching: on every fourth diagonal of texels. */
    public static boolean hatch(int u, int v) {
        return ((u + v) & 3) == 0;
    }

    public static final int SHADOW_RED = 0xC0281E;

    public static int shade(int rgb, double f) {
        int r = (int) Math.round(((rgb >> 16) & 0xFF) * f), g = (int) Math.round(((rgb >> 8) & 0xFF) * f), b = (int) Math.round((rgb & 0xFF) * f);
        return (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    public static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = (int) Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = (int) Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return (r << 16) | (g << 8) | bl;
    }

    private static int clamp(int c) {
        return Math.max(0, Math.min(255, c));
    }

    /** Which of the eight ways (0 N, 1 NE ... 7 NW) a Minecraft yaw faces. */
    public static int facing(double yawDegrees) {
        double bearing = ((yawDegrees + 180) % 360 + 360) % 360; // 0 north, clockwise
        return (int) Math.round(bearing / 45) % 8;
    }

    /** A distance as the rim shows it: "84", "1.2k". */
    public static String distance(double blocks) {
        if (blocks < 1000) return String.valueOf((int) Math.round(blocks));
        return String.format(java.util.Locale.ROOT, "%.1fk", blocks / 1000);
    }

    /**
     * Whether a spot {@code dx, dz} from you is outside your view (more than {@link #VIEW_HALF_ANGLE} off where you face)
     * and within {@link #BEHIND_REACH}: the warning motif's rim flash.
     */
    public static boolean behind(double dx, double dz, double yawDegrees) {
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d < 0.5 || d > BEHIND_REACH) return false;
        double yaw = Math.toRadians(yawDegrees);
        double dot = (dx * -Math.sin(yaw) + dz * Math.cos(yaw)) / d;
        return dot < Math.cos(Math.toRadians(VIEW_HALF_ANGLE));
    }

    /** Footsteps: where you walked, a step every {@link #STEP_SPACING} blocks, forgotten after {@link #STEP_TICKS}. */
    public static final class Footsteps {
        public record Step(double x, double z, long tick) {}

        private final Deque<Step> steps = new ArrayDeque<>();

        /** You stand at {@code x, z} at {@code tick}: a step is laid if you've come far enough from the last. */
        public void walk(double x, double z, long tick) {
            forget(tick);
            Step last = steps.peekLast();
            if (last != null) {
                double dx = x - last.x(), dz = z - last.z();
                if (dx * dx + dz * dz < STEP_SPACING * STEP_SPACING) return;
                // A jump (a gate, a teleport) breaks the trail rather than drawing a line across the map.
                if (dx * dx + dz * dz > 64 * 64) steps.clear();
            }
            steps.addLast(new Step(x, z, tick));
            while (steps.size() > MAX_STEPS) steps.removeFirst();
        }

        public void forget(long tick) {
            while (!steps.isEmpty() && tick - steps.peekFirst().tick() > STEP_TICKS) steps.removeFirst();
        }

        public void clear() {
            steps.clear();
        }

        public List<Step> steps() {
            return new ArrayList<>(steps);
        }

        /** How strongly a step shows (1 new, fading to 0.15 at the end of its time). */
        public static double fade(Step s, long tick) {
            double age = Math.max(0, Math.min(1, (tick - s.tick()) / (double) STEP_TICKS));
            return 1 - age * 0.85;
        }
    }
}
