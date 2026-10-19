package com.jams.relicforge.core.grove;

import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.random.SeededRandom;

/**
 * Breeding two seeds into a third (the Grove rite from Fabled up). The child grows into its first parent's species and
 * takes the second's as its graft, so it does both plants' work; its traits are the parents' mean, pulled a little
 * either way (the {@code salt}, a count of the relic's crossings, makes each cross of the same pair come out
 * differently). Crossing a seed with one of its own kind sharpens it instead: no graft, a wider pull on its traits.
 * Deterministic: the same parents and salt always breed the same child, on client and server alike.
 */
public final class Crossing {
    private Crossing() {}

    /** How far a child's traits may land from its parents' mean, either way. */
    public static final double DRIFT = 0.12, SHARPEN_DRIFT = 0.2;

    public static Seed cross(Seed a, Seed b, long salt) {
        SeededRandom rng = new SeededRandom(Seeds.combine(Seeds.ofString(a.encode() + "|" + b.encode()), salt));
        boolean kin = a.species().equals(b.species());
        double drift = kin ? SHARPEN_DRIFT : DRIFT;
        // A kin cross keeps the first parent's graft; otherwise the second parent's species is grafted in.
        String graft = kin ? a.graft() : b.species();
        double vigour = Seed.round((a.vigour() + b.vigour()) / 2 + rng.fork("vigour").nextDouble(-drift, drift));
        double haste = Seed.round((a.haste() + b.haste()) / 2 + rng.fork("haste").nextDouble(-drift, drift));
        double reach = Seed.round((a.reach() + b.reach()) / 2 + rng.fork("reach").nextDouble(-drift, drift));
        return new Seed(a.species(), graft, vigour, haste, reach, Math.max(a.gen(), b.gen()) + 1);
    }
}
