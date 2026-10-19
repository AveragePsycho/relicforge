package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.arcana.ArcanaRules;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Arcana (rf456): the relic is a deck of cards. Each cast draws a card into a hand of three (the card
 * flickers off as it's drawn); a full hand, or a sneak-cast, plays it, and pairs, runs, flushes and
 * trips multiply what it does ({@code core.arcana.Combo}). The deck is built on the relic's panel from
 * loot: a shard makes a card of its element's suit, a Facsimile part a fixed card of its own
 * ({@code core.arcana.ArcanaRules}). Fabled decks take trumps; Mythic decks the 22 Major Arcana.
 *
 * <p>Triggers: cast (the deal delivery), hit (a chance per hit draws a card; a full hand plays on what
 * was hit) or kill (each kill draws).
 *
 * <p>Parameters: hand (cards), deck (most cards it holds), power (what its cards play at), trumps and
 * majors (flags, by rarity), peek (the stacked_deck motif: the next card shows, and an empty hand's
 * sneak-cast cuts it to the bottom), chance and cooldown (hit and kill). Standing alone it holds four
 * more cards, starts with two more, and plays harder.
 */
public final class ArcanaRite implements RiteKind {
    public static final String ID = "arcana";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** A deck needs presses or hits to draw on: a pure passive can't. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("psychic")) w += 3;
        if (ctx.hasElement("spatial")) w += 1;
        if (ctx.hasElement("void")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = ctx.tier();
        boolean alone = ctx.standsAlone();
        String trigger = ctx.castsAs(ID) ? Rite.CAST : rng.fork("trigger").chance(0.65) ? Rite.HIT : Rite.KILL;
        int deck = ArcanaRules.DECK_MAX[t] + (alone ? ArcanaRules.ALONE_EXTRA : 0);
        double power = 0.9 + 0.08 * Math.max(0, t - Rarity.RARE.ordinal()) + (alone ? 0.15 : 0) + rng.fork("power").nextDouble(-0.04, 0.04);
        boolean trumps = ctx.rarity().atLeast(Rarity.FABLED);
        boolean majors = ctx.rarity() == Rarity.MYTHIC;
        boolean peek = ctx.has("stacked_deck");
        // Off a cast it fires by chance, so each card is a little weaker than one you chose to draw.
        double chance = trigger.equals(Rite.HIT) ? 0.3 + 0.05 * Math.max(0, t - Rarity.RARE.ordinal()) : 1.0;
        if (!trigger.equals(Rite.CAST)) power *= 0.85;
        return Rite.of(ID, trigger, "hand", ArcanaRules.HAND, "deck", deck, "power", round(power), "trumps", trumps, "majors", majors,
                "peek", peek, "chance", round(chance), "cooldown", trigger.equals(Rite.CAST) ? 0.0 : 0.75, "alone", alone);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        int hand = rite.integer("hand", ArcanaRules.HAND);
        switch (rite.trigger()) {
            case Rite.CAST -> out.add(SignatureText.Line.rite(ID + ".cast", hand));
            case Rite.HIT -> out.add(SignatureText.Line.rite(ID + ".hit", SignatureText.percent(rite.num("chance", 0.3)), hand));
            default -> out.add(SignatureText.Line.rite(ID + ".kill", hand));
        }
        out.add(SignatureText.Line.rite(ID + ".combos"));
        out.add(SignatureText.Line.rite(ID + ".deck", rite.integer("deck", 20)));
        if (rite.flag("trumps")) out.add(SignatureText.Line.rite(ID + ".trumps"));
        if (rite.flag("majors")) out.add(SignatureText.Line.rite(ID + ".majors"));
        if (rite.flag("peek")) out.add(SignatureText.Line.rite(ID + ".peek"));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "psychic", List.of("Foretold", "Dreaming", "Seer's"),
            "spatial", List.of("Shuffled", "Folded", "Wandering"),
            "void", List.of("Blank", "Hollow", "Unturned"),
            "fire", List.of("Burning", "Gilded", "Ember"),
            "blood", List.of("Bloodied", "Marked", "Wagered"));

    private static final List<String> NOUN = List.of("Deck", "Hand", "Arcana", "Spread", "Gambit", "Draw");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Fated", "Dealt", "Fortune's"))) + " " + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
