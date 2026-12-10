package com.jams.relicforge.core.gore;

import com.jams.relicforge.core.facsimile.HitParts;

import java.util.ArrayList;
import java.util.List;

/**
 * What limbs a kind of body has and where they are: up to {@link LimbState#MAX} boxes in body pixels at rest (Y up
 * from the soles, the front facing -Z, the creature's right toward +X: core.facsimile.HitParts' space), each with a
 * role, a side and the share of the creature's health it can take. Shared by every creature of a kind; what a single
 * creature has suffered is its {@link LimbState} and its limb health.
 */
public record BodyPlan(List<Limb> limbs, Kind kind, boolean headVital, String id) {

    public enum Role { HEAD, TRUNK, ARM, LEG, TAIL, WING, GROWTH }

    /** How the body stands, which decides its gaits ({@link GaitPick}). */
    public enum Kind { BIPED, QUADRUPED, MANY_LEGGED, OTHER }

    /** One limb: box {@code min}..{@code max} (body pixels), side -1 left, 0 middle, +1 right. */
    public record Limb(Role role, int side, double[] min, double[] max, double share) {
        public double[] centre() {
            return new double[]{(min[0] + max[0]) / 2, (min[1] + max[1]) / 2, (min[2] + max[2]) / 2};
        }
    }

    public BodyPlan {
        if (limbs.size() > LimbState.MAX) limbs = List.copyOf(limbs.subList(0, LimbState.MAX));
        else limbs = List.copyOf(limbs);
    }

    public int size() {
        return limbs.size();
    }

    public Limb limb(int i) {
        return limbs.get(i);
    }

    /** Indices of the limbs with this role. */
    public int[] of(Role role) {
        int n = 0;
        for (Limb l : limbs) if (l.role == role) n++;
        int[] out = new int[n];
        n = 0;
        for (int i = 0; i < limbs.size(); i++) if (limbs.get(i).role == role) out[n++] = i;
        return out;
    }

    /** Height of the whole body, pixels. */
    public double height() {
        double h = 0;
        for (Limb l : limbs) h = Math.max(h, l.max[1]);
        return h;
    }

    public static double defaultShare(Role role, int legs) {
        return switch (role) {
            case HEAD -> 0.20;
            case TRUNK -> 0.40;
            case ARM -> 0.15;
            case LEG -> legs > 4 ? 0.10 : legs > 2 ? 0.15 : 0.20;
            case TAIL, WING -> 0.15;
            case GROWTH -> 0.10;
        };
    }

    private static Kind kindFor(int legs) {
        return legs == 2 ? Kind.BIPED : legs == 4 ? Kind.QUADRUPED : legs > 4 ? Kind.MANY_LEGGED : Kind.OTHER;
    }

    /**
     * A vanilla-proportioned humanoid (zombie, skeleton, villager, piglin, illager: 32 pixels tall). With
     * {@code armsForward} the arms are held straight out in front (zombies), so a blow at chest height in front of it
     * finds an arm.
     */
    public static BodyPlan humanoid(String id, boolean armsForward, boolean headVital) {
        List<Limb> l = new ArrayList<>();
        l.add(new Limb(Role.HEAD, 0, new double[]{-4, 24, -4}, new double[]{4, 32, 4}, 0.20));
        l.add(new Limb(Role.TRUNK, 0, new double[]{-4, 12, -2}, new double[]{4, 24, 2}, 0.40));
        if (armsForward) {
            l.add(new Limb(Role.ARM, 1, new double[]{4, 20, -14}, new double[]{8, 24, -2}, 0.15));
            l.add(new Limb(Role.ARM, -1, new double[]{-8, 20, -14}, new double[]{-4, 24, -2}, 0.15));
        } else {
            l.add(new Limb(Role.ARM, 1, new double[]{4, 12, -2}, new double[]{8, 24, 2}, 0.15));
            l.add(new Limb(Role.ARM, -1, new double[]{-8, 12, -2}, new double[]{-4, 24, 2}, 0.15));
        }
        l.add(new Limb(Role.LEG, 1, new double[]{0, 0, -2}, new double[]{4, 12, 2}, 0.20));
        l.add(new Limb(Role.LEG, -1, new double[]{-4, 0, -2}, new double[]{0, 12, 2}, 0.20));
        return new BodyPlan(l, Kind.BIPED, headVital, id);
    }

    /** A Facsimile's (or any assembled body's) pieces as limbs, in HitParts' order, so slot i is limb i (only a lone head is vital). */
    public static BodyPlan fromHitParts(String id, List<HitParts.Part> parts, boolean headVital) {
        int legs = 0, heads = 0;
        for (HitParts.Part p : parts) {
            if (p.piece() == HitParts.Piece.LEG) legs++;
            if (p.piece() == HitParts.Piece.HEAD) heads++;
        }
        // A body with more than one head lives on when one goes.
        headVital &= heads == 1;
        List<Limb> l = new ArrayList<>();
        for (HitParts.Part p : parts) {
            Role r = switch (p.piece()) {
                case HEAD -> Role.HEAD;
                case ARM -> Role.ARM;
                case LEG -> Role.LEG;
                default -> Role.TRUNK;
            };
            double cx = (p.min()[0] + p.max()[0]) / 2;
            int side = cx > 0.5 ? 1 : cx < -0.5 ? -1 : 0;
            l.add(new Limb(r, side, p.min().clone(), p.max().clone(), defaultShare(r, legs)));
        }
        return new BodyPlan(l, kindFor(legs), headVital, id);
    }

    /**
     * Height bands of a plain box (a creature with no plan of its own): head the top quarter, legs the bottom 35%
     * split left and right, the trunk between with arms on its outer thirds. Pixels, {@code w} wide, {@code h} tall.
     */
    public static BodyPlan bands(String id, double w, double h) {
        double hw = w / 2, legTop = h * 0.35, headBottom = h * 0.75, third = w / 3;
        List<Limb> l = new ArrayList<>();
        l.add(new Limb(Role.HEAD, 0, new double[]{-hw * 0.6, headBottom, -hw * 0.6}, new double[]{hw * 0.6, h, hw * 0.6}, 0.20));
        l.add(new Limb(Role.TRUNK, 0, new double[]{-hw + third, legTop, -hw * 0.5}, new double[]{hw - third, headBottom, hw * 0.5}, 0.40));
        l.add(new Limb(Role.ARM, 1, new double[]{hw - third, legTop, -hw * 0.5}, new double[]{hw, headBottom, hw * 0.5}, 0.15));
        l.add(new Limb(Role.ARM, -1, new double[]{-hw, legTop, -hw * 0.5}, new double[]{-hw + third, headBottom, hw * 0.5}, 0.15));
        l.add(new Limb(Role.LEG, 1, new double[]{0, 0, -hw * 0.5}, new double[]{hw, legTop, hw * 0.5}, 0.20));
        l.add(new Limb(Role.LEG, -1, new double[]{-hw, 0, -hw * 0.5}, new double[]{0, legTop, hw * 0.5}, 0.20));
        return new BodyPlan(l, Kind.BIPED, true, id);
    }
}
