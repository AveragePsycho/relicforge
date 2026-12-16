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

    /** @param mirror the right side's place: its growth is drawn mirrored, so a part made for the left reads the same there */
    public record Place(Mount mount, double[] at, double[] rot, boolean mirror, double scale) {
        public Place(Mount mount, double[] at, double[] rot, boolean mirror) {
            this(mount, at, rot, mirror, 1);
        }

        public Place(Mount mount, double[] at, double[] rot) {
            this(mount, at, rot, false);
        }
    }

    /** Facsimile space to the model's: X and Y flipped (a half turn about Z, so faces keep their winding). */
    public static final Mat4 TO_MODEL = Mat4.identity().scale(-1, -1, 1);

    public static Place of(String where) {
        return switch (where) {
            case "head" -> new Place(Mount.HEAD, new double[]{0, -8, 0}, new double[]{0, 0, 0});
            // (rf137) The sides and back of the head, flush: a growth's +Y out of the temple or the nape.
            case "temple_l" -> new Place(Mount.HEAD, new double[]{4, -4.5, 0.5}, new double[]{0, 0, 90});
            case "temple_r" -> new Place(Mount.HEAD, new double[]{-4, -4.5, 0.5}, new double[]{0, 0, -90}, true);
            case "nape" -> new Place(Mount.HEAD, new double[]{0, -3.5, 4}, new double[]{90, 0, 0});
            case "back" -> new Place(Mount.BODY, new double[]{0, 4, 2}, new double[]{90, 0, 0});
            // (rf137) High on the back off to one side, leaning up: an eye stalk peers over the shoulder, not straight out.
            case "upper_back" -> new Place(Mount.BODY, new double[]{-1.8, 2, 2}, new double[]{38, 0, 0});
            // (rf147) Where grafts meet the torso: the front and back of each shoulder's corner, and the front of each hip,
            // for sinew roots laid flat over the skin.
            case "collar_l" -> new Place(Mount.BODY, new double[]{3.0, 1.4, -2}, new double[]{-90, 0, 0});
            case "collar_r" -> new Place(Mount.BODY, new double[]{-3.0, 1.4, -2}, new double[]{-90, 0, 0}, true);
            case "blade_l" -> new Place(Mount.BODY, new double[]{3.0, 1.4, 2}, new double[]{90, 0, 0});
            case "blade_r" -> new Place(Mount.BODY, new double[]{-3.0, 1.4, 2}, new double[]{90, 0, 0}, true);
            case "hip_l" -> new Place(Mount.BODY, new double[]{2.0, 11.2, -2}, new double[]{-90, 0, 0});
            case "hip_r" -> new Place(Mount.BODY, new double[]{-2.0, 11.2, -2}, new double[]{-90, 0, 0}, true);
            case "chest" -> new Place(Mount.BODY, new double[]{0, 4.5, -2}, new double[]{-90, 0, 0});
            case "shoulder_l" -> new Place(Mount.ARM_L, new double[]{1, -2, 0}, new double[]{0, 0, 25});
            case "shoulder_r" -> new Place(Mount.ARM_R, new double[]{-1, -2, 0}, new double[]{0, 0, -25}, true);
            // (rf137) The top of the arm, straight up: a pauldron caps it and drops down its outer side.
            case "shoulder_cap_l" -> new Place(Mount.ARM_L, new double[]{1, -2, 0}, new double[]{0, 0, 0});
            case "shoulder_cap_r" -> new Place(Mount.ARM_R, new double[]{-1, -2, 0}, new double[]{0, 0, 0}, true);
            // The Bloom's growths (zombie outbreak thread E) keep the frame they were made in on a Bloomed's head, so a cap
            // hood rests on the crown; a Bulwark's back shell sits flush on the back at three quarters its size.
            case "crown" -> new Place(Mount.HEAD, new double[]{0, 0, 0}, new double[]{0, 0, 0});
            case "shell" -> new Place(Mount.BODY, new double[]{-0.375, 12.5, -0.625}, new double[]{0, 0, 0}, false, 0.75);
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
                .rotate(p.rot()[0], p.rot()[1], p.rot()[2]).scale(width * p.scale(), length * p.scale(), width * p.scale());
    }
}
