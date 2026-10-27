package com.jams.relicforge.core.arcana;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rite;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Arcana's numbers and rules (rf456), pure so tests can hold them: what each card does, how a hand
 * plays, what a shard or a Facsimile part becomes, the starter deck and what a press of the cast key
 * means. The runtime (arcana.ArcanaService) only finds targets and applies the effects.
 */
public final class ArcanaRules {
    private ArcanaRules() {}

    public static final String DRAW_ACTION = "arcana_draw", PLAY_ACTION = "arcana_play", CUT_ACTION = "arcana_cut";
    /** Above a relic's sneak-cast secondary (priority 1): the deck's own presses come first. */
    public static final int DRAW_PRIORITY = 6, PLAY_PRIORITY = 5, CUT_PRIORITY = 4;

    /** Cards in a hand. */
    public static final int HAND = 3;
    /** Most cards a deck may hold, by tier (Rare 20, Fabled 26, Mythic 30); a lone rite holds {@link #ALONE_EXTRA} more. */
    public static final int[] DECK_MAX = {12, 16, 20, 26, 30};
    public static final int ALONE_EXTRA = 4;
    /** The panel won't take a deck below this many cards. */
    public static final int MIN_DECK = 5;
    /** A drawn card plays at once, at this share of its power: every press does something. */
    public static final double FLICKER = 0.35;
    /** Each card of a played hand plays at this share of its power, times the hand's multiplier. */
    public static final double PLAY_SHARE = 0.8;
    /** A trump plays this much harder itself, and lifts the hand's multiplier by {@link #TRUMP_LIFT}. */
    public static final double TRUMP_POWER = 1.5, TRUMP_LIFT = 0.5;
    /** How far a run's cards leap to the next foe, and how wide trips land. */
    public static final double RUN_REACH = 8, TRIPS_RADIUS = 4;

    /** A card's power by rank: the ace 0.6, each rank 0.05 more, the king 1.25. */
    public static double rankPower(int rank) {
        return 0.6 + 0.05 * (Math.max(Card.ACE, Math.min(Card.KING, rank)) - 1);
    }

    public static int deckMax(Rite rite) {
        return Math.max(MIN_DECK, rite.integer("deck", DECK_MAX[Rarity.RARE.ordinal()]));
    }

    // --- what a card does ------------------------------------------------------------------------

    /** A minor card's effects (at power 1: the runtime plays them at the card's power). */
    public static List<EffectSpec> effects(Card card) {
        List<EffectSpec> out = new ArrayList<>();
        Suit s = card.suitOf();
        if (s == null) return out;
        boolean high = card.rank() >= 8;
        switch (s) {
            case SWORDS -> {
                out.add(EffectSpec.of("damage", "share", 0.7));
                out.add(EffectSpec.of("shred", "seconds", 6, "amplifier", high ? 1 : 0));
            }
            case WANDS -> {
                out.add(EffectSpec.of("damage", "share", 0.6));
                out.add(EffectSpec.of("knockback", "strength", 0.8));
            }
            case CUPS -> {
                out.add(EffectSpec.of("damage", "share", 0.25));
                out.add(EffectSpec.of("heal", "share", 0.4, "target", "allies"));
                out.add(EffectSpec.of("mob_effect", "effect", "minecraft:slowness", "seconds", 4, "amplifier", high ? 1 : 0));
            }
            case PENTACLES -> {
                out.add(EffectSpec.of("damage", "share", 0.25));
                out.add(EffectSpec.of("ward", "share", 0.5, "seconds", 10, "target", "self"));
                out.add(EffectSpec.of("root", "seconds", high ? 2 : 1));
            }
        }
        EffectSpec rider = rider(card.element());
        if (rider != null) out.add(rider);
        return out;
    }

    /** What a card's element adds to it (a fire card sets alight), or null (a card with no element). */
    public static EffectSpec rider(String element) {
        if (element == null || element.isEmpty()) return null;
        return switch (ElementBook.base(element)) {
            case "fire" -> EffectSpec.of("ignite", "seconds", 3);
            case "lightning" -> EffectSpec.of("stun", "seconds", 0.5);
            case "force" -> EffectSpec.of("knockback", "strength", 0.6);
            case "water" -> EffectSpec.of("pull", "strength", 0.6);
            case "spatial" -> EffectSpec.of("pull", "strength", 0.9);
            case "ice" -> EffectSpec.of("mob_effect", "effect", "minecraft:slowness", "seconds", 3, "amplifier", 1);
            case "verdant" -> EffectSpec.of("mend", "share", 0.2, "seconds", 5, "target", "self");
            case "earth" -> EffectSpec.of("root", "seconds", 1);
            case "psychic" -> EffectSpec.of("confuse", "seconds", 2);
            case "blood" -> EffectSpec.of("heal", "share", 0.15, "target", "self");
            case "void" -> EffectSpec.of("vulnerable", "seconds", 4, "amplifier", 0);
            case "necrotic" -> EffectSpec.of("mob_effect", "effect", "minecraft:wither", "seconds", 4, "amplifier", 0);
            case "corrosive" -> EffectSpec.of("shred", "seconds", 6, "amplifier", 0);
            default -> null;
        };
    }

