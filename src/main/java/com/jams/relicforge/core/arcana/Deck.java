package com.jams.relicforge.core.arcana;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An Arcana relic's deck as it stands (rf449): the cards it owns, the draw pile (top first) and the
 * hand. Every card that is in neither is in the discard. Jokers (the wild_card modifier) are not owned:
 * {@link #JOKER} entries in the pile and hand stand for them, and each reshuffle deals in however many
 * the bearer has equipped now. Immutable: the relic stack keeps it as JSON and every change returns a
 * new one.
 *
 * @param cards the deck as built on the panel
 * @param pile  indices into {@code cards} (or {@link #JOKER}), top first
 * @param hand  indices into {@code cards} (or {@link #JOKER}), oldest first
 * @param dealt whether the starter deck has been dealt (a fresh relic has none until first used)
 */
public record Deck(List<Card> cards, List<Integer> pile, List<Integer> hand, boolean dealt) {
    /** A pile or hand entry that is a joker rather than an owned card. */
    public static final int JOKER = -1;
    public static final Deck EMPTY = new Deck(List.of(), List.of(), List.of(), false);

    public Deck {
        cards = List.copyOf(cards);
        pile = clean(pile, cards.size());
        hand = clean(hand, cards.size());
    }

    private static List<Integer> clean(List<Integer> in, int size) {
        List<Integer> out = new ArrayList<>();
        for (Integer i : in) if (i != null && (i == JOKER || (i >= 0 && i < size))) out.add(i);
        return List.copyOf(out);
    }

    public Card card(int index) {
        return index == JOKER ? Card.joker() : cards.get(index);
    }

    public List<Card> handCards() {
        List<Card> out = new ArrayList<>();
        for (int i : hand) out.add(card(i));
        return out;
    }

    /** The top of the draw pile, or null when it's empty (the next draw reshuffles first). */
    public Card next() {
        return pile.isEmpty() ? null : card(pile.get(0));
    }

    /** Cards in the discard (owned cards in neither the pile nor the hand). */
    public int discards() {
        int n = 0;
        for (int i = 0; i < cards.size(); i++) if (!pile.contains(i) && !hand.contains(i)) n++;
        return n;
    }

    /** What a draw did: the deck after it, and the card drawn (null: there was nothing to draw). */
    public record Drawn(Deck deck, Card card, boolean reshuffled) {}

    /**
     * Draws the top card into the hand. An empty pile is first rebuilt from the discard, shuffled, with
     * {@code jokers} jokers dealt in. A full hand ({@code handMax}) draws nothing.
     */
    public Drawn draw(SeededRandom rng, int handMax, int jokers) {
        if (hand.size() >= handMax) return new Drawn(this, null, false);
        Deck d = this;
        boolean shuffled = false;
        if (d.pile.isEmpty()) {
            d = d.reshuffled(rng, jokers);
            shuffled = true;
        }
        if (d.pile.isEmpty()) return new Drawn(d, null, shuffled);
        List<Integer> pile = new ArrayList<>(d.pile), hand = new ArrayList<>(d.hand);
        int top = pile.remove(0);
        hand.add(top);
        Deck out = new Deck(d.cards, pile, hand, true);
        return new Drawn(out, out.card(top), shuffled);
    }

    /** The discard (and any jokers left in the pile) shuffled back under nothing: a new pile. */
    public Deck reshuffled(SeededRandom rng, int jokers) {
        List<Integer> pile = new ArrayList<>();
        for (int i : this.pile) if (i != JOKER) pile.add(i);
        for (int i = 0; i < cards.size(); i++) if (!pile.contains(i) && !hand.contains(i)) pile.add(i);
        int jokersInHand = (int) hand.stream().filter(i -> i == JOKER).count();
        for (int j = jokersInHand; j < jokers; j++) pile.add(JOKER);
        shuffle(pile, rng);
        return new Deck(cards, pile, hand, true);
    }

    /** Plays the hand: its cards go to the discard (jokers go nowhere). */
    public Deck played() {
        return new Deck(cards, pile, List.of(), true);
    }

    /** Takes the top card and puts it at the bottom of the pile (the stacked_deck motif's cut). */
    public Deck cut() {
        if (pile.size() < 2) return this;
        List<Integer> pile = new ArrayList<>(this.pile);
        pile.add(pile.remove(0));
        return new Deck(cards, pile, hand, true);
    }

    /** The deck with {@code card} added at the bottom of the pile, if it holds fewer than {@code max}. */
    public Deck with(Card card, int max) {
        if (cards.size() >= max) return this;
        List<Card> cs = new ArrayList<>(cards);
        cs.add(card);
        List<Integer> pile = new ArrayList<>(this.pile);
        pile.add(cs.size() - 1);
        return new Deck(cs, pile, hand, true);
    }

    /** The deck without card {@code index}: the pile and hand forget it, later indices move down. */
    public Deck without(int index) {
        if (index < 0 || index >= cards.size()) return this;
        List<Card> cs = new ArrayList<>(cards);
        cs.remove(index);
        return new Deck(cs, shift(pile, index), shift(hand, index), true);
    }

    private static List<Integer> shift(List<Integer> in, int removed) {
        List<Integer> out = new ArrayList<>();
        for (int i : in) {
            if (i == removed) continue;
            out.add(i == JOKER || i < removed ? i : i - 1);
        }
        return out;
    }

    /** A fresh deck of {@code cards}, shuffled into the pile (the starter deck). */
    public static Deck dealt(List<Card> cards, SeededRandom rng) {
        List<Integer> pile = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) pile.add(i);
        shuffle(pile, rng);
        return new Deck(cards, pile, List.of(), true);
    }

    private static void shuffle(List<Integer> list, SeededRandom rng) {
        for (int i = list.size() - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            Integer t = list.get(i);
            list.set(i, list.get(j));
            list.set(j, t);
        }
    }

    /** Whether the deck owns this major already (a deck holds each of the 22 at most once). */
    public boolean holdsMajor(String id) {
        for (Card c : cards) if (c.isMajor() && c.major().equals(id)) return true;
        return false;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> cs = new ArrayList<>();
        for (Card c : cards) cs.add(c.toMap());
        m.put("cards", cs);
        m.put("pile", nums(pile));
        m.put("hand", nums(hand));
        if (dealt) m.put("dealt", 1.0);
        return Json.write(m);
    }

    private static List<Object> nums(List<Integer> in) {
        List<Object> out = new ArrayList<>();
        for (int i : in) out.add((double) i);
        return out;
    }

    public static Deck fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Card> cs = new ArrayList<>();
            if (m.get("cards") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> cm) cs.add(Card.fromMap(cm));
            return new Deck(cs, ints(m.get("pile")), ints(m.get("hand")), m.get("dealt") instanceof Number n && n.doubleValue() != 0);
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }

    private static List<Integer> ints(Object o) {
        List<Integer> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object x : l) if (x instanceof Number n) out.add(n.intValue());
        return out;
    }
}
