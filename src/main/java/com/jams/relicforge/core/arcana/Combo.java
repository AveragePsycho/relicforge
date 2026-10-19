package com.jams.relicforge.core.arcana;

import java.util.ArrayList;
import java.util.List;

/**
 * What a played hand makes (rf446), like a poker hand cut down to three cards. Only minor cards count:
 * jokers become whatever card makes the best hand, majors stand apart (they play their own effects,
 * at the hand's multiplier).
 *
 * @param kind  the hand
 * @param suit  the suit a suited pair, flush or straight flush shares (null otherwise)
 * @param cards the minor cards as they counted, jokers turned into the cards they stood for
 */
public record Combo(Kind kind, Suit suit, List<Card> cards) {
    public enum Kind {
        /** No combo: each card plays as it is. */
        HIGH("high", 1.0),
        /** Two of a suit. */
        SUITED("suited", 1.25),
        /** Two of a rank. */
        PAIR("pair", 1.6),
        /** Three of a suit: the suit's own bonus too ({@link ArcanaRules#flushBonus}). */
        FLUSH("flush", 1.8),
        /** Three ranks in a row: each card leaps to the next foe. */
        RUN("run", 2.0),
        /** Three of a rank: every card lands on everything round the target. */
        TRIPS("trips", 2.6),
        /** A run all of one suit: both. */
        STRAIGHT_FLUSH("straight_flush", 3.2);

        private final String id;
        private final double multiplier;

        Kind(String id, double multiplier) {
            this.id = id;
            this.multiplier = multiplier;
        }

        public String id() {
            return id;
        }

        public double multiplier() {
            return multiplier;
        }

        public boolean flush() {
            return this == FLUSH || this == STRAIGHT_FLUSH;
        }

        public boolean run() {
            return this == RUN || this == STRAIGHT_FLUSH;
        }
    }

    public static final Combo NONE = new Combo(Kind.HIGH, null, List.of());

    public Combo {
        cards = List.copyOf(cards);
    }

    /** The best hand {@code hand}'s minor cards and jokers make. */
    public static Combo of(List<Card> hand) {
        List<Card> minors = new ArrayList<>();
        int jokers = 0;
        for (Card c : hand) {
            if (c.isJoker()) jokers++;
            else if (c.isMinor()) minors.add(c);
        }
        return best(minors, jokers);
    }

    private static Combo best(List<Card> fixed, int jokers) {
        if (jokers == 0) return judge(fixed);
        Combo best = null;
        for (Suit s : Suit.ALL) {
            for (int r = Card.ACE; r <= Card.KING; r++) {
                List<Card> with = new ArrayList<>(fixed);
                with.add(Card.minor(s, r, "", false, "wild_card"));
                Combo c = best(with, jokers - 1);
                if (best == null || c.kind().ordinal() > best.kind().ordinal()) best = c;
                if (best.kind() == Kind.STRAIGHT_FLUSH) return best; // nothing beats it
            }
        }
        return best;
    }

    /** The hand exactly these minor cards make. */
    static Combo judge(List<Card> cards) {
        if (cards.size() < 2) return new Combo(Kind.HIGH, null, cards);
        boolean sameSuit = cards.stream().map(Card::suit).distinct().count() == 1;
        long ranks = cards.stream().mapToInt(Card::rank).distinct().count();
        Suit suit = sameSuit ? cards.get(0).suitOf() : null;
        if (cards.size() == 2) {
            if (ranks == 1) return new Combo(Kind.PAIR, null, cards);
            return new Combo(sameSuit ? Kind.SUITED : Kind.HIGH, suit, cards);
        }
        // Three (or more: only the first three count).
        List<Card> three = cards.subList(0, 3);
        sameSuit = three.stream().map(Card::suit).distinct().count() == 1;
        suit = sameSuit ? three.get(0).suitOf() : null;
        int[] r = three.stream().mapToInt(Card::rank).sorted().toArray();
        boolean run = r[1] == r[0] + 1 && r[2] == r[1] + 1;
        if (run && sameSuit) return new Combo(Kind.STRAIGHT_FLUSH, suit, three);
        if (r[0] == r[2]) return new Combo(Kind.TRIPS, null, three);
        if (run) return new Combo(Kind.RUN, null, three);
        if (sameSuit) return new Combo(Kind.FLUSH, suit, three);
        if (r[0] == r[1] || r[1] == r[2]) return new Combo(Kind.PAIR, null, three);
        // Two of a suit among three.
        for (int i = 0; i < 3; i++) {
            for (int j = i + 1; j < 3; j++) {
                if (three.get(i).suit().equals(three.get(j).suit())) return new Combo(Kind.SUITED, three.get(i).suitOf(), three);
            }
        }
        return new Combo(Kind.HIGH, null, three);
    }

    public double multiplier() {
        return kind.multiplier();
    }
}
