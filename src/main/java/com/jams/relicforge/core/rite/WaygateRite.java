package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Opens a pair of linked gates (rf62). Casting the {@code waygate} delivery opens a gate where you
 * aim; casting again opens its twin, and for a while whoever steps into one steps out of the other.
 * A third cast starts a new pair. Who may pass depends on rarity: the caster alone, then their allies,
 * then anything that walks in (a way to drop a charging mob somewhere else).
 *
 * <p>Parameters: range (the most blocks between the two gates), seconds (how long an open pair
 * lasts), passage (self, allies or anyone). Standing alone the pair lasts longer, reaches further and
 * lets one more kind of walker through.
 */
public final class WaygateRite implements RiteKind {
    public static final String ID = "waygate";

    public static final String SELF = "self", ALLIES = "allies", ANYONE = "anyone";
    public static final List<String> PASSAGES = List.of(SELF, ALLIES, ANYONE);

    /** By tier from Rare. */
    static final int[] RANGE = {24, 40, 64};
    static final int[] SECONDS = {20, 30, 45};
    /** The most blocks a pair can span, whatever the relic. */
    public static final int MAX_RANGE = 128;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** A place you open: only a relic whose cast performs it. */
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
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        int range = (int) Math.round((RANGE[t] + rng.fork("range").nextInt(0, 8)) * (alone ? 1.5 : 1));
        int seconds = (int) Math.round((SECONDS[t] + rng.fork("seconds").nextInt(0, 5)) * (alone ? 1.5 : 1));
        String passage = PASSAGES.get(Math.min(PASSAGES.size() - 1, t + (alone ? 1 : 0)));
        return Rite.of(ID, Rite.CAST, "range", Math.min(MAX_RANGE, range), "seconds", seconds, "passage", passage);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast", rite.integer("range", 24)));
        out.add(SignatureText.Line.rite(ID + ".lasts", rite.integer("seconds", 20)));
        out.add(SignatureText.Line.rite(ID + ".passage." + passage(rite)));
        return out;
    }

    public static String passage(Rite rite) {
        String p = rite.str("passage", SELF);
        return PASSAGES.contains(p) ? p : SELF;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "spatial", List.of("Folded", "Seamed", "Short"),
            "void", List.of("Hollow", "Unlit", "Starless"),
            "lightning", List.of("Flashing", "Arcing", "Bright"),
            "psychic", List.of("Dreamt", "Imagined", "Remembered"));

    private static final List<String> NOUN = List.of("Road", "Door", "Threshold", "Passage", "Crossing");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Long", "Hidden", "Other"))) + " " + rng.pick(NOUN);
    }
}
