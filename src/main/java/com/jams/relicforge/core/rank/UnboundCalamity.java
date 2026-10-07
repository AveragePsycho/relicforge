package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;
import java.util.Map;

/**
 * Unbound (rf125, idea M8): for a few seconds every relic its caster holds costs nothing and never
 * recharges, so everything can be cast again at once; then all of them burn out for much longer than
 * any other calamity. The pure "ultimate". Parameters: seconds, burnout.
 */
public final class UnboundCalamity implements CalamityKind {
    public static final String ID = "unbound";

    private static final Map<String, Integer> LEAN = Map.of("lightning", 3, "fire", 2, "force", 2, "psychic", 1, "blood", 1);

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
        int seconds = 8 + rng.fork("seconds").nextInt(0, 2);                                 // 8 to 10
        int burnout = 80 + 10 * rng.fork("burnout").nextInt(0, 2);                           // 80 to 100
        return Rite.of(ID, UNLEASH, "seconds", seconds, "burnout", burnout);
    }

    @Override
    public List<SignatureText.Line> explain(Rite c, double refDamage) {
        return List.of(CalamityKind.line(ID + ".free", c.integer("seconds", 8)), CalamityKind.line("burnout", c.integer("burnout", 80)));
    }

    private static final List<String> NAMES = List.of("the Unbound Hour", "the Last Reserve", "the Open Floodgate", "the Spendthrift",
            "the Burning Candle");

    @Override
    public String name(SeededRandom rng, List<String> elements) {
        return rng.pick(NAMES);
    }
}
