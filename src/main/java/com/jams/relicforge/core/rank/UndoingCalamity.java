package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;
import java.util.Map;

/**
 * Undoing (rf127, idea M2): the area winds back. Every block broken or placed and every creature's place and
 * health within the radius runs backwards over the last few seconds, shown as the world visibly rewinding. The dead
 * stay dead. Parameters: seconds (how far back), radius, wind (ticks the rewind takes to play), burnout.
 */
public final class UndoingCalamity implements CalamityKind {
    public static final String ID = "undoing";

    private static final Map<String, Integer> LEAN = Map.of("spatial", 4, "psychic", 3, "void", 2, "lightning", 1);

    /** The longest it can reach back, in seconds: what the recorder keeps. */
    public static final int MAX_SECONDS = 10;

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
        int seconds = 8 + rng.fork("seconds").nextInt(0, 3);                                // 8 to 10
        int radius = 24 + 4 * rng.fork("radius").nextInt(0, 2);                             // 24 to 28
        int burnout = 55 + 5 * rng.fork("burnout").nextInt(0, 2);
        return Rite.of(ID, UNLEASH, "seconds", seconds, "radius", radius, "wind", 40, "burnout", burnout);
    }

    @Override
    public List<SignatureText.Line> explain(Rite c, double refDamage) {
        return List.of(
                CalamityKind.line(ID + ".wind", c.integer("radius", 24), c.integer("seconds", 8)),
                CalamityKind.line(ID + ".what"),
                CalamityKind.line("burnout", c.integer("burnout", 55)));
    }

    private static final List<String> NAMES = List.of("the Undoing", "the Unwritten Hour", "the Backward Clock", "the Retraction",
            "the Second Chance");

    @Override
    public String name(SeededRandom rng, List<String> elements) {
        return rng.pick(NAMES);
    }
}
