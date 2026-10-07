package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Fault line, a Fabled set piece (rf125, idea F7): a stamp, and the ground splits along your aim into a
 * chasm. Creatures over it drop in; a few seconds later it grinds shut on whatever is still inside, which
 * takes a crushing hit and is shoved back up to the surface. Real ground is taken and given back
 * (rank.Earthworks); a relic with permanent_terrain leaves the chasm open. Only the {@code fault_line}
 * delivery performs it.
 *
 * <p>Parameters: length (blocks along the aim), width, depth, seconds (until it shuts), crush (relic hits).
 */
public final class FaultLineRite implements RiteKind {
    public static final String ID = "fault_line";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.FABLED;
    }

    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    @Override
    public double cost() {
        return 0.35;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int length = 12 + rng.fork("length").nextInt(0, 4) + (ctx.rarity() == Rarity.MYTHIC ? 4 : 0);
        int width = ctx.standsAlone() || ctx.rarity() == Rarity.MYTHIC ? 3 : 2;
        double seconds = StasisRite.round1(rng.fork("seconds").nextDouble(3.5, 5));
        double crush = Math.round(rng.fork("crush").nextDouble(1.3, 1.7) * (ctx.standsAlone() ? 1.25 : 1) * 1000) / 1000.0;
        return Rite.of(ID, Rite.CAST, "length", length, "width", width, "depth", 4, "seconds", seconds, "crush", crush);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast", rite.integer("length", 12), rite.integer("width", 2), rite.integer("depth", 4)));
        out.add(SignatureText.Line.rite(ID + ".shut", StasisRite.fmt(rite.num("seconds", 4)),
                String.format(Locale.ROOT, "%.0f", rite.num("crush", 1.5) * refDamage)));
        out.add(SignatureText.Line.rite(ID + ".regrow"));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "earth", List.of("Sundering", "Riven", "Splitting"),
            "force", List.of("Shearing", "Cleaving", "Breaking"),
            "fire", List.of("Molten", "Smouldering", "Burning"),
            "void", List.of("Yawning", "Gaping", "Hungry"));

    private static final List<String> NOUN = List.of("Fault", "Rift", "Chasm", "Seam", "Fissure");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Opening", "Parting", "Deep"))) + " "
                + rng.pick(NOUN);
    }
}
