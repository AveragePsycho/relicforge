package com.jams.relicforge.core.covenant;

import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.summon.Grafting;
import com.jams.relicforge.core.summon.ThrallBodies;
import com.jams.relicforge.core.summon.ThrallRecipe;

import java.util.ArrayList;
import java.util.List;

/**
 * The bodies covenant spirits wear (rf447). A spirit comes back as a Facsimile of what it was, like a thrall
 * ({@link ThrallBodies}), but tinted a pale spirit-blue, so nobody takes one for necromancy's grey dead. A fused
 * spirit wears the first's body with the second's head, a pair of its limbs and a growth grafted on.
 */
public final class SpiritBodies {
    private SpiritBodies() {}

    /** The pale spirit-light every spirit is tinted. */
    public static final int TINT = 0x8FE3FF;
    /** Grafts a fusion makes. */
    public static final int FUSION_GRAFTS = 4;

    public static BodyGenome of(BodyPool pool, Spirit s) {
        return tinted(ThrallBodies.of(pool, s.remains()));
    }

    public static BodyGenome tinted(BodyGenome b) {
        return new BodyGenome(b.seed(), b.plan(), b.torso(), b.segments(), b.head(), b.armL(), b.armR(), b.legL(), b.legR(), b.growths(),
                b.skin(), b.gait(), b.quirks(), b.scale(), TINT, b.fixtures());
    }

    /** {@code a}'s body with {@code b}'s parts grafted on (whichever fit), as JSON for the fused spirit's remains. */
    public static String fused(BodyPool pool, Spirit a, Spirit b, long seed) {
        SeededRandom rng = new SeededRandom(seed);
        List<ThrallRecipe.Graft> grafts = new ArrayList<>();
        grafts.add(new ThrallRecipe.Graft(Grafting.HEAD, 1));
        if (rng.chance(0.5)) {
            grafts.add(new ThrallRecipe.Graft(Grafting.ARM_L, 1));
            grafts.add(new ThrallRecipe.Graft(Grafting.ARM_R, 1));
        } else {
            grafts.add(new ThrallRecipe.Graft(Grafting.LEG_L, 1));
            grafts.add(new ThrallRecipe.Graft(Grafting.LEG_R, 1));
        }
        grafts.add(new ThrallRecipe.Graft(Grafting.GROWTH, 1));
        Grafting.Result r = Grafting.build(pool, List.of(ThrallBodies.of(pool, a.remains()), ThrallBodies.of(pool, b.remains())),
                new ThrallRecipe(0, grafts), FUSION_GRAFTS);
        return r.body().toJson();
    }
}
