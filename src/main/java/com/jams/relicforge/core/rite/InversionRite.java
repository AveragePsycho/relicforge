package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Inversion, a Fabled set piece (rf118): a bubble at the aimed point where gravity points the way you were
 * looking when you cast it, snapped to the nearest axis. Look up and everything in it falls onto the
 * ceiling; look ahead and it falls sideways into the far wall; look down and it is slammed into the floor.
 * Creatures take a hit of the relic's payloads when they land hard, and when it ends whatever was on the
 * ceiling falls back down (rite.InversionService). Only the {@code inversion} delivery performs it.
 *
 * <p>Parameters: radius (blocks), seconds, pull (blocks per tick per tick, against vanilla's 0.08), range.
 * Standing alone it is wider and pulls harder.
 */
public final class InversionRite implements RiteKind {
    public static final String ID = "inversion";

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
        boolean mythic = ctx.rarity() == Rarity.MYTHIC;
        double radius = rng.fork("radius").nextDouble(4, 6) + (mythic ? 1 : 0);
        double seconds = rng.fork("seconds").nextDouble(6, 8);
        double pull = rng.fork("pull").nextDouble(0.09, 0.12);
        if (ctx.standsAlone()) {
            radius += 1;
            pull *= 1.2;
        }
        return Rite.of(ID, Rite.CAST, "radius", StasisRite.round1(radius), "seconds", StasisRite.round1(seconds),
                "pull", Math.round(pull * 1000) / 1000.0, "range", 24);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast", StasisRite.fmt(rite.num("radius", 5) * 2), StasisRite.fmt(rite.num("seconds", 7)),
                rite.integer("range", 24)));
        out.add(SignatureText.Line.rite(ID + ".fall", String.format(Locale.ROOT, "%.1f", rite.num("pull", 0.1) / 0.08)));
        out.add(SignatureText.Line.rite(ID + ".land"));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "spatial", List.of("Upturned", "Folded", "Sideways"),
            "force", List.of("Heaving", "Toppling", "Tilted"),
            "void", List.of("Bottomless", "Falling", "Reeling"),
            "earth", List.of("Overturned", "Upended", "Capsized"),
            "psychic", List.of("Dizzying", "Vertiginous", "Unmoored"));

    private static final List<String> NOUN = List.of("Sky", "Fall", "Tilt", "Upheaval", "Keel");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Inverted", "Upside-Down", "Turned"))) + " "
                + rng.pick(NOUN);
    }
}
