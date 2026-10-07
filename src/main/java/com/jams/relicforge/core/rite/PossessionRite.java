package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Possession, a Fabled set piece (rf127, idea F2): you leave your body lying where you stand and ride the creature
 * you look at. Your movement keys walk it, your jump makes it jump and your cast key makes it strike what you look
 * at, for a while. Your body is left behind and what hurts it hurts you; when it ends (or your body is struck down,
 * or the creature dies) you wake in it. Bosses and anything too big can't be taken. Only the {@code possession}
 * delivery performs it.
 *
 * <p>Parameters: seconds, range, max_health (biggest creature it can take).
 */
public final class PossessionRite implements RiteKind {
    public static final String ID = "possession";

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
        int seconds = 15 + 5 * rng.fork("seconds").nextInt(0, 3);                           // 15 to 25
        int maxHealth = (ctx.rarity() == Rarity.MYTHIC ? 80 : 40) + 10 * rng.fork("max_health").nextInt(0, 3);
        return Rite.of(ID, Rite.CAST, "seconds", seconds, "range", 16, "max_health", maxHealth);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast", rite.integer("range", 16), rite.integer("max_health", 40), rite.integer("seconds", 15)));
        out.add(SignatureText.Line.rite(ID + ".ride"));
        out.add(SignatureText.Line.rite(ID + ".body"));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "psychic", List.of("Riding", "Usurping", "Borrowed"),
            "necrotic", List.of("Hollow", "Grave", "Worn"),
            "void", List.of("Empty", "Hollow", "Vacant"),
            "blood", List.of("Puppet", "Bound", "Kindred"));

    private static final List<String> NOUN = List.of("Mind", "Skin", "Ride", "Tenancy", "Possession");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Borrowed", "Second", "Stolen"))) + " " + rng.pick(NOUN);
    }
}
