package com.jams.relicforge.core;

import com.jams.relicforge.core.leaf.margin.MarginBook;
import com.jams.relicforge.core.leaf.margin.MarginContent;
import com.jams.relicforge.core.leaf.margin.MarginNode;
import com.jams.relicforge.core.leaf.margin.MarginWeb;
import com.jams.relicforge.core.leaf.margin.Margins;
import com.jams.relicforge.core.stats.Stats;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** New Leaf's Margin: the web's shape and the rules for writing in it. */
class MarginTest {
    private static final MarginWeb WEB = MarginWeb.standard();

    @Test
    void theWebHasEveryPieceOnce() {
        Map<MarginNode.Kind, Integer> count = new EnumMap<>(MarginNode.Kind.class);
        Set<String> keys = new HashSet<>();
        for (MarginNode n : WEB.nodes()) {
            count.merge(n.kind(), 1, Integer::sum);
            assertTrue(keys.add(n.key()), "duplicate key " + n.key());
        }
        assertEquals(7, count.get(MarginNode.Kind.INCIPIT));
        assertEquals(96, count.get(MarginNode.Kind.GLOSS));
        assertEquals(12, count.get(MarginNode.Kind.HAND));
        assertEquals(24, count.get(MarginNode.Kind.RUBRIC));
        assertEquals(24, count.get(MarginNode.Kind.SEAL));
        assertEquals(16, count.get(MarginNode.Kind.WELL)); // ten, and one on each Large Quire
        assertEquals(6, count.get(MarginNode.Kind.BINDING));
        assertEquals(48, count.get(MarginNode.Kind.GRAFT));
        assertEquals(18, count.get(MarginNode.Kind.GRAFT_GLOSS));
        assertTrue(WEB.nodes().size() >= 560 && WEB.nodes().size() <= 640, "size " + WEB.nodes().size());
        for (MarginContent.Gloss g : MarginContent.glosses()) assertNotNull(WEB.node("g." + g.id()), g.id());
        assertEquals(96, new HashSet<>(MarginContent.glosses().stream().map(MarginContent.Gloss::id).toList()).size());
        for (MarginContent.Gloss g : MarginContent.glosses())
            for (String s : g.stats().keySet()) assertTrue(Stats.all().stream().anyMatch(d -> d.id().equals(s)), g.id() + ": " + s);
    }

    @Test
    void everyPlaceIsReachableAndJoinsAreTwoWay() {
        for (MarginNode n : WEB.nodes())
            for (int a : WEB.adjacent(n.index())) assertTrue(WEB.joined(a, n.index()), n.key());
        Set<Integer> seen = new HashSet<>();
        ArrayDeque<Integer> q = new ArrayDeque<>(List.of(WEB.node(MarginWeb.incipit(6)).index()));
        while (!q.isEmpty()) {
            int i = q.poll();
            if (!seen.add(i)) continue;
            for (int a : WEB.adjacent(i)) q.add(a);
        }
        assertEquals(WEB.nodes().size(), seen.size());
        // Rubrics and Seals are ends of roads; a Binding leads on only to its Quire's places.
        for (MarginNode n : WEB.nodes()) {
            if (n.kind().keystone()) assertEquals(1, WEB.adjacent(n.index()).length, n.key());
            if (n.kind() == MarginNode.Kind.BINDING) {
                assertEquals(2, WEB.adjacent(n.index()).length, n.key());
                assertTrue(java.util.Arrays.stream(WEB.adjacent(n.index())).anyMatch(a -> WEB.node(a).kind() == MarginNode.Kind.GRAFT), n.key());
            }
        }
    }

    @Test
    void noTwoPlacesSitOnTopOfEachOther() {
        List<MarginNode> all = WEB.nodes();
        for (int i = 0; i < all.size(); i++)
            for (int j = i + 1; j < all.size(); j++) {
                double d = Math.hypot(all.get(i).x() - all.get(j).x(), all.get(i).y() - all.get(j).y());
                assertTrue(d > 12, all.get(i).key() + " and " + all.get(j).key() + " " + d);
            }
    }