    /** What a flush (or straight flush) of a suit adds, once, on the target. */
    public static List<EffectSpec> flushBonus(Suit suit) {
        return switch (suit) {
            case SWORDS -> List.of(EffectSpec.of("amplify", "seconds", 6, "multiplier", 1.3));
            case WANDS -> List.of(EffectSpec.of("area", "radius", 3.5, "effects",
                    List.of(EffectSpec.of("damage", "share", 0.6), EffectSpec.of("knockback", "strength", 1.0))));
            case CUPS -> List.of(EffectSpec.of("cleanse", "target", "allies"), EffectSpec.of("heal", "share", 0.6, "target", "allies"));
            case PENTACLES -> List.of(EffectSpec.of("ward", "share", 0.8, "seconds", 15, "target", "allies"));
        };
    }

    // --- playing a hand --------------------------------------------------------------------------

    /**
     * One thing a played hand does: these effects at this power, on the hand's target (slot 0) or the
     * slot-th foe near it (a run), or on everything round the target (trips).
     */
    public record Strike(List<EffectSpec> effects, double power, int slot, boolean around, Card card) {
        public Strike {
            effects = List.copyOf(effects);
        }
    }

    /**
     * How a hand plays, worked out in full: its combo, multiplier, every strike in order, and whether the
     * Wheel deals a fresh hand after.
     */
    public record Play(Combo combo, double multiplier, List<Strike> strikes, boolean redeal) {
        public Play {
            strikes = List.copyOf(strikes);
        }
    }

    /** The combo a hand makes, the Fool counting as a joker. */
    public static Combo combo(List<Card> hand) {
        List<Card> eval = new ArrayList<>();
        for (Card c : hand) eval.add(MajorArcana.rule(c) == MajorArcana.Rule.FOOL ? Card.joker() : c);
        return Combo.of(eval);
    }

    /** The hand's multiplier: its combo's, lifted by each trump in it. */
    public static double multiplier(List<Card> hand, Combo combo) {
        long trumps = hand.stream().filter(Card::trump).count();
        return combo.multiplier() + TRUMP_LIFT * trumps;
    }

    /** {@code hand} played by a relic whose rite plays at {@code power} (its rolled power). */
    public static Play play(List<Card> hand, double power) {
        Combo combo = combo(hand);
        double mult = multiplier(hand, combo);
        boolean magician = hand.stream().anyMatch(c -> MajorArcana.rule(c) == MajorArcana.Rule.MAGICIAN);
        boolean wheel = hand.stream().anyMatch(c -> MajorArcana.rule(c) == MajorArcana.Rule.WHEEL);
        List<Strike> out = new ArrayList<>();
        // The minors as they counted (a joker as the card it stood for, never a trump: a joker copying a
        // trump's suit and rank doesn't play as one), each with its own trump.
        List<Card> counted = combo.cards();
        for (int pass = 0; pass < (magician ? 2 : 1); pass++) {
            for (int i = 0; i < counted.size(); i++) {
                Card c = counted.get(i);
                double p = power * rankPower(c.rank()) * PLAY_SHARE * mult * (c.trump() ? TRUMP_POWER : 1);
                out.add(new Strike(effects(c), p, combo.kind().run() ? i : 0, combo.kind() == Combo.Kind.TRIPS, c));
            }
        }
        if (combo.kind().flush() && combo.suit() != null) {
            out.add(new Strike(flushBonus(combo.suit()), power * mult, 0, false, null));
        }
        for (Card c : hand) {
            if (!c.isMajor()) continue;
            MajorArcana.get(c.major()).ifPresent(m -> out.add(new Strike(m.effects(), power * mult, 0, false, c)));
        }
        return new Play(combo, mult, out, wheel);
    }

    /** A drawn card's flicker: it plays at once, at {@link #FLICKER} (a major or joker does nothing until played). */
    public static Strike flicker(Card card, double power) {
        if (!card.isMinor()) return new Strike(List.of(), 0, 0, false, card);
        return new Strike(effects(card), power * rankPower(card.rank()) * FLICKER * (card.trump() ? TRUMP_POWER : 1), 0, false, card);
    }

    // --- making cards ----------------------------------------------------------------------------

    /** A Facsimile part's card: its suit and its rank never change, so a deck can be built towards runs. */
    public record PartCard(Suit suit, int rank) {}

