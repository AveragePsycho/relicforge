package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The World Stops (rf118, idea M1): for a few seconds only the caster moves. Every creature, arrow and
 * falling block within reach hangs where it is; blows struck while time is stopped are held and land all
 * at once when it starts again. Parameters: seconds, radius, held (how much of each held blow lands:
 * more than a plain hit, since they pile up), burnout.
 */
public final class WorldStopCalamity implements CalamityKind {
    public static final String ID = "world_stop";

    private static final Map<String, Integer> LEAN = Map.of("psychic", 4, "spatial", 4, "void", 3, "ice", 2, "lightning", 1);

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int weight(List<String> elements) {
        return 3 + Calamities.lean(elements, LEAN);
    }

    @Override
    public Rite compose(SeededRandom rng, List<String> elements) {
        double seconds = CalamityKind.round(3 + rng.fork("seconds").nextInt(0, 5) * 0.5);   // 3 to 5
        int radius = 24 + 4 * rng.fork("radius").nextInt(0, 3);                             // 24 to 32
        double held = CalamityKind.round(1.1 + rng.fork("held").nextDouble(0, 0.3));
        int burnout = 50 + 5 * rng.fork("burnout").nextInt(0, 3);                           // 50 to 60
        return Rite.of(ID, UNLEASH, "seconds", seconds, "radius", radius, "held", held, "burnout", burnout);
    }

    @Override
    public List<SignatureText.Line> explain(Rite c, double refDamage) {
        return List.of(
                CalamityKind.line(ID + ".stop", String.format(Locale.ROOT, "%.1f", c.num("seconds", 3)), c.integer("radius", 24)),
                CalamityKind.line(ID + ".held", SignatureText.percent(c.num("held", 1.1))),
                CalamityKind.line("burnout", c.integer("burnout", 50)));
    }

    private static final List<String> NAMES = List.of("the Hour Held Still", "the Stopped World", "the Frozen Second",
            "the Breath Between", "the Clock's Silence");

    @Override
    public String name(SeededRandom rng, List<String> elements) {
        return rng.pick(NAMES);
    }
}
