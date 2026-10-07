package com.jams.relicforge.core.rune;

import java.util.ArrayList;
import java.util.List;

/**
 * The lattice of dots on one block face (rf90): where each {@link Hex} sits on the face, which ones fit
 * on it, and where a face point lies in the block. The slate screen and the grooves cut into the world
 * both draw from here, so a rune sits on the stone exactly where it was drawn.
 *
 * <p>Face coordinates run u across (left to right as you face it) and v down, 0..1, the lattice centred.
 */
public final class Slate {
    private Slate() {}

    /** One lattice step, in blocks. */
    public static final double SPACING = 1 / 12.0;
    /** How far from the face's centre a dot may sit (keeps a margin at the edges). */
    public static final double HALF = 0.44;
    /** Face ids, as Minecraft names its directions. */
    public static final List<String> FACES = List.of("down", "up", "north", "south", "west", "east");

    public static boolean on(Hex h) {
        double[] p = h.screen(SPACING);
        return Math.abs(p[0]) <= HALF + 1e-9 && Math.abs(p[1]) <= HALF + 1e-9;
    }

    /** Every point of {@code s} is on the slate. */
    public static boolean fits(Stroke s) {
        for (Hex h : s.points()) if (!on(h)) return false;
        return true;
    }

    /** Every dot on the slate, row by row. */
    public static List<Hex> dots() {
        List<Hex> out = new ArrayList<>();
        int n = (int) Math.ceil(HALF / SPACING) + 8;
        for (int r = -n; r <= n; r++) for (int q = -n - n; q <= n + n; q++) if (on(new Hex(q, r))) out.add(new Hex(q, r));
        return out;
    }

    /** Where {@code h} sits on the face: u, v in 0..1. */
    public static double[] uv(Hex h) {
        double[] p = h.screen(SPACING);
        return new double[] {0.5 + p[0], 0.5 + p[1]};
    }

    /**
     * The point at {@code u, v} on face {@code face} of a unit block, in the block's own 0..1 space. As you
     * face a side, u runs to your right and v down; the top is seen facing north, the bottom looking up while
     * facing north.
     */
    public static double[] point(String face, double u, double v) {
        return switch (face) {
            case "north" -> new double[] {1 - u, 1 - v, 0};
            case "south" -> new double[] {u, 1 - v, 1};
            case "west" -> new double[] {0, 1 - v, u};
            case "east" -> new double[] {1, 1 - v, 1 - u};
            case "up" -> new double[] {u, 1, v};
            case "down" -> new double[] {u, 0, 1 - v};
            default -> throw new IllegalArgumentException(face);
        };
    }

    /** The face's outward normal. */
    public static int[] normal(String face) {
        return switch (face) {
            case "north" -> new int[] {0, 0, -1};
            case "south" -> new int[] {0, 0, 1};
            case "west" -> new int[] {-1, 0, 0};
            case "east" -> new int[] {1, 0, 0};
            case "up" -> new int[] {0, 1, 0};
            case "down" -> new int[] {0, -1, 0};
            default -> throw new IllegalArgumentException(face);
        };
    }
}