    public static final Map<String, PartCard> PARTS = Map.ofEntries(
            Map.entry("tooth", new PartCard(Suit.SWORDS, 3)), Map.entry("fang", new PartCard(Suit.SWORDS, 5)),
            Map.entry("rib", new PartCard(Suit.SWORDS, 8)), Map.entry("barbel", new PartCard(Suit.SWORDS, 10)),
            Map.entry("fin", new PartCard(Suit.WANDS, 4)), Map.entry("cord", new PartCard(Suit.WANDS, 6)),
            Map.entry("fluke", new PartCard(Suit.WANDS, 7)), Map.entry("sinew", new PartCard(Suit.WANDS, 9)),
            Map.entry("gill", new PartCard(Suit.CUPS, 2)), Map.entry("bile", new PartCard(Suit.CUPS, 5)),
            Map.entry("membrane", new PartCard(Suit.CUPS, 8)), Map.entry("eye", new PartCard(Suit.CUPS, 11)),
            Map.entry("scale", new PartCard(Suit.PENTACLES, 3)), Map.entry("plate", new PartCard(Suit.PENTACLES, 7)),
            Map.entry("lure", new PartCard(Suit.PENTACLES, 10)), Map.entry("remains", new PartCard(Suit.PENTACLES, 12)));

    public static Card partCard(String part) {
        PartCard pc = PARTS.get(part);
        return pc == null ? null : Card.minor(pc.suit(), pc.rank(), "", false, "part:" + part);
    }

    /** The ranks a shard of each rarity may make (lowest, highest). */
    public static final int[][] SHARD_RANKS = {{1, 5}, {4, 8}, {7, 11}, {10, 13}, {12, 14}};

    /**
     * A shard's card: its element's suit, a rank in its rarity's band ({@link #SHARD_RANKS}). On a relic of
     * Fabled and up, a shard of the top rank that drops ({@link #trumps}) makes a trump. rf594: this asked for Fabled and
     * Mythic shards, which never drop (shards stop at Rare); the Majors moved to Kernel shards ({@link #kernelCard}).
     */
    public static Card shardCard(Rarity shard, String element, Rarity relic, Deck deck, SeededRandom rng) {
        int[] band = SHARD_RANKS[shard.ordinal()];
        int rank = rng.fork("rank").nextInt(band[0], band[1]);
        return Card.minor(Suit.ofElement(element), rank, element == null ? "" : element, trumps(shard, relic), "shard:" + shard.id());
    }

    /** Whether a shard of {@code shard} makes a trump on a relic of {@code relic}: the top shard rank, on Fabled and up. */
    public static boolean trumps(Rarity shard, Rarity relic) {
        return shard.atLeast(com.jams.relicforge.core.drop.DropTable.SHARD_MAX) && relic.atLeast(Rarity.FABLED);
    }

    /**
     * A Hegemon Kernel shard's card (rf594): on a Mythic relic, a Major Arcana the deck doesn't hold yet, or a trump king
     * of no suit once it holds all 22; null on anything less (it makes nothing there).
     */
    public static Card kernelCard(Rarity relic, Deck deck, SeededRandom rng) {
        if (relic != Rarity.MYTHIC) return null;
        List<String> free = new ArrayList<>();
        for (String id : MajorArcana.ids()) if (!deck.holdsMajor(id)) free.add(id);
        if (!free.isEmpty()) return Card.major(rng.fork("major").pick(free));
        return Card.minor(Suit.ofElement(""), 14, "", true, "kernel");
    }

    /**
     * The deck a relic starts with: two to six of its lead element's suit and a three of each other suit;
     * a lone rite two more of its own; a Mythic deck the Fool besides.
     */
    public static List<Card> starter(String leadElement, Rarity rarity, boolean alone) {
        List<Card> out = new ArrayList<>();
        Suit lead = Suit.ofElement(leadElement);
        int top = alone ? 8 : 6;
        for (int r = 2; r <= top; r++) out.add(Card.minor(lead, r, leadElement, false, "starter"));
        for (Suit s : Suit.ALL) if (s != lead) out.add(Card.minor(s, 3, "", false, "starter"));
        if (rarity == Rarity.MYTHIC) out.add(Card.major("fool"));
        return out;
    }

    // --- presses ---------------------------------------------------------------------------------

    /**
     * What a press could do right now: draw while the hand has room; play once it holds a card (the plain
     * press when it's full, sneak-cast before that); with the stacked deck, cut (sneak-cast) while the hand
     * is empty.
     */
    public static List<Action> actions(int handSize, int handMax, boolean peek) {
        List<Action> out = new ArrayList<>();
        boolean full = handSize >= handMax;
        if (!full) out.add(Action.of(DRAW_ACTION, DRAW_PRIORITY, Input.CAST));
        if (handSize > 0) out.add(full ? Action.of(PLAY_ACTION, PLAY_PRIORITY, Input.CAST, Input.SNEAK_CAST)
                : Action.of(PLAY_ACTION, PLAY_PRIORITY, Input.SNEAK_CAST));
        if (peek && handSize == 0) out.add(Action.of(CUT_ACTION, CUT_PRIORITY, Input.SNEAK_CAST));
        return out;
    }

    /** The action a press resolves to with these actions (as the cast does it). */
    public static String resolve(List<Action> actions, Input input) {
        return CastBindings.assign(actions).idFor(input);
    }
}
