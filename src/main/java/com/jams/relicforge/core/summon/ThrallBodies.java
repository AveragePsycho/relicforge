package com.jams.relicforge.core.summon;

import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.List;

/**
 * The body a thrall raised from some remains wears. A Facsimile comes back in its own body. Anything
 * else comes back as a Facsimile of itself: a body grown from the remains' seed and sized to the
 * original (a chicken's thrall is small, a ravager's huge), winged if it flew, a fish if it swam.
 */
public final class ThrallBodies {
    private ThrallBodies() {}

    /** A Facsimile body stands about this tall at scale 1, in blocks. */
    public static final double BODY_HEIGHT = 2.0;
    /** Smallest and largest a grown thrall is scaled. */
    public static final double MIN_SCALE = 0.5, MAX_SCALE = 1.6;

    public static BodyGenome of(BodyPool pool, Remains r) {
        if (r.facsimile()) {
            try {
                return Grafting.withoutQuirks(BodyGenome.fromJson(r.body()));
            } catch (RuntimeException e) {
                // A body that can't be read grows a new one below.
            }
        }
        long seed = Seeds.combine(r.seed(), Seeds.ofString("thrall:" + r.source()));
        BodyGenome g = switch (r.habitat()) {
            case Remains.SEA -> BodyGenerator.sea(pool, seed, 3);
            case Remains.AIR -> BodyGenerator.generate(pool, seed, List.of("wings"));
            default -> BodyGenerator.generate(pool, seed);
        };
        double scale = r.habitat().equals(Remains.SEA) ? g.scale()
                : Math.max(MIN_SCALE, Math.min(MAX_SCALE, r.height() / BODY_HEIGHT));
        return Grafting.withoutQuirks(new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(),
                g.legL(), g.legR(), g.growths(), g.skin(), g.gait(), g.quirks(), scale, g.tint(), g.fixtures()));
    }

    /** Every remains' body, in ossuary order. */
    public static List<BodyGenome> all(BodyPool pool, Ossuary o) {
        List<BodyGenome> out = new ArrayList<>();
        for (Remains r : o.remains()) out.add(of(pool, r));
        return out;
    }

    /** The next thrall's body from the ossuary and its recipe. */
    public static Grafting.Result raise(BodyPool pool, Ossuary o, int graftLimit) {
        return Grafting.build(pool, all(pool, o), o.recipe(), graftLimit);
    }
}