    @Test
    void inkKeystonesAndIncipitsGrowByPage() {
        assertEquals(0, Margins.ink(0));
        assertEquals(20, Margins.ink(1));
        assertEquals(60, Margins.ink(5));
        assertEquals(60, Margins.ink(9));
        assertArrayEquals(new int[] {0, 1, 2, 2, 3, 3}, java.util.stream.IntStream.range(0, 6).map(Margins::keystones).toArray());
        MarginBook b = new MarginBook();
        assertEquals(Margins.Result.CLOSED, Margins.open(b, 0, 0));
        assertEquals(Margins.Result.OK, Margins.open(b, 0, 1));
        assertEquals(Margins.Result.NO_SLOT, Margins.open(b, 1, 1));
        assertEquals(Margins.Result.NO_SLOT, Margins.open(b, Margins.GUTTER, 4));
        assertEquals(Margins.Result.OK, Margins.open(b, 1, 2));
        assertEquals(Margins.Result.OK, Margins.open(b, Margins.GUTTER, 5));
        assertEquals(Margins.Result.ALREADY, Margins.open(b, 0, 5));
    }

    @Test
    void writingMustJoinUpAndInksInByLevel() {
        MarginBook b = new MarginBook();
        assertEquals(Margins.Result.CLOSED, Margins.write(WEB, b, "s.might.spine.2", 0));
        Margins.open(b, 0, 1);
        assertEquals(Margins.Result.NOT_JOINED, Margins.write(WEB, b, "g.iron_palm", 1));
        assertEquals(Margins.Result.OK, Margins.write(WEB, b, "s.might.spine.2", 1));
        assertEquals(Margins.Result.OK, Margins.write(WEB, b, "s.might.c0.road.0", 1));
        assertEquals(Margins.Result.ALREADY, Margins.write(WEB, b, "s.might.c0.road.0", 1));
        assertEquals(2, Margins.inked(b, 60, 1));
        assertEquals(1, Margins.inked(b, 1, 1));
        assertEquals(List.of("s.might.spine.2"), Margins.lit(b, 1, 1));
        // Ink runs out at 20 on page I.
        List<String> road = Margins.road(WEB, b, "r.plain_strokes");
        assertNotNull(road);
        for (String k : road) assertEquals(Margins.Result.OK, Margins.write(WEB, b, k, 1));
        while (b.plan().size() < 20) {
            String next = WEB.nodes().stream().filter(n -> n.kind() == MarginNode.Kind.STROKE && !b.planned(n.key())
                    && Margins.check(WEB, b, n.key(), 1) == Margins.Result.OK).findFirst().orElseThrow().key();
            Margins.write(WEB, b, next, 1);
        }
        String another = WEB.nodes().stream().filter(n -> n.kind() == MarginNode.Kind.STROKE && !b.planned(n.key())).findFirst().orElseThrow().key();
        assertEquals(Margins.Result.NO_INK, Margins.check(WEB, b, another, 1));
        assertEquals(30, Margins.ink(2));
    }

