package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Tidal wall, a Fabled set piece (rf125, idea F8): a wave of the relic's material (water, sand, ash,
 * shards of ice, bone...) rises behind you and rolls forward along your aim, carrying every creature and loose
 * thing it meets and striking each once with the relic's payloads. Only the {@code tidal_wall} delivery
 * performs it.
 *
 * <p>Parameters: width, height, distance (how far it rolls), speed (blocks a tick), share (relic hits).
 */
public final class TidalWallRite implements RiteKind {
    public static final String ID = "tidal_wall";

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
        int width = 7 + 2 * rng.fork("width").nextInt(0, 1) + (ctx.rarity() == Rarity.MYTHIC ? 2 : 0);
        int distance = 18 + 2 * rng.fork("distance").nextInt(0, 2);
        double share = Math.round(rng.fork("share").nextDouble(0.9, 1.2) * (ctx.standsAlone() ? 1.25 : 1) * 1000) / 1000.0;
        return Rite.of(ID, Rite.CAST, "width", width, "height", 3, "distance", distance, "speed", 0.6, "share", share);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast", rite.integer("width", 7), rite.integer("height", 3), rite.integer("distance", 18)));
        out.add(SignatureText.Line.rite(ID + ".carry", String.format(Locale.ROOT, "%.0f", rite.num("share", 1) * refDamage)));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "water", List.of("Rolling", "Breaking", "Drowning"),
            "earth", List.of("Sliding", "Avalanche", "Landslide"),
            "ice", List.of("Glacial", "Calving", "Hailing"),
            "fire", List.of("Ashen", "Cinder", "Pyroclastic"),
            "necrotic", List.of("Bone", "Charnel", "Ossuary"));

    private static final List<String> NOUN = List.of("Tide", "Wave", "Surge", "Breaker", "Flood");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Rising", "Great", "Rolling"))) + " "
                + rng.pick(NOUN);
    }
}
