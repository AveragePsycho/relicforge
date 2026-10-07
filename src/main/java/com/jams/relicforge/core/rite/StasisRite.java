package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Stasis field, a Fabled set piece (rf124): a sphere at the aimed point where everything stops.
 * Creatures, arrows, falling sand and lit TNT hang where they are; your own shots fly into it and hang at
 * its edge, and all of it goes on its way when the field ends. Blows struck at anything held land together
 * then, a little harder (rank.StillTime, shared with the World Stops). Only the {@code stasis_field}
 * delivery performs it.
 *
 * <p>Parameters: radius (blocks), seconds, held (what held blows are worth when they land), range (how far
 * away it can be placed). Standing alone it is wider and lasts longer.
 */
public final class StasisRite implements RiteKind {
    public static final String ID = "stasis";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.FABLED;
    }

    /** A set piece: only its own delivery casts it. */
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
        boolean mythic = ctx.rarity() == Rarity.MYTHIC;
        double radius = rng.fork("radius").nextDouble(5, 7) + (mythic ? 1 : 0);
        double seconds = rng.fork("seconds").nextDouble(3, 4.5);
        double held = rng.fork("held").nextDouble(1.1, 1.25);
        if (ctx.standsAlone()) {
            radius += 1;
            seconds *= 1.25;
            held += 0.1;
        }
        return Rite.of(ID, Rite.CAST, "radius", round1(radius), "seconds", round1(seconds), "held", round(held), "range", 24);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast", fmt(rite.num("radius", 6)), fmt(rite.num("seconds", 3.5)),
                rite.integer("range", 24)));
        out.add(SignatureText.Line.rite(ID + ".hang"));
        out.add(SignatureText.Line.rite(ID + ".held", String.format(Locale.ROOT, "%.0f", rite.num("held", 1.15) * 100)));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "ice", List.of("Frozen", "Rimed", "Glacial"),
            "psychic", List.of("Stilled", "Unblinking", "Hushed"),
            "spatial", List.of("Pinned", "Fixed", "Nailed"),
            "void", List.of("Breathless", "Soundless", "Hollow"),
            "lightning", List.of("Arrested", "Caught", "Halted"));

    private static final List<String> NOUN = List.of("Moment", "Heartbeat", "Breath", "Stillness", "Instant");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Held", "Stopped", "Standing"))) + " "
                + rng.pick(NOUN);
    }

    static String fmt(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
