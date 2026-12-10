package com.jams.relicforge.core.gore;

/**
 * What a creature's limbs leave it able to do (design: "what a wound does"). Pure numbers from the plan and the
 * packed state, read by the server to set speed and attack modifiers and by AI to pick its moves.
 *
 * @param speed      multiplier on movement speed, 0.2..1
 * @param attack     multiplier on melee damage, 0.35..1
 * @param canRanged  whether it still has a whole-enough arm to draw, throw or aim
 * @param dazed      a Broken head: it wanders and misses targets now and then
 * @param crawling   no working legs: it drags itself on what is left
 */
public record LimbEffects(double speed, double attack, boolean canRanged, boolean dazed, boolean crawling) {

    /** Speed with no legs to stand on: pulling itself by an arm (or a body with no arms), and with nothing to pull with. */
    public static final double CRAWL = 0.5, SQUIRM = 0.2;

    public static final LimbEffects WHOLE = new LimbEffects(1, 1, true, false, false);

    static double score(int stage) {
        return switch (stage) {
            case LimbState.WHOLE -> 1;
            case LimbState.HURT -> 0.85;
            case LimbState.BROKEN -> 0.4;
            default -> 0;
        };
    }

    public static LimbEffects of(BodyPlan plan, long state) {
        if (state == 0) return WHOLE;
        int[] legs = plan.of(BodyPlan.Role.LEG);
        int[] arms = plan.of(BodyPlan.Role.ARM);
        double speed = 1;
        boolean crawling = false;
        if (legs.length > 0) {
            double s = 0;
            int working = 0;
            for (int i : legs) {
                int st = LimbState.stage(state, i);
                s += score(st);
                if (st < LimbState.BROKEN) working++;
            }
            s /= legs.length;
            // Many legs cover for each other: half of them whole is still a decent pace.
            if (legs.length > 2) s = Math.min(1, s * (1 + 0.15 * (legs.length - 2)));
            crawling = working == 0;
            // Jams 2026-12-10: a crawler hauling itself by its arms keeps about half its pace; with no arm left it only squirms.
            boolean pulls = arms.length == 0;
            for (int i : arms) pulls |= LimbState.stage(state, i) < LimbState.BROKEN;
            speed = crawling ? (pulls ? CRAWL : SQUIRM) : 0.3 + 0.7 * s;
        }
        double attack = 1;
        boolean ranged = true;
        if (arms.length > 0) {
            double best = 0, sum = 0;
            for (int i : arms) {
                double sc = score(LimbState.stage(state, i));
                sum += sc;
                best = Math.max(best, sc);
            }
            attack = 0.35 + 0.65 * Math.max(best * 0.75, sum / arms.length);
            ranged = best >= score(LimbState.HURT);
        }
        boolean dazed = false;
        for (int i : plan.of(BodyPlan.Role.HEAD)) if (LimbState.stage(state, i) == LimbState.BROKEN) dazed = true;
        return new LimbEffects(speed, Math.min(1, attack), ranged, dazed, crawling);
    }
}
