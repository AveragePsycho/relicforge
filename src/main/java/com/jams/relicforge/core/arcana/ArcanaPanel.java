package com.jams.relicforge.core.arcana;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The deck as a relic panel page (rf456): the hand and what it makes, the deck ten cards to a page (pick
 * one to read it or take it out), and the shards and Facsimile parts in your pack that would make a new
 * card. Built and applied here, pure, like the ossuary's page: the runtime hands in what the pack holds
 * ({@link Offer}s) and takes out whatever an add used up.
 */
public final class ArcanaPanel {
    private ArcanaPanel() {}

    public static final String PAGE = "arcana";
    public static final String DECK_PAGE = "deck_page", PICK = "pick", REMOVE = "remove", OFFER = "offer", ADD = "add",
            HAND = "hand";
    public static final int PER_PAGE = 10;
    /** The offer key of Hegemon Kernel shards. */
    public static final String KERNEL = "kernel";
    private static final int MUTED = 0x8A8070, GOLD = 0xF2C14E, REFUSED = 0xFF6B5E;

    /**
     * Something in the bearer's pack that would make a card.
     *
     * @param key     what it is, unique on the page: "shard:&lt;rarity&gt;:&lt;element&gt;" or "part:&lt;part&gt;"
     * @param rarity  a shard's rarity (null for a part)
     * @param element a shard's element ("" for none, or a part)
     * @param part    a part's id ("" for a shard)
     * @param count   how many the pack holds
     */
    public record Offer(String key, Rarity rarity, String element, String part, int count) {
        public static Offer shard(Rarity rarity, String element, int count) {
            return new Offer("shard:" + rarity.id() + ":" + element, rarity, element, "", count);
        }

        public static Offer part(String part, int count) {
            return new Offer("part:" + part, null, "", part, count);
        }

        /** rf594: Hegemon Kernel shards, which make the Major Arcana on a Mythic deck. */
        public static Offer kernel(int count) {
            return new Offer(KERNEL, null, "", "", count);
        }

        public boolean isShard() {
            return rarity != null;
        }

        public boolean isKernel() {
            return key.equals(KERNEL);
        }
    }

    /** What an action did: the deck after it, and which offer it spent one of (null for none). */
    public record Result(Deck deck, Offer spent) {}