    @Test
    void inkNoLevelHasLitYetRubsOutFree() {
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 1);
        Margins.write(WEB, b, "s.might.spine.2", 1);
        Margins.write(WEB, b, "s.might.c0.road.0", 1);
        assertFalse(Margins.rubsOut(b, "s.might.spine.2", 5, 1), "lit at level 5");
        assertFalse(Margins.rubsOut(b, "s.might.c0.road.0", 5, 1));
        assertTrue(Margins.rubsOut(b, "s.might.c0.road.0", 1, 1), "written but a level short of lit");
        assertFalse(Margins.rubsOut(b, "s.might.spine.2", 1, 1));
    }

    @Test
    void keystonesAreCappedByPage() {
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 2);
        for (String k : Margins.road(WEB, b, "r.plain_strokes")) assertEquals(Margins.Result.OK, Margins.write(WEB, b, k, 2));
        for (String k : Margins.road(WEB, b, "r.unflinching")) assertEquals(Margins.Result.OK, Margins.write(WEB, b, k, 2));
        List<String> third = Margins.road(WEB, b, "x.spellblade_pommel");
        for (String k : third.subList(0, third.size() - 1)) assertEquals(Margins.Result.OK, Margins.write(WEB, b, k, 2));
        assertEquals(Margins.Result.KEYSTONES, Margins.write(WEB, b, "x.spellblade_pommel", 2));
        assertEquals(Margins.Result.OK, Margins.write(WEB, b, "x.spellblade_pommel", 4));
        assertEquals(Set.of("plain_strokes", "unflinching", "spellblade_pommel"), Margins.keystonesLit(WEB, b.plan()));
    }

    @Test
    void erasingKeepsTheRestJoined() {
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 5);
        List<String> road = Margins.road(WEB, b, "g.iron_palm");
        for (String k : road) Margins.write(WEB, b, k, 5);
        assertEquals(Margins.Result.CUTS_OFF, Margins.erase(WEB, b, road.get(0)));
        assertEquals(Margins.Result.OK, Margins.erase(WEB, b, "g.iron_palm"));
        assertEquals(Margins.Result.NOT_WRITTEN, Margins.erase(WEB, b, "g.iron_palm"));
        // A loop can be erased on one side and the order mends itself.
        Margins.write(WEB, b, "g.iron_palm", 5);
        for (String k : Margins.road(WEB, b, "g.thunder_step")) Margins.write(WEB, b, k, 5);
        assertEquals(Margins.Result.OK, Margins.erase(WEB, b, "g.iron_palm"));
        assertTrue(b.planned("g.thunder_step"));
        // Free at level 1 and once a day at a board.
        assertTrue(Margins.freeErase(b, 1, 3, false));
        assertFalse(Margins.freeErase(b, 30, 3, false));
        assertTrue(Margins.freeErase(b, 30, 3, true));
        Margins.spendFreeErase(b, 3);
        assertFalse(Margins.freeErase(b, 30, 3, true));
        assertTrue(Margins.freeErase(b, 30, 4, true));
    }

    @Test
    void roadsNeverRunThroughRubricsOrSeals() {
        MarginBook b = new MarginBook();
        Margins.open(b, 6, 5);
        List<String> road = Margins.road(WEB, b, "g.night_watch");
        assertNotNull(road);
        for (String k : road.subList(0, road.size() - 1)) assertFalse(WEB.node(k).kind().keystone(), k);
        assertNull(Margins.road(WEB, new MarginBook(), "g.night_watch"));
    }

    @Test
    void steadyStatsAddStrokesGlossesAndHands() {
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 5);
        for (String k : Margins.road(WEB, b, "h.might.0")) Margins.write(WEB, b, k, 5);
        assertTrue(b.planned("h.might.0"));
        Map<String, Double> before = Margins.steadyStats(WEB, b, b.plan());
        Margins.choose(WEB, b, "h.might.0", 0);
        Map<String, Double> after = Margins.steadyStats(WEB, b, b.plan());
        assertEquals(before.getOrDefault(Stats.MELEE_DAMAGE, 0.0) + 0.10, after.get(Stats.MELEE_DAMAGE), 1e-9);
        // A Gloss that holds only sometimes isn't steady, but is listed for the server to check.
        assertTrue(Margins.conditional(WEB, b.plan()).stream().noneMatch(g -> g.id().equals("iron_palm")));
        // Erasing a Hand forgets its choice.
        Margins.erase(WEB, b, "h.might.0");
        assertEquals(-1, b.hand("h.might.0"));
    }

    @Test
    void aSavedBookComesBackJoinedUp() {
        MarginBook b = new MarginBook();
        Margins.open(b, 3, 1);
        for (String k : Margins.road(WEB, b, "g.kindling")) Margins.write(WEB, b, k, 1);
        MarginBook back = new MarginBook();
        List<String> shuffled = new java.util.ArrayList<>(b.plan());
        java.util.Collections.reverse(shuffled);
        shuffled.add("s.gone.forever");
        back.restore(b.incipits(), shuffled, Map.of(), Map.of(), 7);
        assertEquals(new HashSet<>(b.plan()), new HashSet<>(back.plan()));
        assertEquals(Margins.joinedOrder(WEB, back, back.plan()), back.plan());
        assertEquals(7, back.freeEraseDay());
    }

    @Test
    void sometimesGlossesGiveOnlyWhileTheyHold() {
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 5);
        for (String k : Margins.road(WEB, b, "g.thunder_step")) Margins.write(WEB, b, k, 5);
        for (String k : Margins.road(WEB, b, "g.quench")) Margins.write(WEB, b, k, 5);
        List<MarginContent.Gloss> lit = Margins.conditional(WEB, b.plan());
        assertTrue(Margins.watched(lit).contains(MarginContent.Cond.SPRINTING));
        assertTrue(Margins.whenStats(lit, Set.of(), Set.of()).isEmpty());
        Map<String, Double> sprinting = Margins.whenStats(lit, Set.of(MarginContent.Cond.SPRINTING), Set.of());
        assertEquals(0.15, sprinting.get(Stats.MELEE_DAMAGE), 1e-9);
        // Quench's own stats are steady (it is always on); only its proc is extra, and it isn't counted twice here.
        assertEquals(0.05, sprinting.get(Stats.PHYSICAL_POWER), 1e-9);
        assertEquals(0.03, Margins.proc(lit, MarginContent.Proc.KILL_HEAL), 1e-9);
        assertEquals(0, Margins.proc(lit, MarginContent.Proc.KILL_MANA), 1e-9);
    }

    @Test
    void crewGlossesAreSharedOnceEach() {
        MarginBook b = new MarginBook();
        Margins.open(b, 4, 5);
        for (String k : Margins.road(WEB, b, "g.shared_breath")) Margins.write(WEB, b, k, 5);
        Set<String> mine = Margins.crewGlosses(WEB, b.plan());
        assertEquals(Set.of("shared_breath"), mine);
        // Not in the steady stats (it rides with whoever stands near) ...
        assertNull(Margins.steadyStats(WEB, b, b.plan()).get(Stats.STAMINA_REGEN));
        // ... and two crewmates holding it give it once.
        Map<String, Double> got = Margins.whenStats(List.of(), Set.of(), new HashSet<>(List.of("shared_breath", "shared_breath")));
        assertEquals(0.10, got.get(Stats.STAMINA_REGEN), 1e-9);
        Map<String, Double> two = Margins.whenStats(List.of(), Set.of(), Set.of("shared_breath", "warm_presence"));
        assertEquals(0.3, two.get(Stats.HEALTH_REGEN), 1e-9);
    }

    @Test
    void theBlankPageDoublesStrokesAndSilencesGlosses() {
        MarginBook b = new MarginBook();
        Margins.open(b, 4, 5);
        List<String> road = Margins.road(WEB, b, "x.blank_page");
        assertNotNull(road);
        for (String k : road) Margins.write(WEB, b, k, 5);
        for (String k : Margins.road(WEB, b, "g.wellspring")) Margins.write(WEB, b, k, 5);
        List<String> without = new java.util.ArrayList<>(b.plan());
        without.remove("x.blank_page");
        Map<String, Double> plain = Margins.steadyStats(WEB, b, without);
        Map<String, Double> blank = Margins.steadyStats(WEB, b, b.plan());
        assertTrue(plain.get(Stats.MANA_REGEN) > 0.3 - 1e-9, "Wellspring counts without the Blank Page");
        assertTrue(Margins.conditional(WEB, b.plan()).isEmpty());
        double strokes = plain.get(Stats.MANA_REGEN) - 0.30;
        assertEquals(strokes * 2, blank.getOrDefault(Stats.MANA_REGEN, 0.0), 1e-9);
    }
}
