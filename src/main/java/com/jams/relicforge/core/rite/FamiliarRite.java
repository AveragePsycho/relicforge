package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Familiar, a Fabled set piece (rf126, idea F9): the relic hatches a small Facsimile of its element, always the
 * same one for the same relic. It follows you, fights what fights you, and every bite lays the relic's stacks;
 * it grows with the relic's level. Cast again to send it back into the relic. It is a thrall underneath
 * (summon.ThrallService) with the {@code kin} perk. Only the {@code familiar} delivery performs it.
 *
 * <p>Parameters: power (share of the base beast it is), seconds (how long it stays out), stacks (per bite).
 */
public final class FamiliarRite implements RiteKind {
    public static final String ID = "familiar";

    /** The beast a familiar is a share of: health and attack before its power and the relic's level. */
    public static final double BASE_HEALTH = 60, BASE_ATTACK = 9;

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
        return 0.3;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        double power = Math.round(rng.fork("power").nextDouble(0.55, 0.75) * 100) / 100.0;
        int stacks = ctx.standsAlone() || ctx.rarity() == Rarity.MYTHIC ? 2 : 1;
        return Rite.of(ID, Rite.CAST, "power", power, "seconds", 600, "stacks", stacks);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        double power = rite.num("power", 0.6);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".hatch", String.format(Locale.ROOT, "%.0f", BASE_HEALTH * power),
                String.format(Locale.ROOT, "%.0f", BASE_ATTACK * power)));
        out.add(SignatureText.Line.rite(ID + ".kin", rite.integer("stacks", 1)));
        out.add(SignatureText.Line.rite(ID + ".recall", rite.integer("seconds", 600) / 60));
        return out;
    }

    private static final Map<String, List<String>> NOUNS = Map.of(
            "fire", List.of("Salamander", "Ember Imp", "Cinderling"),
            "ice", List.of("Rimeling", "Frost Whelp", "Snow Imp"),
            "verdant", List.of("Thornling", "Sprout", "Mossling"),
            "necrotic", List.of("Gravepup", "Bonechild", "Ghoulling"),
            "void", List.of("Shade", "Hollowling", "Voidling"),
            "lightning", List.of("Sparkling", "Stormpup", "Jolt"));

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(NOUNS.getOrDefault(ctx.leadElement(), List.of("Familiar", "Whelp", "Companion")));
    }
}
