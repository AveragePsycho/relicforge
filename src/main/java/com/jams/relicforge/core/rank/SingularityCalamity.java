package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Singularity (rf125, idea M4): a black point opens where you aim and drinks. Creatures and loose things
 * within {@code pull} blocks spiral in, real blocks tear loose and orbit it, it swells, then it collapses in
 * a blast that throws everything back out. The torn ground grows back unless the relic keeps its terrain.
 * Parameters: seconds (until it collapses), pull, tear (most blocks torn loose), blast (relic hits at the
 * heart), range, burnout.
 */
public final class SingularityCalamity implements CalamityKind {
    public static final String ID = "singularity";

    private static final Map<String, Integer> LEAN = Map.of("void", 4, "spatial", 3, "force", 3, "psychic", 1);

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
        double seconds = CalamityKind.round(4 + rng.fork("seconds").nextInt(0, 2) * 0.5);   // 4 to 5
        int pull = 14 + 2 * rng.fork("pull").nextInt(0, 2);                                  // 14 to 18
        int tear = 24 + 8 * rng.fork("tear").nextInt(0, 2);                                  // 24 to 40
        double blast = CalamityKind.round(3 + rng.fork("blast").nextDouble(0, 1));           // 3 to 4 hits
        int burnout = 45 + 5 * rng.fork("burnout").nextInt(0, 2);
        return Rite.of(ID, UNLEASH, "seconds", seconds, "pull", pull, "tear", tear, "blast", blast, "range", 24, "burnout", burnout);
    }

    @Override
    public List<SignatureText.Line> explain(Rite c, double refDamage) {
        return List.of(
                CalamityKind.line(ID + ".open", c.integer("range", 24), String.format(Locale.ROOT, "%.1f", c.num("seconds", 4))),
                CalamityKind.line(ID + ".drink", c.integer("pull", 14), c.integer("tear", 24)),
                CalamityKind.line(ID + ".collapse", SignatureText.whole(c.num("blast", 3) * refDamage)),
                CalamityKind.line("burnout", c.integer("burnout", 45)));
    }

    private static final List<String> NAMES = List.of("the Black Star", "the Drinking Dark", "the Mouth of Nothing", "the Well",
            "the Collapse");

    @Override
    public String name(SeededRandom rng, List<String> elements) {
        return rng.pick(NAMES);
    }
}
