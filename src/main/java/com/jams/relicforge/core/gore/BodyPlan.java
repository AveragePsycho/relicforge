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
     * A four-legged animal from its box: {@code w} wide, {@code h} tall (pixels). Head out front at the top, trunk
     * along the back, legs at its corners: front pair first, then the hind pair (GaitPick reads them in that order).
     */
    public static BodyPlan quadruped(String id, double w, double h) {
        double len = Math.max(w, h) * 1.3, hw = w / 2, legTop = h * 0.45, half = len / 2;
        double legW = Math.max(2, w * 0.22), headS = Math.max(3, Math.min(h * 0.45, w * 0.6));
        List<Limb> l = new ArrayList<>();
        l.add(new Limb(Role.HEAD, 0, new double[]{-headS / 2, h - headS, -half - headS * 0.8}, new double[]{headS / 2, h, -half + headS * 0.2}, 0.20));
        l.add(new Limb(Role.TRUNK, 0, new double[]{-hw, legTop, -half}, new double[]{hw, h * 0.9, half}, 0.40));
        double fz = -half + legW, bz = half - legW;
        l.add(leg(1, hw - legW, fz, legW, legTop));
        l.add(leg(-1, -hw + legW, fz, legW, legTop));
        l.add(leg(1, hw - legW, bz, legW, legTop));
        l.add(leg(-1, -hw + legW, bz, legW, legTop));
        return new BodyPlan(l, Kind.QUADRUPED, true, id);
    }

    /** A spider-like body: head in front, a wide trunk, six legs (front to back, right then left) splayed out to its sides. */
    public static BodyPlan manyLegged(String id, double w, double h) {
        double hw = w / 2, legW = Math.max(2, w * 0.12), top = h * 0.8;
        List<Limb> l = new ArrayList<>();
        l.add(new Limb(Role.HEAD, 0, new double[]{-hw * 0.4, h * 0.2, -hw - hw * 0.5}, new double[]{hw * 0.4, top, -hw * 0.4}, 0.20));
        l.add(new Limb(Role.TRUNK, 0, new double[]{-hw * 0.5, h * 0.2, -hw * 0.4}, new double[]{hw * 0.5, top, hw}, 0.40));
        for (int row = 0; row < 3; row++) {
            double z = -hw * 0.3 + row * hw * 0.5;
            for (int side : new int[]{1, -1}) {
                double x0 = side > 0 ? hw * 0.5 : -hw, x1 = side > 0 ? hw : -hw * 0.5;
                l.add(new Limb(Role.LEG, side, new double[]{x0, 0, z - legW / 2}, new double[]{x1, top, z + legW / 2}, 0.10));
            }
        }
        return new BodyPlan(l, Kind.MANY_LEGGED, true, id);
    }

    /**
     * A creeper: four stubby legs under an upright trunk with the head on top (CreeperModel, 26 pixels tall). Front
     * pair first, then the hind pair, as {@link #quadruped}. The head is vital.
     */
    public static BodyPlan creeper(String id) {
        List<Limb> l = new ArrayList<>();
        l.add(new Limb(Role.HEAD, 0, new double[]{-4, 18, -4}, new double[]{4, 26, 4}, 0.25));
        l.add(new Limb(Role.TRUNK, 0, new double[]{-4, 6, -2}, new double[]{4, 18, 2}, 0.40));
        l.add(new Limb(Role.LEG, 1, new double[]{0, 0, -6}, new double[]{4, 6, -2}, 0.15));
        l.add(new Limb(Role.LEG, -1, new double[]{-4, 0, -6}, new double[]{0, 6, -2}, 0.15));
        l.add(new Limb(Role.LEG, 1, new double[]{0, 0, 2}, new double[]{4, 6, 6}, 0.15));
        l.add(new Limb(Role.LEG, -1, new double[]{-4, 0, 2}, new double[]{0, 6, 6}, 0.15));
        return new BodyPlan(l, Kind.QUADRUPED, true, id);
    }

    /**
     * A villager, wandering trader or witch (VillagerModel, 34 pixels): head, trunk, two legs, and its arms folded
     * across its front as one piece (the model's own "arms"), so a blow from in front at chest height takes the arms.
     */
    public static BodyPlan armsCrossed(String id) {
        List<Limb> l = new ArrayList<>();
        l.add(new Limb(Role.HEAD, 0, new double[]{-4, 24, -4}, new double[]{4, 34, 4}, 0.20));
        l.add(new Limb(Role.TRUNK, 0, new double[]{-4, 12, -3}, new double[]{4, 24, 3}, 0.40));
        l.add(new Limb(Role.ARM, 0, new double[]{-8, 15, -6.5}, new double[]{8, 24, -3}, 0.20));
        l.add(new Limb(Role.LEG, 1, new double[]{0, 0, -2}, new double[]{4, 12, 2}, 0.20));
        l.add(new Limb(Role.LEG, -1, new double[]{-4, 0, -2}, new double[]{0, 12, 2}, 0.20));
        return new BodyPlan(l, Kind.BIPED, true, id);
    }

    private static Limb leg(int side, double cx, double cz, double legW, double top) {
        return new Limb(Role.LEG, side, new double[]{cx - legW / 2, 0, cz - legW / 2}, new double[]{cx + legW / 2, top, cz + legW / 2}, 0.15);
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
