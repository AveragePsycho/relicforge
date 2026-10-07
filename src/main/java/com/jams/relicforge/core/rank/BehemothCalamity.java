package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Behemoth (rf127, idea M6): a beast the size of a Mutant Facsimile, grown in the relic's element, rises under you
 * and you ride it. You steer it with your movement keys; your cast key makes it slam the ground ahead (the relic's
 * payloads, everything near flung away), your jump key makes it leap. When its time is up it crumbles and you
 * drop. (Metamorph's Apex is becoming one; this is riding one.) Parameters: seconds, slam (relic hits), burnout.
 */
public final class BehemothCalamity implements CalamityKind {
    public static final String ID = "behemoth";

    private static final Map<String, Integer> LEAN = Map.of("earth", 4, "necrotic", 3, "blood", 3, "verdant", 2, "force", 2);

    /** Ticks between slams. */
    public static final int SLAM_EVERY = 20;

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
        int seconds = 25 + 5 * rng.fork("seconds").nextInt(0, 2);                          // 25 to 30
        double slam = CalamityKind.round(1.5 + 0.25 * rng.fork("slam").nextInt(0, 3));      // 1.5 to 2
        int burnout = 50 + 5 * rng.fork("burnout").nextInt(0, 3);
        return Rite.of(ID, UNLEASH, "seconds", seconds, "slam", slam, "burnout", burnout);
    }

    @Override
    public List<SignatureText.Line> explain(Rite c, double refDamage) {
        return List.of(
                CalamityKind.line(ID + ".rise", c.integer("seconds", 25)),
                CalamityKind.line(ID + ".slam", String.format(Locale.ROOT, "%.0f", c.num("slam", 1.5) * refDamage), SLAM_EVERY / 20.0),
                CalamityKind.line("burnout", c.integer("burnout", 50)));
    }

    private static final List<String> NAMES = List.of("the Behemoth", "the Leviathan Afoot", "the Walking Mountain", "the Great Beast",
            "the Colossus");

    @Override
    public String name(SeededRandom rng, List<String> elements) {
        return rng.pick(NAMES);
    }
}
