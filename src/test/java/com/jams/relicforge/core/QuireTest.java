package com.jams.relicforge.core;

import com.jams.relicforge.core.leaf.margin.Inkstone;
import com.jams.relicforge.core.leaf.margin.MarginBook;
import com.jams.relicforge.core.leaf.margin.MarginContent;
import com.jams.relicforge.core.leaf.margin.MarginWeb;
import com.jams.relicforge.core.leaf.margin.Margins;
import com.jams.relicforge.core.leaf.margin.Quire;
import com.jams.relicforge.core.leaf.margin.QuireContent;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.stats.Stats;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** New Leaf step 6c: Quires stitched in the Margin's Bindings graft places on beyond them. */
class QuireTest {
    private static final MarginWeb WEB = MarginWeb.standard();

    /** A book with Might open and the road to Might's Binding written, in ink. */
    private static MarginBook toBinding() {
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 5);
        for (String k : Margins.road(WEB, b, "b.might")) assertEquals(Margins.Result.OK, Margins.write(WEB, b, k, 5));
        return b;
    }

    private static Quire quire(int size) {
        return new Quire(Rarity.RARE, size, "storm", List.of("thunderhead", "static_skin", "weathervane").subList(0, size));
    }

    @Test
    void notablesAreFamiliesOfFifteenWithTheirOwnNamesAndRealStats() throws Exception {
        assertEquals(10, QuireContent.FAMILIES.size());
        Set<String> ids = new HashSet<>();
        for (MarginContent.Gloss g : MarginContent.glosses()) ids.add(g.id());
        JsonObject lang;
        try (var in = QuireTest.class.getResourceAsStream("/assets/relicforge/lang/en_us.json")) {
            lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        int n = 0;
        for (String f : QuireContent.FAMILIES) {
            assertEquals(15, QuireContent.NOTABLES.get(f).size(), f);
            assertFalse(QuireContent.STROKE.get(f).isEmpty(), f);
            assertTrue(lang.has("quire.relicforge.family." + f), f);
            for (MarginContent.Gloss g : QuireContent.NOTABLES.get(f)) {
                assertTrue(ids.add(g.id()), "notable id used twice: " + g.id());
                assertTrue(lang.has("quire.relicforge.notable." + g.id()), g.id());
                for (String s : g.stats().keySet()) assertTrue(Stats.all().stream().anyMatch(d -> d.id().equals(s)), g.id() + ": " + s);
                n++;
            }
        }
        assertEquals(150, n);
        for (String k : List.of("item.relicforge.quire", "quire.relicforge.size.small", "quire.relicforge.size.large", "quire.relicforge.line",
                "quire.relicforge.stroke_line", "quire.relicforge.how", "margin.relicforge.kind.graft", "margin.relicforge.kind.graft_gloss",
                "margin.relicforge.binding.take_out", "margin.relicforge.binding.none", "margin.relicforge.binding.at_board"))
            assertTrue(lang.has(k), k);
    }

    @Test
    void quiresRollAndSurviveSaving() {
        SeededRandom rng = new SeededRandom(9);
        Set<Integer> sizes = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            Quire q = Quire.roll(i % 3, rng);
            sizes.add(q.size());
            assertEquals(q.size(), q.notables().size());
            assertEquals(q.size(), new HashSet<>(q.notables()).size(), "no notable twice");
            for (String id : q.notables()) assertTrue(QuireContent.NOTABLES.get(q.family()).contains(QuireContent.notable(id)));
            assertEquals(q, Quire.decode(q.encode()));
            assertNull(Inkstone.decode(q.encode()), "a Quire is not a stone");
        }
        assertEquals(Set.of(1, 2, 3), sizes);
        assertNull(Quire.decode("quire|rare|4|storm|"));
        assertNull(Quire.decode("quire|rare|1|nowhere|"));
        assertNull(Quire.decode("rare|||"));
    }

    @Test
    void graftedPlacesAreThereOnlyWithAQuireBigEnough() {
        MarginBook b = toBinding();
        assertEquals(Margins.Result.UNKNOWN, Margins.check(WEB, b, "q.might.0", 5), "no Quire: nothing beyond the Binding");
        assertNull(Margins.road(WEB, b, "q.might.n0"));
        assertEquals(Margins.Result.NOT_WRITTEN, Margins.stitch(WEB, new MarginBook(), "b.might", quire(1)));
        assertEquals(Margins.Result.UNKNOWN, Margins.stitch(WEB, b, "w.might", quire(1)));
        assertEquals(Margins.Result.OK, Margins.stitch(WEB, b, "b.might", quire(1)));
        assertEquals(List.of("q.might.0", "q.might.1", "q.might.2", "q.might.n0"), Margins.road(WEB, b, "q.might.n0"));
        assertNull(Margins.road(WEB, b, "q.might.n1"), "a Small Quire has no left branch");
        assertNull(Margins.road(WEB, b, "w.q.might"), "nor a Well");
        Margins.stitch(WEB, b, "b.might", quire(3));
        assertNotNull(Margins.road(WEB, b, "q.might.n1"));
        assertNotNull(Margins.road(WEB, b, "w.q.might"));
    }

    @Test
    void graftsGiveTheFamilyStatsAndTheNotables() {
        MarginBook b = toBinding();
        Margins.stitch(WEB, b, "b.might", quire(1));
        Map<String, Double> before = Margins.steadyStats(WEB, b, b.plan());
        for (String k : Margins.road(WEB, b, "q.might.n0")) assertEquals(Margins.Result.OK, Margins.write(WEB, b, k, 5));
        Map<String, Double> after = Margins.steadyStats(WEB, b, b.plan());
        double per = QuireContent.STROKE.get("storm").get(Stats.ELEMENT_POWER) * 1.6; // Rare
        double was = before.getOrDefault(Stats.ELEMENT_POWER, 0.0), now = after.getOrDefault(Stats.ELEMENT_POWER, 0.0);
        // Three grafted Strokes; Thunderhead waits on rain, so it is in the conditional list instead.
        assertEquals(3 * per, now - was, 1e-9);
        assertTrue(Margins.conditional(WEB, b, b.plan()).stream().anyMatch(g -> g.id().equals("thunderhead")));
        assertTrue(Margins.conditional(WEB, b.plan()).stream().noneMatch(g -> g.id().equals("thunderhead")), "without the book there's no Quire");
    }

    @Test
    void aNewQuireRubsOutTheOldOnesPlacesAndHandsBackItsStone() {
        MarginBook b = toBinding();
        Margins.stitch(WEB, b, "b.might", quire(3));
        for (String k : Margins.road(WEB, b, "w.q.might")) assertEquals(Margins.Result.OK, Margins.write(WEB, b, k, 5));
        Inkstone st = new Inkstone(Rarity.RARE, "", "", Map.of(Stats.ARMOR, 2.0));
        assertEquals(Margins.Result.OK, Margins.socket(WEB, b, "w.q.might", st));
        assertEquals(Margins.Result.CUTS_OFF, Margins.erase(WEB, b, "b.might"), "the grafts hang from the Binding");
        int size = b.plan().size();
        Margins.stitch(WEB, b, "b.might", quire(1));
        assertTrue(b.plan().size() < size);
        assertTrue(b.plan().stream().noneMatch(k -> MarginWeb.graftNeed(k) > 0), "every grafted place goes");
        assertEquals(List.of(st), Margins.orphans(WEB, b));
        assertTrue(Margins.orphanQuires(WEB, b).isEmpty(), "the Binding is still written");
        assertEquals(Margins.Result.OK, Margins.erase(WEB, b, "b.might"));
        assertEquals(List.of(quire(1)), Margins.orphanQuires(WEB, b));
        assertTrue(b.sockets().isEmpty());
    }

    @Test
    void theMarginsDeedsFollowWhatIsLit() {
        MarginBook b = toBinding();
        assertEquals(Set.of(), Margins.deeds(WEB, b, List.of()), "nothing lit, nothing earned");
        Margins.socket(WEB, b, "w.might", new Inkstone(Rarity.RARE, "blot", "", Map.of()));
        Margins.stitch(WEB, b, "b.might", quire(3));
        Set<String> d = Margins.deeds(WEB, b, b.plan());
        assertTrue(d.containsAll(Set.of("relics/margin_ink", "relics/inkstone", "relics/named_inkstone", "relics/quire")), d.toString());
        assertFalse(d.contains("relics/large_quire"));
        for (String n : List.of("q.might.n0", "q.might.n1", "q.might.n2"))
            for (String k : Margins.road(WEB, b, n)) assertEquals(Margins.Result.OK, Margins.write(WEB, b, k, 5));
        assertTrue(Margins.deeds(WEB, b, b.plan()).contains("relics/large_quire"));
        assertFalse(Margins.deeds(WEB, b, b.plan().subList(0, b.plan().size() - 1)).contains("relics/large_quire"), "the last one still dark");
    }
}
