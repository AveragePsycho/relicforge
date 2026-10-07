package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Second Sky (rf126, idea M10): a weather domain with no walls. The sky over a wide circle turns the element's
 * (a burning sky raining embers, an unlit void, a storm of shards, ...) for half a minute. Everything under the
 * open sky in it but you is slowly worn by the relic's payloads, and while it holds your relics hit harder.
 * Parameters: seconds, radius, bite (share of a hit, every two seconds), boost (damage multiplier), burnout.
 */
public final class SecondSkyCalamity implements CalamityKind {
    public static final String ID = "second_sky";

    private static final Map<String, Integer> LEAN = Map.of("fire", 3, "lightning", 3, "void", 3, "ice", 2, "water", 2, "psychic", 1);

    /** Seconds between bites. */
    public static final int BITE_EVERY = 2;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int weight(List<String> elements) {
        return 2 + Calamities.lean(elements, LEAN);
    }

    @Override
    public Rite compose(SeededRandom rng, List<String> elements) {
        int seconds = 28 + 2 * rng.fork("seconds").nextInt(0, 2);                          // 28 to 32
        double bite = CalamityKind.round(0.15 + 0.05 * rng.fork("bite").nextInt(0, 2));     // 0.15 to 0.25
        double boost = CalamityKind.round(1.2 + 0.05 * rng.fork("boost").nextInt(0, 2));    // x1.2 to x1.3
        int burnout = 55 + 5 * rng.fork("burnout").nextInt(0, 2);
        return Rite.of(ID, UNLEASH, "seconds", seconds, "radius", 64, "bite", bite, "boost", boost, "burnout", burnout);
    }

    @Override
    public List<SignatureText.Line> explain(Rite c, double refDamage) {
        return List.of(
                CalamityKind.line(ID + ".turn", c.integer("radius", 64), c.integer("seconds", 28)),
                CalamityKind.line(ID + ".wear", String.format(Locale.ROOT, "%.0f", c.num("bite", 0.15) * refDamage), BITE_EVERY),
                CalamityKind.line(ID + ".boost", Math.round((c.num("boost", 1.2) - 1) * 100) + "%"),
                CalamityKind.line("burnout", c.integer("burnout", 55)));
    }

    private static final List<String> NAMES = List.of("the Second Sky", "the Turned Heavens", "the Foreign Weather", "the Low Ceiling",
            "the Sky That Isn't");

    @Override
    public String name(SeededRandom rng, List<String> elements) {
        return rng.pick(NAMES);
    }
}
