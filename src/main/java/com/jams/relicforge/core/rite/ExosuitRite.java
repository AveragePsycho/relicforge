package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.exo.ExoRules;
import com.jams.relicforge.core.exo.ExoSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Exosuit, a cornerstone rite: casting folds a suit out of the relic around you, built from modules you forge at the
 * workshop and fit on the relic's panel page (core.exo). A Rare suit is a partial one (chest, arms and legs: plates,
 * servos, a shield, a blade); Fabled opens the back and a shoulder (thrusters and weapons: a press fires them); Mythic
 * opens the other shoulder and a mode that changes the suit's rules: siege (plant your feet to turn it into a gun
 * emplacement) or phantom (crouch to cloak). It runs on the shared heat resource. Only the {@code exosuit} delivery
 * performs it.
 *
 * <p>Parameters: rank (the suit's rarity ordinal), rack (modules it carries), power (weapon strength), vent (heat shed a
 * second), light (the light_frame modifier), mode (Mythic: siege or phantom). Standing alone it carries one more module,
 * vents faster and hits a little harder.
 */
public final class ExosuitRite implements RiteKind {
    public static final String ID = "exosuit";
    public static final String LIGHT_FRAME = "light_frame";
    /** Modules carried, by rank from Rare. */
    static final int[] RACK = {4, 6, 8};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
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
        int t = Math.max(Rarity.RARE.ordinal(), ctx.tier());
        int step = t - Rarity.RARE.ordinal();
        boolean alone = ctx.standsAlone();
        int rack = RACK[Math.min(2, step)] + (alone ? 1 : 0);
        double power = 1 + 0.1 * step + (alone ? 0.1 : 0) + rng.fork("power").nextDouble(-0.05, 0.05);
        double vent = 3 + step + (alone ? 1 : 0);
        String mode = ctx.rarity().atLeast(Rarity.MYTHIC) ? rng.fork("mode").pick(ExoSpec.MODES) : "";
        return Rite.of(ID, Rite.CAST, "rank", t, "rack", rack, "power", Math.round(power * 1000) / 1000.0, "vent", vent,
                "light", ctx.has(LIGHT_FRAME) ? 1.0 : 0.0, "mode", mode);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        ExoSpec s = ExoSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast", s.slots().size()));
        out.add(SignatureText.Line.rite(ID + ".rack", s.rack()));
        out.add(SignatureText.Line.rite(ID + (s.suit().atLeast(Rarity.FABLED) ? ".weapons" : ".partial"),
                String.format(Locale.ROOT, "%.0f", ExoRules.BEAM_SHARE * s.power() * refDamage)));
        out.add(SignatureText.Line.rite(ID + ".heat", StasisRite.fmt(s.vent() * (s.light() ? ExoRules.LIGHT_VENT : 1))));
        if (s.light()) out.add(SignatureText.Line.rite(ID + ".light"));
        if (!s.mode().isEmpty()) out.add(SignatureText.Line.rite(ID + ".mode." + s.mode()));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "fire", List.of("Forge", "Furnace", "Cinder"),
            "lightning", List.of("Dynamo", "Arc", "Galvanic"),
            "force", List.of("Ironclad", "Hammer", "Bulwark"),
            "earth", List.of("Granite", "Quarry", "Bedrock"),
            "ice", List.of("Cryo", "Rime", "Glacier"),
            "void", List.of("Null", "Hollow", "Vacuum"),
            "psychic", List.of("Cortex", "Synapse", "Mind"),
            "metal", List.of("Steel", "Rivet", "Alloy"));

    private static final List<String> NOUN = List.of("Frame", "Rig", "Mantle", "Shell", "Harness", "Carapace");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Iron", "Clockwork", "Brass"))) + " " + rng.pick(NOUN);
    }
}
