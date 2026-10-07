package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Domain establishment (rf91): a Mythic relic cast through the {@code domain_expansion} delivery closes a
 * sphere of its own material over everything around the caster. Nothing inside can get out until it
 * ends or is cracked open from outside, and on every beat the relic's payload lands on every enemy
 * inside: it can't miss. A barrier shell (support) is the simple domain: it takes the hit for its
 * bearer and keeps the rest of the payload off. When the domain ends, every relic the caster holds
 * burns out for a while. Two domains that cut into each other clash, and the weaker collapses
 * ({@link DomainRules}).
 *
 * <p>Parameters: radius (blocks), seconds (how long it stands), beat (seconds between sure-hits),
 * share (each sure-hit as a share of a relic cast), integrity (what it takes to crack from outside),
 * burnout (seconds every relic is locked after). Standing alone it is wider, lasts longer and hits harder.
 */
public final class DomainRite implements RiteKind {
    public static final String ID = "domain";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.MYTHIC;
    }

    /** Only its own delivery establishes a domain. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    @Override
    public double cost() {
        return 0.4;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        boolean alone = ctx.standsAlone();
        int radius = 8 + rng.fork("radius").nextInt(0, 2) + (alone ? 1 : 0);
        int seconds = 14 + rng.fork("seconds").nextInt(0, 4) + (alone ? 4 : 0);
        double beat = round(2.0 - rng.fork("beat").nextDouble(0, 0.5) - (alone ? 0.25 : 0));
        double share = round(0.5 + rng.fork("share").nextDouble(0, 0.15) + (alone ? 0.15 : 0));
        int integrity = 60 + 5 * rng.fork("integrity").nextInt(0, 4) + (alone ? 20 : 0);
        int burnout = 40 - 2 * rng.fork("burnout").nextInt(0, 3) - (alone ? 8 : 0);
        return Rite.of(ID, Rite.CAST, "radius", radius, "seconds", seconds, "beat", beat, "share", share,
                "integrity", integrity, "burnout", burnout);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast", rite.integer("radius", 8), rite.integer("seconds", 14)));
        out.add(SignatureText.Line.rite(ID + ".sure_hit", String.format(Locale.ROOT, "%.1f", rite.num("beat", 2)),
                SignatureText.percent(rite.num("share", 0.5))));
        out.add(SignatureText.Line.rite(ID + ".crack", rite.integer("integrity", 60)));
        out.add(SignatureText.Line.rite(ID + ".simple"));
        out.add(SignatureText.Line.rite(ID + ".clash"));
        out.add(SignatureText.Line.rite(ID + ".burnout", rite.integer("burnout", 40)));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.ofEntries(
            Map.entry("fire", List.of("Kiln", "Furnace", "Cinder")),
            Map.entry("ice", List.of("Glacial", "Frozen", "Rime")),
            Map.entry("lightning", List.of("Thundering", "Charged", "Storm-bound")),
            Map.entry("earth", List.of("Buried", "Stone", "Bedrock")),
            Map.entry("water", List.of("Drowned", "Tidal", "Abyssal")),
            Map.entry("void", List.of("Starless", "Hollow", "Null")),
            Map.entry("psychic", List.of("Dreaming", "Mirrored", "Lucid")),
            Map.entry("necrotic", List.of("Ossuary", "Grave", "Charnel")),
            Map.entry("blood", List.of("Crimson", "Vein-woven", "Sanguine")),
            Map.entry("spatial", List.of("Infinite", "Folded", "Endless")),
            Map.entry("force", List.of("Crushing", "Unyielding", "Iron")),
            Map.entry("corrosive", List.of("Rotting", "Caustic", "Festering")),
            Map.entry("verdant", List.of("Overgrown", "Thorned", "Rooted")));

    private static final List<String> NOUN = List.of("Domain", "Expanse", "Sanctum", "Precinct", "Enclosure");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Sealed", "Absolute", "Closed"))) + " " + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
