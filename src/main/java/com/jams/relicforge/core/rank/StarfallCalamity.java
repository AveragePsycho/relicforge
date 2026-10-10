package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Starfall (rf124, idea M3): mark a spot and a meteor of the relic's own material falls on it. It
 * gouges a crater, flings what stood there and leaves its broken shell glowing in the hole; the crater
 * regrows like a fold's space (a relic with permanent_terrain keeps it). Parameters: delay (seconds
 * from the mark to the strike), crater (radius in blocks), impact (the blast, as relic hits), range
 * (how far you can mark), burnout.
 */
public final class StarfallCalamity implements CalamityKind {
    public static final String ID = "starfall";

    private static final Map<String, Integer> LEAN = Map.of("fire", 4, "earth", 4, "force", 3, "void", 2, "ice", 2, "lightning", 1);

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
        double delay = CalamityKind.round(2.5 + rng.fork("delay").nextInt(0, 3) * 0.25);
        int crater = 3 + rng.fork("crater").nextInt(0, 3);                                   // 3 to 5
        double impact = CalamityKind.round(2.5 + rng.fork("impact").nextDouble(0, 1.0));     // 2.5 to 3.5 hits
        int range = 48 + 8 * rng.fork("range").nextInt(0, 3);
        int burnout = 40 + 5 * rng.fork("burnout").nextInt(0, 3);
        return Rite.of(ID, UNLEASH, "delay", delay, "crater", crater, "impact", impact, "range", range, "burnout", burnout);
    }

    @Override
    public List<SignatureText.Line> explain(Rite c, double refDamage) {
        return List.of(
                CalamityKind.line(ID + ".mark", c.integer("range", 48), String.format(Locale.ROOT, "%.1f", c.num("delay", 2.5))),
                CalamityKind.line(ID + ".impact", SignatureText.whole(c.num("impact", 2.5) * refDamage), c.integer("crater", 3)),
                CalamityKind.line(ID + ".crater"),
                CalamityKind.line("burnout", c.integer("burnout", 40)));
    }

    private static final Map<String, String> NOUN = Map.ofEntries(
            Map.entry("fire", "Cinders"), Map.entry("ice", "Hail"), Map.entry("earth", "Stone"), Map.entry("void", "the Hollow Sky"),
            Map.entry("lightning", "Thunder"), Map.entry("water", "the Deep"), Map.entry("force", "Iron"), Map.entry("blood", "Red Rain"),
            Map.entry("necrotic", "Bone"), Map.entry("psychic", "Dreams"), Map.entry("spatial", "Far Places"),
            Map.entry("corrosive", "Rot"), Map.entry("verdant", "Seeds"));

    @Override
    public String name(SeededRandom rng, List<String> elements) {
        String lead = elements.isEmpty() ? "" : elements.get(0);
        return rng.pick(List.of("Starfall of ", "the Falling Star of ", "the Sky's Fist of ")) + NOUN.getOrDefault(ElementBook.base(lead), "Ruin");
    }
}
