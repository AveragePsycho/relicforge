package com.jams.relicforge.core;

import com.jams.relicforge.core.arcana.ArcanaPanel;
import com.jams.relicforge.core.arcana.ArcanaRules;
import com.jams.relicforge.core.arcana.Card;
import com.jams.relicforge.core.arcana.Combo;
import com.jams.relicforge.core.arcana.Deck;
import com.jams.relicforge.core.arcana.MajorArcana;
import com.jams.relicforge.core.arcana.Suit;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.ArcanaRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.Widget;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** rf456 Arcana: the deal delivery's rite, hands and combos, the deck, its presses and its panel page. */
class ArcanaTest {
    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs,
                                     List<String> modifiers, List<String> elements) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, elements, List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    private static Card c(Suit s, int rank) {
        return Card.minor(s, rank, "", false, "test");
    }

    // --- the rite ----------------------------------------------------------------------------------

    @Test
    void dealAlwaysDealsAndOnlyFromRare() {
        assertEquals(Set.of(ArcanaRite.ID), Rites.castKinds("deal"));
        assertEquals(Rarity.RARE, DefaultAxisPool.create().require(AxisType.DELIVERY, "deal").minRarity());
        for (long seed = 0; seed < 200; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, "deal", List.of("burst_damage"), List.of(), List.of(), List.of("psychic")).signature().rite();
                assertEquals(ArcanaRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                assertEquals(ArcanaRules.HAND, rite.integer("hand", 0));
                assertTrue(rite.integer("deck", 0) >= ArcanaRules.DECK_MAX[r.ordinal()]);
                assertEquals(r.atLeast(Rarity.FABLED), rite.flag("trumps"));
                assertEquals(r == Rarity.MYTHIC, rite.flag("majors"));
            }
        }
    }

    @Test
    void theStackedDeckMotifOnlyRollsOnADeckAndPeeks() {
        var pool = DefaultAxisPool.create();
        assertEquals(Set.of("deck"), pool.require(AxisType.MOTIF, "stacked_deck").requiresAny());
        Rite peek = relic(3, Rarity.RARE, "deal", List.of("burst_damage"), List.of("stacked_deck"), List.of(), List.of("psychic"))
                .signature().rite();
        assertTrue(peek.flag("peek"));
    }

    // --- combos ------------------------------------------------------------------------------------

    @Test
    void handsMakeWhatTheySayTheyMake() {
        assertEquals(Combo.Kind.HIGH, Combo.of(List.of(c(Suit.SWORDS, 2))).kind());
        assertEquals(Combo.Kind.SUITED, Combo.of(List.of(c(Suit.CUPS, 2), c(Suit.CUPS, 9))).kind());
        assertEquals(Combo.Kind.PAIR, Combo.of(List.of(c(Suit.CUPS, 9), c(Suit.WANDS, 9))).kind());
        assertEquals(Combo.Kind.PAIR, Combo.of(List.of(c(Suit.CUPS, 9), c(Suit.WANDS, 9), c(Suit.SWORDS, 2))).kind());
        assertEquals(Combo.Kind.FLUSH, Combo.of(List.of(c(Suit.CUPS, 2), c(Suit.CUPS, 9), c(Suit.CUPS, 5))).kind());
        assertEquals(Combo.Kind.RUN, Combo.of(List.of(c(Suit.CUPS, 6), c(Suit.WANDS, 4), c(Suit.SWORDS, 5))).kind());
        assertEquals(Combo.Kind.TRIPS, Combo.of(List.of(c(Suit.CUPS, 6), c(Suit.WANDS, 6), c(Suit.SWORDS, 6))).kind());
        assertEquals(Combo.Kind.STRAIGHT_FLUSH, Combo.of(List.of(c(Suit.PENTACLES, 12), c(Suit.PENTACLES, 13),
                c(Suit.PENTACLES, 14))).kind());
        // The kinds rank as their multipliers do.
        double last = 0;
        for (Combo.Kind k : Combo.Kind.values()) {
            assertTrue(k.multiplier() > last, k.id());
            last = k.multiplier();
        }
    }

    @Test
    void aJokerAndTheFoolMakeTheBestHand() {
        assertEquals(Combo.Kind.STRAIGHT_FLUSH, Combo.of(List.of(c(Suit.SWORDS, 4), c(Suit.SWORDS, 5), Card.joker())).kind());
        assertEquals(Combo.Kind.TRIPS, Combo.of(List.of(c(Suit.SWORDS, 4), c(Suit.CUPS, 4), Card.joker())).kind());
        assertEquals(Combo.Kind.STRAIGHT_FLUSH, Combo.of(List.of(Card.joker(), Card.joker(), Card.joker())).kind());
        assertEquals(Combo.Kind.STRAIGHT_FLUSH, ArcanaRules.combo(List.of(c(Suit.CUPS, 7), c(Suit.CUPS, 8), Card.major("fool"))).kind());
        // Any other major stands apart: two minors and the Tower are just the pair they make.
        assertEquals(Combo.Kind.PAIR, ArcanaRules.combo(List.of(c(Suit.CUPS, 7), c(Suit.WANDS, 7), Card.major("tower"))).kind());
    }

    // --- playing ------------------------------------------------------------------------------------

    @Test
    void aPlayedHandStrikesAsItsComboSays() {
        ArcanaRules.Play run = ArcanaRules.play(List.of(c(Suit.CUPS, 6), c(Suit.WANDS, 4), c(Suit.SWORDS, 5)), 1.0);
        assertEquals(Combo.Kind.RUN, run.combo().kind());
        assertEquals(List.of(0, 1, 2), run.strikes().stream().map(ArcanaRules.Strike::slot).toList());
        ArcanaRules.Play trips = ArcanaRules.play(List.of(c(Suit.CUPS, 6), c(Suit.WANDS, 6), c(Suit.SWORDS, 6)), 1.0);
        assertTrue(trips.strikes().stream().allMatch(ArcanaRules.Strike::around));
        ArcanaRules.Play flush = ArcanaRules.play(List.of(c(Suit.CUPS, 2), c(Suit.CUPS, 9), c(Suit.CUPS, 5)), 1.0);
        assertEquals(4, flush.strikes().size(), "three cards and the suit's bonus");
        // A combo plays each card harder than the same cards with none.
        ArcanaRules.Play high = ArcanaRules.play(List.of(c(Suit.CUPS, 2), c(Suit.WANDS, 9), c(Suit.SWORDS, 5)), 1.0);
        assertTrue(flush.strikes().get(0).power() > high.strikes().get(0).power());
        // A trump lifts the whole hand.
        Card trump = Card.minor(Suit.WANDS, 9, "", true, "test");
        ArcanaRules.Play lifted = ArcanaRules.play(List.of(c(Suit.CUPS, 2), trump, c(Suit.SWORDS, 5)), 1.0);
        assertEquals(high.multiplier() + ArcanaRules.TRUMP_LIFT, lifted.multiplier(), 1e-9);
        // A joker copying a trump (to pair it) plays as a plain card: only the trump itself plays harder.
        ArcanaRules.Play twin = ArcanaRules.play(List.of(Card.minor(Suit.SWORDS, 7, "", true, "test"), Card.joker()), 1.0);
        assertEquals(Combo.Kind.PAIR, twin.combo().kind());
        assertEquals(ArcanaRules.TRUMP_POWER, twin.strikes().get(0).power() / twin.strikes().get(1).power(), 1e-9);
    }

    @Test
    void theRuleBendingMajorsBendTheRules() {
        ArcanaRules.Play magic = ArcanaRules.play(List.of(c(Suit.CUPS, 2), c(Suit.WANDS, 9), Card.major("magician")), 1.0);
        assertEquals(5, magic.strikes().size(), "two minors twice, then the Magician's own");
        assertTrue(ArcanaRules.play(List.of(Card.major("wheel_of_fortune")), 1.0).redeal());
        ArcanaRules.Play tower = ArcanaRules.play(List.of(Card.major("tower")), 1.0);
        assertEquals(1, tower.strikes().size());
        assertFalse(tower.strikes().get(0).effects().isEmpty());
        assertEquals(22, MajorArcana.all().size());
        for (MajorArcana.Major m : MajorArcana.all()) {
            assertTrue(m.rule() != MajorArcana.Rule.NONE || !m.effects().isEmpty(), m.id() + " does nothing");
        }
    }

    @Test
    void everyMinorCardDoesSomethingAndADrawFlickers() {
        for (Suit s : Suit.ALL) {
            for (int r = Card.ACE; r <= Card.KING; r++) {
                Card card = c(s, r);
                assertFalse(ArcanaRules.effects(card).isEmpty());
                ArcanaRules.Strike f = ArcanaRules.flicker(card, 1.0);
                assertEquals(ArcanaRules.rankPower(r) * ArcanaRules.FLICKER, f.power(), 1e-9);
            }
        }
        assertTrue(ArcanaRules.rankPower(Card.KING) > ArcanaRules.rankPower(Card.ACE));
        assertTrue(ArcanaRules.flicker(Card.major("sun"), 1.0).effects().isEmpty(), "a major waits to be played");
    }

    // --- the deck ------------------------------------------------------------------------------------

    @Test
    void drawingFillsTheHandPlayingEmptiesItAndTheDiscardComesBack() {
        SeededRandom rng = new SeededRandom(7);
        List<Card> cards = ArcanaRules.starter("fire", Rarity.RARE, false);
        Deck d = Deck.dealt(cards, rng);
        assertEquals(cards.size(), d.pile().size());
        for (int i = 0; i < ArcanaRules.HAND; i++) {
            Deck.Drawn drawn = d.draw(rng.fork("d" + i), ArcanaRules.HAND, 0);
            assertNotNull(drawn.card());
            d = drawn.deck();
        }
        assertEquals(ArcanaRules.HAND, d.hand().size());
        assertNull(d.draw(rng, ArcanaRules.HAND, 0).card(), "a full hand draws nothing");
        d = d.played();
        assertEquals(0, d.hand().size());
        assertEquals(ArcanaRules.HAND, d.discards());
        // Draw the pile dry: the next draw reshuffles the discard back in, with the jokers dealt in.
        int total = 0;
        boolean reshuffled = false;
        while (total < 40 && !reshuffled) {
            Deck.Drawn drawn = d.draw(rng.fork("x" + total), 1, 2);
            reshuffled = drawn.reshuffled();
            d = drawn.deck().played();
            total++;
        }
        assertTrue(reshuffled);
        assertTrue(d.pile().contains(Deck.JOKER));
        assertEquals(d, Deck.fromJson(d.toJson()));
    }

    @Test
    void removingACardKeepsThePileAndHandPointingAtTheRightCards() {
        List<Card> cards = List.of(c(Suit.SWORDS, 1), c(Suit.SWORDS, 2), c(Suit.SWORDS, 3), c(Suit.SWORDS, 4));
        Deck d = new Deck(cards, List.of(3, 0), List.of(2, Deck.JOKER), true);
        Deck out = d.without(1);
        assertEquals(3, out.cards().size());
        assertEquals(List.of(2, 0), out.pile());
        assertEquals(List.of(1, Deck.JOKER), out.hand());
        assertEquals(4, out.card(out.pile().get(0)).rank());
        assertEquals(1, out.cut().next() == null ? -1 : out.cut().next().rank());
    }

    @Test
    void shardsAndPartsMakeTheirCards() {
        SeededRandom rng = new SeededRandom(11);
        Deck empty = Deck.dealt(List.of(), rng);
        for (int i = 0; i < 50; i++) {
            Card rare = ArcanaRules.shardCard(Rarity.RARE, "fire", Rarity.RARE, empty, rng.fork("r" + i));
            assertEquals(Suit.WANDS, rare.suitOf());
            assertTrue(rare.rank() >= 7 && rare.rank() <= 11);
            assertFalse(rare.trump());
            assertTrue(ArcanaRules.shardCard(Rarity.FABLED, "ice", Rarity.FABLED, empty, rng.fork("f" + i)).trump());
            assertFalse(ArcanaRules.shardCard(Rarity.FABLED, "ice", Rarity.RARE, empty, rng.fork("g" + i)).trump());
        }
        // A Mythic deck takes each major once, then trumps.
        Deck d = empty;
        for (int i = 0; i < 22; i++) {
            Card m = ArcanaRules.shardCard(Rarity.MYTHIC, "void", Rarity.MYTHIC, d, rng.fork("m" + i));
            assertTrue(m.isMajor());
            assertFalse(d.holdsMajor(m.major()));
            d = d.with(m, 99);
        }
        Card after = ArcanaRules.shardCard(Rarity.MYTHIC, "void", Rarity.MYTHIC, d, rng);
        assertTrue(after.isMinor() && after.trump());
        // Every part card is fixed, and every part the panel offers makes one.
        for (String part : ArcanaRules.PARTS.keySet()) assertEquals(ArcanaRules.partCard(part), ArcanaRules.partCard(part));
        assertNull(ArcanaRules.partCard("not_a_part"));
        assertTrue(ArcanaRules.starter("psychic", Rarity.MYTHIC, false).stream().anyMatch(Card::isMajor));
    }

    // --- presses -------------------------------------------------------------------------------------

    @Test
    void everyDeckPressIsReachable() {
        for (int hand = 0; hand <= ArcanaRules.HAND; hand++) {
            for (boolean peek : List.of(false, true)) {
                for (boolean secondary : List.of(false, true)) {
                    List<CastBindings.Action> acts = new ArrayList<>(ArcanaRules.actions(hand, ArcanaRules.HAND, peek));
                    if (secondary) acts.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, Input.SNEAK_CAST));
                    var b = CastBindings.assign(acts);
                    String state = "hand " + hand + " peek " + peek + " secondary " + secondary;
                    for (var a : acts) if (!a.id().equals(CastBindings.SECONDARY)) assertTrue(b.reachable(a.id()), a.id() + " at " + state);
                    if (hand < ArcanaRules.HAND) assertEquals(ArcanaRules.DRAW_ACTION, b.idFor(Input.CAST), state);
                    else assertEquals(ArcanaRules.PLAY_ACTION, b.idFor(Input.CAST), state);
                    if (hand > 0) assertTrue(b.reachable(ArcanaRules.PLAY_ACTION), state);
                    if (hand == 0 && peek) assertEquals(ArcanaRules.CUT_ACTION, b.idFor(Input.SNEAK_CAST), state);
                }
            }
        }
    }

    // --- the panel ---------------------------------------------------------------------------------------

    private static final Rite RITE = Rite.of(ArcanaRite.ID, Rite.CAST, "hand", 3, "deck", 8, "power", 1.0, "peek", true);

    private static Panel panel(Page page) {
        return new Panel("relic:1", com.jams.relicforge.core.ui.panel.Txt.lit("Deck"), 0xC8A050, List.of(page));
    }

    @Test
    void thePanelAddsAndRemovesCardsAndRefusesWhatItShould() {
        SeededRandom rng = new SeededRandom(5);
        Deck d = Deck.dealt(ArcanaRules.starter("fire", Rarity.RARE, false), rng);
        assertTrue(d.cards().size() <= 8);
        List<ArcanaPanel.Offer> offers = List.of(ArcanaPanel.Offer.part("fang", 2), ArcanaPanel.Offer.shard(Rarity.RARE, "ice", 1));
        Map<String, String> view = new HashMap<>();
        view.put(ArcanaPanel.OFFER, "part:fang");
        Page page = ArcanaPanel.page(d, RITE, Rarity.RARE, offers, view);
        PanelAction add = new PanelAction(ArcanaPanel.PAGE, ArcanaPanel.ADD, "");
        int before = d.cards().size();
        if (before < 8) {
            assertNull(add.check(panel(page)));
            ArcanaPanel.Result r = ArcanaPanel.apply(d, RITE, Rarity.RARE, offers, add, view, rng, 0);
            assertEquals(before + 1, r.deck().cards().size());
            assertEquals("part:fang", r.spent().key());
            assertEquals(ArcanaRules.partCard("fang"), r.deck().cards().get(before));
            d = r.deck();
        }
        // Fill it: the add button goes dead.
        while (d.cards().size() < 8) d = d.with(Card.joker(), 8);
        assertFalse(ArcanaPanel.page(d, RITE, Rarity.RARE, offers, view).body().find(ArcanaPanel.ADD).enabled());
        assertNull(ArcanaPanel.apply(d, RITE, Rarity.RARE, offers, add, view, rng, 0).spent());
        // Remove the picked card.
        view.put(ArcanaPanel.PICK, "0");
        PanelAction remove = new PanelAction(ArcanaPanel.PAGE, ArcanaPanel.REMOVE, "");
        assertNull(remove.check(panel(ArcanaPanel.page(d, RITE, Rarity.RARE, offers, view))));
        assertEquals(7, ArcanaPanel.apply(d, RITE, Rarity.RARE, offers, remove, view, rng, 0).deck().cards().size());
        // Not below the floor.
        Deck small = Deck.dealt(List.of(c(Suit.CUPS, 1), c(Suit.CUPS, 2), c(Suit.CUPS, 3), c(Suit.CUPS, 4), c(Suit.CUPS, 5)), rng);
        assertFalse(ArcanaPanel.page(small, RITE, Rarity.RARE, offers, view).body().find(ArcanaPanel.REMOVE).enabled());
        // A shuffle puts the hand back.
        Deck held = small.draw(rng, 3, 0).deck();
        Deck shuffled = ArcanaPanel.apply(held, RITE, Rarity.RARE, offers, new PanelAction(ArcanaPanel.PAGE, ArcanaPanel.SHUFFLE, ""), view, rng, 0).deck();
        assertEquals(0, shuffled.hand().size());
        assertEquals(5, shuffled.pile().size());
    }

    // --- words ------------------------------------------------------------------------------------------

    private static void keys(Object text, Set<String> out) {
        if (text instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k) out.add(k);
            for (Object v : m.values()) keys(v, out);
        } else if (text instanceof List<?> l) {
            for (Object o : l) keys(o, out);
        }
    }

    private static void widgetKeys(Widget w, Set<String> out) {
        keys(w.props(), out);
        for (Widget c : w.children()) widgetKeys(c, out);
    }

    @Test
    void everyWordArcanaShowsIsInTheLangFile() throws Exception {
        String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Set<String> need = new java.util.TreeSet<>();
        SeededRandom rng = new SeededRandom(1);
        List<Card> all = new ArrayList<>();
        for (Suit s : Suit.ALL) for (int r = 1; r <= 14; r++) all.add(Card.minor(s, r, "fire", r == 14, "x"));
        for (String m : MajorArcana.ids()) all.add(Card.major(m));
        all.add(Card.joker());
        for (String e : com.jams.relicforge.core.element.ElementBook.BUILT_IN) all.add(Card.minor(Suit.ofElement(e), 5, e, false, "x"));
        for (Card card : all) {
            keys(ArcanaPanel.name(card), need);
            keys(ArcanaPanel.describe(card), need);
        }
        for (Combo.Kind k : Combo.Kind.values()) need.add(ArcanaPanel.comboKey(k));
        List<ArcanaPanel.Offer> offers = new ArrayList<>();
        for (String part : ArcanaRules.PARTS.keySet()) offers.add(ArcanaPanel.Offer.part(part, 1));
        for (Rarity r : Rarity.values()) offers.add(ArcanaPanel.Offer.shard(r, "fire", 1));
        offers.add(ArcanaPanel.Offer.shard(Rarity.COMMON, "", 1));
        Deck d = Deck.dealt(all.subList(0, 24), rng).draw(rng, 3, 0).deck().draw(rng, 3, 0).deck();
        for (ArcanaPanel.Offer o : offers) {
            for (Rarity relic : List.of(Rarity.RARE, Rarity.MYTHIC)) {
                Map<String, String> view = Map.of(ArcanaPanel.OFFER, o.key(), ArcanaPanel.PICK, "3", ArcanaPanel.DECK_PAGE, "1");
                widgetKeys(ArcanaPanel.page(d, RITE, relic, offers, view).body(), need);
                keys(ArcanaPanel.page(Deck.EMPTY, RITE, relic, List.of(), Map.of()).title(), need);
                widgetKeys(ArcanaPanel.page(Deck.EMPTY, RITE, relic, List.of(), Map.of()).body(), need);
            }
        }
        for (String k : List.of("relicforge.delivery.deal", "relicforge.payload.draw", "relicforge.motif.stacked_deck",
                "relicforge.modifier.wild_card", "explain.relicforge.delivery.deal", "explain.relicforge.effect.draw_card",
                "explain.relicforge.motif.stacked_deck", "explain.relicforge.modifier.wild_card", "tooltip.relicforge.delivery_hint.deal",
                "message.relicforge.arcana.reshuffled", "message.relicforge.arcana.hand_empty", "message.relicforge.arcana.cut_nothing",
                "message.relicforge.arcana.nothing_left", "hud.relicforge.arcana.cut", "demo.relicforge.deal", "demo.relicforge.draw")) need.add(k);
        for (String t : List.of(Rite.CAST, Rite.HIT, Rite.KILL)) need.add("rite.relicforge.arcana." + t);
        for (String t : List.of("combos", "deck", "trumps", "majors", "peek")) need.add("rite.relicforge.arcana." + t);
        List<String> missing = new ArrayList<>();
        for (String k : need) if (!lang.contains("\"" + k + "\"")) missing.add(k);
        assertTrue(missing.isEmpty(), "missing lang keys: " + missing);
    }
}
