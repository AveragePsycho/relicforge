package com.jams.relicforge.core.shape;

import com.jams.relicforge.core.facsimile.Mat4;

/**
 * Where grafts sit on a player's model. Positions are in the vanilla model's pixels relative to the model part they
 * ride on (Y down; the left arm on +X; the head's pivot at the neck, an arm's at the shoulder), so a graft follows the
 * part's every turn: a swing, a nod. A graft's own bones are in Facsimile space (Y up, left on -X); {@link #TO_MODEL}
 * turns that round to the model's, and {@code rot} turns a growth so its +Y grows out of the surface there.
 * {@code tools/preview_shapes.py} draws with the same numbers.
 */
public final class GraftPlace {
    private GraftPlace() {}

    public enum Mount { HEAD, BODY, ARM_L, ARM_R }

    public record Place(Mount mount, double[] at, double[] rot) {}

    /** Facsimile space to the model's: X and Y flipped (a half turn about Z, so faces keep their winding). */
    public static final Mat4 TO_MODEL = Mat4.identity().scale(-1, -1, 1);

    public static Place of(String where) {
        return switch (where) {
            case "head" -> new Place(Mount.HEAD, new double[]{0, -8, 0}, new double[]{0, 0, 0});
            case "back" -> new Place(Mount.BODY, new double[]{0, 4, 2}, new double[]{90, 0, 0});
            case "chest" -> new Place(Mount.BODY, new double[]{0, 4.5, -2}, new double[]{-90, 0, 0});
            case "shoulder_l" -> new Place(Mount.ARM_L, new double[]{1, -2, 0}, new double[]{0, 0, 25});
            case "shoulder_r" -> new Place(Mount.ARM_R, new double[]{-1, -2, 0}, new double[]{0, 0, -25});
            default -> throw new IllegalArgumentException("no graft place " + where);
        };
    }

    /** The top of an arm, where a grafted arm hangs from (its own bones turn it out a little). */
    public static Place shoulder(boolean left) {
        return new Place(left ? Mount.ARM_L : Mount.ARM_R, new double[]{left ? 1 : -1, -2, 0}, new double[]{0, 0, 0});
    }

    /** A plain arm's elbow, for a bone shield worn without grafted arms. */
    public static Place elbow(boolean left) {
        return new Place(left ? Mount.ARM_L : Mount.ARM_R, new double[]{left ? 1 : -1, 3, 0}, new double[]{0, 0, 0});
    }

    /**
     * The frame a graft's root sits in, in its mount's model space: moved to {@code at}, turned to Facsimile space,
     * turned by {@code rot}, then scaled ({@code width} across, {@code length} along its Y).
     */
    public static Mat4 root(Place p, double width, double length) {
        return Mat4.identity().translate(p.at()[0], p.at()[1], p.at()[2]).mul(TO_MODEL)
                .rotate(p.rot()[0], p.rot()[1], p.rot()[2]).scale(width, length, width);
    }
}
