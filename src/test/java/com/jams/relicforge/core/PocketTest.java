package com.jams.relicforge.core;

import com.jams.relicforge.core.pocket.PocketFacets;
import com.jams.relicforge.core.pocket.PocketFacets.Facet;
import com.jams.relicforge.core.pocket.PocketPiles;
import com.jams.relicforge.core.pocket.PocketQuery;
import com.jams.relicforge.core.relic.Rarity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PocketTest {
    @Test
    void pilesCountEveryItemAgainstRoom() {
        PocketPiles<String> p = new PocketPiles<>();
        assertEquals(1000, p.capacity());
        assertEquals(600, p.insert("fire", 600, false));
        assertEquals(400, p.insert("ice", 900, false)); // only what fits
        assertEquals(0, p.insert("void", 5, false));
        assertEquals(2, p.size());
        p.setTier(1);
        assertEquals(2500, p.capacity());
        assertEquals(5, p.insert("void", 5, false));
        p.setTier(7);
        assertEquals(5000, p.capacity());
        assertEquals(100, p.take("fire", 100));
        assertEquals(500, p.count("fire"));
        assertEquals(400, p.take("ice", 999)); // never more than the pile
        assertEquals(0, p.count("ice"));
        assertEquals(2, p.size()); // an empty pile goes away
        assertEquals(505, p.total());
    }

    @Test
    void keptPilesAreNeverPickedButCanBeTakenByHand() {
        PocketPiles<String> p = new PocketPiles<>();
        p.insert("fire", 50, false);
        p.insert("ice", 80, true);
        p.insert("void", 20, false);
        assertEquals(70, p.spendable(k -> true));
        Map<String, Long> picks = p.autoPick(k -> true, 60, Map.of());
        assertEquals(Map.of("fire", 50L, "void", 10L), picks); // biggest unkept first, ice skipped
        assertFalse(p.takeAll(Map.of("ice", 1L)));
        assertEquals(1, p.take("ice", 1));
        assertTrue(p.takeAll(picks));
        assertEquals(0, p.count("fire"));
        assertEquals(10, p.count("void"));
    }

    @Test
    void autoPickFillsAroundTheChoicesAlreadyMade() {
        PocketPiles<String> p = new PocketPiles<>();
        p.insert("fire", 142, false);
        p.insert("ice", 88, false);
        p.insert("void", 61, false);
        Map<String, Long> picks = p.autoPick(k -> !k.equals("fire"), 3, Map.of("void", 1L, "fire", 2L));
        assertEquals(Map.of("void", 1L, "ice", 2L), picks); // fire doesn't fit, so its pick is dropped
        assertEquals(Map.of("fire", 2L), p.autoPick(k -> true, 2, Map.of("fire", 2L)));
        // An order goes before size: "void" first here, then the biggest of the rest.
        assertEquals(Map.of("void", 61L, "fire", 9L), p.autoPick(k -> true, 70, Map.of(), (a, b) -> Boolean.compare(!a.equals("void"), !b.equals("void"))));
        assertEquals(291, p.autoPick(k -> true, 1000, Map.of()).values().stream().mapToLong(Long::longValue).sum()); // short when there isn't enough
    }

    @Test
    void keptByDefaultOnlyForNewPiles() {
        PocketPiles<String> p = new PocketPiles<>();
        p.insert("mythic", 1, true);
        assertTrue(p.kept("mythic"));
        p.setKept("mythic", false);
        p.insert("mythic", 1, true);
        assertFalse(p.kept("mythic"));
    }

    private static PocketFacets shard(String aff, Rarity r) {
        return PocketFacets.builder("Relic Shard").rarity(r.ordinal()).add(Facet.AFFINITY, "element:" + aff, cap(aff)).build();
    }

    private static PocketFacets relic(String name, Rarity r, int lv, boolean kept, String payload, String... elements) {
        PocketFacets.Builder b = PocketFacets.builder(name).rarity(r.ordinal()).level(lv).kept(kept)
                .add(Facet.PAYLOAD, payload, cap(payload)).add(Facet.DELIVERY, "bolt", "Bolt");
        for (String e : elements) b.add(Facet.ELEMENT, e, cap(e));
        return b.build();
    }

    private static String cap(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).replace('_', ' ');
    }

    @Test
    void typedGrammar() {
        PocketFacets fireShard = shard("fire", Rarity.COMMON);
        PocketFacets iceShard = shard("ice", Rarity.RARE);
        PocketFacets inferno = relic("Cinder Litany", Rarity.FABLED, 7, true, "flame_imbue", "fire", "lightning");
        PocketFacets plunge = relic("Cold Plunge", Rarity.RARE, 4, false, "cold_plunge", "ice");
        List<PocketFacets> all = List.of(fireShard, iceShard, inferno, plunge);

        assertEquals(List.of(fireShard, inferno), filter("@fire", all));
        assertEquals(List.of(inferno), filter("#flame", all));
        assertEquals(List.of(inferno), filter("#flame_imbue", all));
        assertEquals(List.of(iceShard, inferno, plunge), filter("rare+", all));
        assertEquals(List.of(iceShard, plunge), filter("rare", all));
        assertEquals(List.of(inferno), filter("lv5+", all));
        assertEquals(List.of(inferno), filter("kept", all));
        assertEquals(List.of(iceShard, plunge), filter("@ice !kept", all));
        assertEquals(List.of(plunge), filter("cold", all)); // plain words: the name or any part
        assertEquals(List.of(inferno), filter("litany", all));
        assertEquals(all, filter("  ", all));
        assertEquals(List.of(), filter("+cinders", all));
    }

    @Test
    void chipsMatchExactPartsAndSuggestionsCountPiles() {
        PocketFacets fireShard = shard("fire", Rarity.COMMON);
        PocketFacets fireShard2 = shard("fire", Rarity.RARE);
        PocketFacets inferno = relic("Cinder Litany", Rarity.FABLED, 7, true, "flame_imbue", "fire");
        List<PocketFacets> all = List.of(fireShard, fireShard2, inferno);
        List<PocketQuery.Suggestion> s = PocketQuery.suggest("fire", all, 8);
        assertEquals(2, s.size());
        assertEquals(Facet.AFFINITY, s.get(0).chip().facet());
        assertEquals(2, s.get(0).hits());
        assertEquals(Facet.ELEMENT, s.get(1).chip().facet());
        PocketQuery q = PocketQuery.of(List.of(s.get(1).chip()), "");
        assertFalse(q.matches(fireShard));
        assertTrue(q.matches(inferno));
        assertTrue(PocketQuery.suggest("@fi", all, 8).isEmpty());
        assertEquals(1, PocketQuery.suggest("flame", all, 8).size());
    }

    private static List<PocketFacets> filter(String typed, List<PocketFacets> all) {
        PocketQuery q = PocketQuery.of(List.of(), typed);
        return all.stream().filter(q::matches).toList();
    }
}
