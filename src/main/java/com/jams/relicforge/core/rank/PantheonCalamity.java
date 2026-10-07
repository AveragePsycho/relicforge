package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pantheon (rf125, idea M9): a necromancer's and tamer's ultimate. Every thrall, servant and pet the caster
 * has within {@code call} blocks is called to their side, mended and made larger, and for a while each of
 * their blows carries the relic's payloads at {@code share}. The weaker creatures close by (up to
 * {@code max_health}) have their wills broken and join for as long. Parameters: seconds, call, sway (the
 * radius wills break in), max_health, share, burnout.
 */
public final class PantheonCalamity implements CalamityKind {
    public static final String ID = "pantheon";

    private static final Map<String, Integer> LEAN = Map.of("necrotic", 4, "blood", 3, "psychic", 3, "verdant", 2);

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
        int seconds = 15 + rng.fork("seconds").nextInt(0, 3);                                // 15 to 18
        int sway = 12 + 2 * rng.fork("sway").nextInt(0, 2);                                  // 12 to 16
        int maxHealth = 40 + 10 * rng.fork("max_health").nextInt(0, 2);                      // 40 to 60
        double share = CalamityKind.round(0.35 + rng.fork("share").nextDouble(0, 0.15));
        int burnout = 45 + 5 * rng.fork("burnout").nextInt(0, 2);
        return Rite.of(ID, UNLEASH, "seconds", seconds, "call", 64, "sway", sway, "max_health", maxHealth, "share", share,
                "burnout", burnout);
    }

    @Override
    public List<SignatureText.Line> explain(Rite c, double refDamage) {
        return List.of(
                CalamityKind.line(ID + ".call", c.integer("call", 64), c.integer("seconds", 15)),
                CalamityKind.line(ID + ".sway", c.integer("sway", 12), c.integer("max_health", 40)),
                CalamityKind.line(ID + ".lend", String.format(Locale.ROOT, "%.0f", c.num("share", 0.4) * refDamage)),
                CalamityKind.line("burnout", c.integer("burnout", 45)));
    }

    private static final List<String> NAMES = List.of("the Host Assembled", "the Gathered Court", "the Muster", "the Pantheon",
            "the Answering Horde");

    @Override
    public String name(SeededRandom rng, List<String> elements) {
        return rng.pick(NAMES);
    }
}
