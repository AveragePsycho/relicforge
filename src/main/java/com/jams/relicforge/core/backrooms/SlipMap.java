package com.jams.relicforge.core.backrooms;

/**
 * Where the slipstream comes out inside the dome (Jams, 2026-10-22): the Backrooms loop, as far as the world outside is
 * concerned. A walk that would carry you past the wall carries on in from the far side instead, the way walking off one
 * edge of a looping map brings you back on the other: out along the line from the dome's centre, past the edge, and in
 * again from the opposite edge still heading the same way. Seen from out here the Backrooms are 1/{@code scale} the
 * size of the dome and wrap round; in there nothing changes (they shuffle anyway, so nobody can tell).
 *
 * <p>Pure, so it can be tested: {@code backrooms/Slipstream} gives it the way in, the drift and the dome's safe radius.
 */
public final class SlipMap {
    private SlipMap() {}

    /**
     * The spot {@code (x, z)} (the way in plus the scaled walk), looped back inside a disc of radius {@code reach} round
     * 0,0. Inside it, unchanged. Past it, wrapped: the distance from the centre runs on round {@code -reach..reach}
     * along the same line, so a step past the edge comes in a step from the opposite edge. A way in that was itself
     * already past the edge (the wall's apron) has nothing to loop from: it is pulled straight in to the edge instead.
     */
    public static double[] loop(double inX, double inZ, double x, double z, double reach) {
        double r = Math.sqrt(x * x + z * z);
        if (r <= reach) return new double[] {x, z};
        if (reach <= 0) return new double[] {0, 0};
        double ux = x / r, uz = z / r;
        if (inX * inX + inZ * inZ > reach * reach) return new double[] {ux * reach, uz * reach};
        double s = (r + reach) % (2 * reach) - reach;
        return new double[] {ux * s, uz * s};
    }
}
