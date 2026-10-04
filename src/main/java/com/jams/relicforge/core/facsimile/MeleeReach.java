package com.jams.relicforge.core.facsimile;

import java.util.ArrayList;
import java.util.List;

/**
 * How far a Facsimile's plain blow really reaches: from its shoulders, as long as its arms (and
 * the hands on the end of them), not from a hitbox. Vanilla's melee reach grows with the hitbox
 * width (twice the width, from the middle), so a broad body struck from two or more blocks past
 * its own hands. Server side; the client's {@link Reach} uses the same arms to decide when a
 * hand gropes for you and when it strikes.
 * <ul>
 *   <li>a biped strikes with its free arms;</li>
 *   <li>a crawler, centipede or dragger with the arms it walks on (a crawler and a centipede rear
 *       up to claw);</li>
 *   <li>a body with no arms at all bites, from its head.</li>
 * </ul>
 */
public final class MeleeReach {
    /** What a hand adds past the wrist, pixels (the arm's length runs shoulder to wrist). */
    public static final double HAND = 3;
    /** A head's bite past its own middle, pixels. */
    public static final double BITE = 5;
    /** How far it leans into a blow, blocks: a box this far past the fingertips is still hit. */
    public static final double SLACK = 0.15;
    /** Within this of touching it (blocks), a blow always lands: it stoops to whatever is pressed against it. */
    public static final double TOUCH = 0.15;

    /**
     * One striking limb at rest.
     *
     * @param from  the shoulder (or the head), body pixels
     * @param reach shoulder to fingertip, pixels
     */
    public record Striker(double[] from, double reach) {}

    private final List<Striker> strikers;
    private final double scale;

    private MeleeReach(List<Striker> strikers, double scale) {
        this.strikers = strikers;
        this.scale = scale;
    }

    public static MeleeReach of(BodyAssembly.Assembled body) {
        List<Striker> out = new ArrayList<>();
        List<BodyLimbs.Limb> arms = new ArrayList<>(BodyLimbs.reaching(body));
        if (arms.isEmpty()) {
            for (BodyLimbs.Limb l : BodyLimbs.walking(body)) {
                if (l.kind() != BodyAssembly.Kind.ARM) continue;
                // A centipede claws with its front pair only.
                if (body.family().equals("many") && l.segment() != 0) continue;
                arms.add(l);
            }
        }
        // Held out straight as the animation drives it (Reach caps a striking arm at 97% of its length).
        for (BodyLimbs.Limb l : arms) out.add(new Striker(l.hip().clone(), l.length() * 0.97 + HAND));
        if (out.isEmpty() && body.head() >= 0) {
            double[] head = BodyPose.fk(body, null).world()[body.head()].apply(0, 3, 0);
            out.add(new Striker(head, BITE));
        }
        if (out.isEmpty()) {
            // Nothing to hit with (a datapack body with no arms and no head): the front of its middle.
            out.add(new Striker(new double[]{0, (body.max()[1] - body.min()[1]) * 0.5, body.min()[2]}, BITE));
        }
        return new MeleeReach(List.copyOf(out), body.scale());
    }

    public List<Striker> strikers() {
        return strikers;
    }

    /**
     * Whether any striking limb reaches the box {@code min..max} (world blocks) with the body
     * standing at {@code f}, allowing {@code slack} blocks (it leans into a blow).
     */
    public boolean reaches(BodyFrame f, double[] min, double[] max, double slack) {
        return gap(f, min, max) <= slack;
    }

    /**
     * Whether two boxes (world blocks) are within {@code margin} of touching. Something pressed up
     * against it can always be hit, however tall it stands over it: it stoops.
     */
    public static boolean touching(double[] aMin, double[] aMax, double[] bMin, double[] bMax, double margin) {
        for (int i = 0; i < 3; i++) {
            if (aMin[i] - margin > bMax[i] || bMin[i] - margin > aMax[i]) return false;
        }
        return true;
    }

    /** How far, blocks, the box is past the nearest fingertip (negative: well inside its reach). */
    public double gap(BodyFrame f, double[] min, double[] max) {
        double k = scale / 16.0, best = Double.MAX_VALUE;
        for (Striker s : strikers) {
            double[] at = f.toWorld(s.from()[0], s.from()[1], s.from()[2]);
            double dx = Math.max(0, Math.max(min[0] - at[0], at[0] - max[0]));
            double dy = Math.max(0, Math.max(min[1] - at[1], at[1] - max[1]));
            double dz = Math.max(0, Math.max(min[2] - at[2], at[2] - max[2]));
            best = Math.min(best, Math.sqrt(dx * dx + dy * dy + dz * dz) - s.reach() * k);
        }
        return best;
    }

    /**
     * The furthest a fingertip gets from the body's middle along the ground, blocks: an upper
     * bound for a reach measured centre to centre (what vanilla's melee goal asks first).
     */
    public double horizontal() {
        double k = scale / 16.0, most = 0;
        for (Striker s : strikers) most = Math.max(most, Math.hypot(s.from()[0], s.from()[2]) + s.reach());
        return most * k;
    }
}
