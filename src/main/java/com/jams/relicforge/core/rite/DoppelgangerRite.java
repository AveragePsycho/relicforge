package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Doppelganger, a Fabled set piece (rf126, idea F3): a double of you (your skin, your armour and weapons)
 * stands up out of your shadow and fights at your side for a while, casting your other equipped relics at
 * part of their power. Only the {@code doppelganger} delivery performs it.
 *
 * <p>Parameters: seconds (how long it stands), health (share of your max health), power (its relics' power).
 */
public final class DoppelgangerRite implements RiteKind {
    public static final String ID = "doppelganger";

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
        int seconds = 18 + 2 * rng.fork("seconds").nextInt(0, 2) + (ctx.rarity() == Rarity.MYTHIC ? 6 : 0);
        double health = StasisRite.round1(rng.fork("health").nextDouble(0.5, 0.7));
        double power = ctx.standsAlone() || ctx.rarity() == Rarity.MYTHIC ? 0.6 : 0.5;
        return Rite.of(ID, Rite.CAST, "seconds", seconds, "health", health, "power", power);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast", rite.integer("seconds", 18), Math.round(rite.num("health", 0.5) * 100) + "%"));
        out.add(SignatureText.Line.rite(ID + ".relics", Math.round(rite.num("power", 0.5) * 100) + "%"));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "psychic", List.of("Dreamt", "Mirrored", "Second"),
            "void", List.of("Hollow", "Shadow", "Unlit"),
            "spatial", List.of("Folded", "Elsewhere", "Doubled"),
            "blood", List.of("Kindred", "Twin", "Bloodbound"));

    private static final List<String> NOUN = List.of("Double", "Twin", "Shadow", "Reflection", "Echo");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Other", "Second", "Mirrored"))) + " " + rng.pick(NOUN);
    }
}