    public static Page page(Deck deck, Rite rite, Rarity relic, List<Offer> offers, Map<String, String> view) {
        int max = ArcanaRules.deckMax(rite), handMax = rite.integer("hand", ArcanaRules.HAND);
        List<Card> cards = deck.cards();

        // The hand, what it makes, and what's next.
        List<Widget> left = new ArrayList<>();
        left.add(Widgets.heading(Txt.of("panel.relicforge.arcana.hand", deck.hand().size(), handMax)));
        List<Card> hand = deck.handCards();
        if (hand.isEmpty()) left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.arcana.hand_empty"), MUTED)));
        else {
            List<Map<String, Object>> tiles = new ArrayList<>();
            for (int i = 0; i < hand.size(); i++) tiles.add(tile(Integer.toString(i), hand.get(i)));
            left.add(Widgets.strip(HAND, tiles, "", 22).with("view", true));
            Combo combo = ArcanaRules.combo(hand);
            left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.arcana.makes", Txt.of(comboKey(combo.kind())),
                    Txt.number(round(ArcanaRules.multiplier(hand, combo)))), GOLD)));
        }
        if (rite.flag("peek") && deck.next() != null) {
            left.add(Widgets.text(Txt.of("panel.relicforge.arcana.next", name(deck.next()))));
        }
        left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.arcana.piles", deck.pile().size(), deck.discards()), MUTED)));

        // The deck, a page at a time; the picked card read out.
        int pages = Math.max(1, (cards.size() + PER_PAGE - 1) / PER_PAGE);
        int shown = Math.min(pages - 1, intOf(view.get(DECK_PAGE), 0));
        List<Widget> mid = new ArrayList<>();
        mid.add(Widgets.heading(Txt.of("panel.relicforge.arcana.deck", cards.size(), max)));
        if (pages > 1) {
            List<Map<String, Object>> opts = new ArrayList<>();
            for (int p = 0; p < pages; p++) opts.add(Widgets.option(Integer.toString(p), Txt.of("panel.relicforge.arcana.page", p + 1, pages)));
            mid.add(Widgets.cycle(DECK_PAGE, Txt.of("panel.relicforge.arcana.cards"), opts, Integer.toString(shown), true).with("view", true));
        }
        int picked = pickOf(view, cards.size());
        List<Map<String, Object>> tiles = new ArrayList<>();
        for (int i = shown * PER_PAGE; i < Math.min(cards.size(), (shown + 1) * PER_PAGE); i++) tiles.add(tile(Integer.toString(i), cards.get(i)));
        if (!tiles.isEmpty()) mid.add(Widgets.strip(PICK, tiles, picked < 0 ? "" : Integer.toString(picked), 22).with("view", true));
        if (picked >= 0) {
            Card c = cards.get(picked);
            mid.add(Widgets.text(Txt.colored(name(c), c.color())));
            mid.add(Widgets.text(describe(c)));
        } else {
            mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.arcana.pick"), MUTED)));
        }
        boolean canRemove = picked >= 0 && cards.size() > ArcanaRules.MIN_DECK;
        mid.add(Widgets.button(REMOVE, Txt.of("panel.relicforge.arcana.remove"), canRemove).with("style", "danger").with("confirm", true));
        if (picked >= 0 && !canRemove) mid.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.arcana.min", ArcanaRules.MIN_DECK), REFUSED)));

        // What the pack could add.
        List<Widget> right = new ArrayList<>();
        right.add(Widgets.heading(Txt.of("panel.relicforge.arcana.add_heading")));
        Offer chosen = offerOf(view, offers);
        if (offers.isEmpty()) right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.arcana.no_offers"), MUTED)));
        else {
            List<Map<String, Object>> opts = new ArrayList<>();
            for (Offer o : offers) opts.add(Widgets.option(o.key(), offerName(o)));
            right.add(Widgets.choice(OFFER, null, opts, chosen == null ? "" : chosen.key(), true).with("view", true));
            if (chosen != null) right.add(Widgets.text(makes(chosen, relic)));
        }
        boolean full = cards.size() >= max;
        right.add(Widgets.button(ADD, Txt.of("panel.relicforge.arcana.add"), chosen != null && !full).with("style", "primary"));
        if (full) right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.arcana.full", max), REFUSED)));

        return new Page(PAGE, Txt.of("panel.relicforge.arcana"),
                Widgets.row(new double[] {1.0, 1.35, 1.05}, Widgets.column(left), Widgets.column(mid), Widgets.column(right)));
    }

    /**
     * {@code action} (already checked against the page) applied. View-only actions leave the deck as it is;
     * an add spends one of the offer it names (the runtime takes it out of the pack).
     */
    public static Result apply(Deck deck, Rite rite, Rarity relic, List<Offer> offers, PanelAction action, Map<String, String> view,
                               SeededRandom rng, int jokers) {
        switch (action.widget()) {
            case REMOVE -> {
                int picked = pickOf(view, deck.cards().size());
                if (picked < 0 || deck.cards().size() <= ArcanaRules.MIN_DECK) return new Result(deck, null);
                return new Result(deck.without(picked), null);
            }
            case ADD -> {
                Offer o = offerOf(view, offers);
                if (o == null || o.count() <= 0 || deck.cards().size() >= ArcanaRules.deckMax(rite)) return new Result(deck, null);
                Card c = cardFor(o, relic, deck, rng);
                if (c == null) return new Result(deck, null);
                return new Result(deck.with(c, ArcanaRules.deckMax(rite)), o);
            }
            default -> {
                return new Result(deck, null);
            }
        }
    }

    /** The card an offer makes on this relic (a shard's rank is rolled; a part's is fixed). */
    public static Card cardFor(Offer o, Rarity relic, Deck deck, SeededRandom rng) {
        if (o.isShard()) return ArcanaRules.shardCard(o.rarity(), o.element(), relic, deck, rng);
        if (o.isKernel()) return ArcanaRules.kernelCard(relic, deck, rng);
        return ArcanaRules.partCard(o.part());
    }

    // --- texts ---------------------------------------------------------------------------------------

    public static Map<String, Object> tile(String value, Card c) {
        Map<String, Object> t = Widgets.option(value, Txt.colored(Txt.lit(c.face()), c.color()));
        if (c.trump()) t.put("text", Txt.colored(Txt.lit(c.face() + "*"), GOLD));
        return t;
    }

    /** "Seven of Swords", "The Tower", "Joker"; a trump says so. */
    public static Map<String, Object> name(Card c) {
        if (!c.isMinor()) return Txt.of(c.nameKey());
        Map<String, Object> n = Txt.of("arcana.relicforge.card", Txt.of(c.nameKey()), Txt.of("arcana.relicforge.suit." + c.suit()));
        return c.trump() ? Txt.of("arcana.relicforge.trump", n) : n;
    }

    /** What the card does, in a line. */
    public static Map<String, Object> describe(Card c) {
        if (c.isMajor()) return Txt.of("arcana.relicforge.major." + c.major() + ".does");
        if (c.isJoker()) return Txt.of("arcana.relicforge.joker.does");
        Map<String, Object> suit = Txt.of("arcana.relicforge.suit." + c.suit() + ".does");
        if (c.element().isEmpty() || ArcanaRules.rider(c.element()) == null) return suit;
        return Txt.of("arcana.relicforge.card.element", suit, Txt.of("relicforge.element." + c.element()),
                Txt.of("arcana.relicforge.rider." + com.jams.relicforge.core.element.ElementBook.base(c.element())));
    }

    static Map<String, Object> offerName(Offer o) {
        if (o.isShard()) {
            Map<String, Object> el = o.element().isEmpty() ? Txt.of("arcana.relicforge.no_element") : Txt.of("relicforge.element." + o.element());
            return Txt.of("panel.relicforge.arcana.offer.shard", Txt.of("rarity.relicforge." + o.rarity().id()), el, o.count());
        }
        if (o.isKernel()) return Txt.of("panel.relicforge.arcana.offer.part", Txt.of("item.relicforge.hegemon_kernel_shard"), o.count());
        return Txt.of("panel.relicforge.arcana.offer.part", Txt.of("item.relicforge.facsimile_" + o.part()), o.count());
    }

    /** What an offer would make on this relic, in words. */
    static Map<String, Object> makes(Offer o, Rarity relic) {
        if (o.isShard()) {
            int[] band = ArcanaRules.SHARD_RANKS[o.rarity().ordinal()];
            Map<String, Object> suit = Txt.of("arcana.relicforge.suit." + Suit.ofElement(o.element()).id());
            boolean trump = ArcanaRules.trumps(o.rarity(), relic);
            return Txt.of(trump ? "panel.relicforge.arcana.makes_trump" : "panel.relicforge.arcana.makes_shard",
                    Txt.of("arcana.relicforge.rank." + band[0]), Txt.of("arcana.relicforge.rank." + band[1]), suit);
        }
        if (o.isKernel()) return Txt.of(relic == Rarity.MYTHIC ? "panel.relicforge.arcana.makes_major" : "panel.relicforge.arcana.makes_nothing");
        Card c = ArcanaRules.partCard(o.part());
        return c == null ? Txt.lit("") : Txt.of("panel.relicforge.arcana.makes_part", name(c));
    }

    public static String comboKey(Combo.Kind kind) {
        return "arcana.relicforge.combo." + kind.id();
    }

    // --- view ----------------------------------------------------------------------------------------

    static int pickOf(Map<String, String> view, int size) {
        int p = intOf(view.get(PICK), -1);
        return p >= 0 && p < size ? p : -1;
    }

    static Offer offerOf(Map<String, String> view, List<Offer> offers) {
        String key = view.get(OFFER);
        for (Offer o : offers) if (o.key().equals(key)) return o;
        return null;
    }

    private static int intOf(String s, int fallback) {
        if (s == null || s.isEmpty()) return fallback;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
