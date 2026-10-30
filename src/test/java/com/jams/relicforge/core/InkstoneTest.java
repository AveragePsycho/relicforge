package com.jams.relicforge.core;

import com.jams.relicforge.core.leaf.margin.Inkstone;
import com.jams.relicforge.core.leaf.margin.MarginBook;
import com.jams.relicforge.core.leaf.margin.MarginNode;
import com.jams.relicforge.core.leaf.margin.MarginWeb;
import com.jams.relicforge.core.leaf.margin.Margins;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.stats.Stats;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** New Leaf step 6: Inkstones set in the Margin's Wells. */
class InkstoneTest {
    private static final MarginWeb WEB = MarginWeb.standard();

    /** A book with Might open and the road to Might's Well written, in ink. */
    private static MarginBook toWell() {
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 5);
        for (String k : Margins.road(WEB, b, "w.might")) assertEquals(Margins.Result.OK, Margins.write(WEB, b, k, 5));
        return b;
    }

    @Test
    void stonesRollByRankAndSurviveSaving() {
        for (Rarity r : Rarity.values()) {
            Inkstone st = Inkstone.plain(r, new SeededRandom(r.ordinal()));
            assertEquals(new int[] {1, 1, 2, 2, 3}[r.ordinal()], st.mods().size(), r.id());
            assertEquals(st, Inkstone.decode(st.encode()));
        }
        Inkstone named = new Inkstone(Rarity.FABLED, "way_around", "one_well", Map.of());
        assertEquals(named, Inkstone.decode(named.encode()));
        assertNull(Inkstone.decode("garbage"));
        assertNull(Inkstone.decode("rare|not_a_stone||"));
        SeededRandom rng = new SeededRandom(3);
        for (int i = 0; i < 200; i++) {
            Inkstone st = Inkstone.roll(Rarity.COMMON, 1, List.of("clot"), List.of("one_well"), rng);
            assertTrue(st.plain(), "never named below Rare");
        }
    }

    @Test
    void aStoneGivesOnlyWhileItsWellIsLit() {
        MarginBook b = toWell();
        Inkstone st = new Inkstone(Rarity.RARE, "", "", Map.of(Stats.ARMOR, 3.0));
        assertEquals(Margins.Result.NOT_WRITTEN, Margins.socket(WEB, new MarginBook(), "w.might", st));
        assertEquals(Margins.Result.UNKNOWN, Margins.socket(WEB, b, "s.might.spine.0", st));
        assertEquals(Margins.Result.OK, Margins.socket(WEB, b, "w.might", st));
        double with = Margins.steadyStats(WEB, b, b.plan()).getOrDefault(Stats.ARMOR, 0.0);
        double unlit = Margins.steadyStats(WEB, b, b.plan().subList(0, b.plan().size() - 1)).getOrDefault(Stats.ARMOR, 0.0);
        assertEquals(3.0, with - unlit, 1e-9);
        assertEquals(st, Margins.stone(b, "w.might"));
    }

    @Test
    void erasingAWellLeavesItsStoneToBeHandedBack() {
        MarginBook b = toWell();
        Inkstone st = new Inkstone(Rarity.RARE, "", "", Map.of(Stats.ARMOR, 3.0));
        Margins.socket(WEB, b, "w.might", st);
        assertTrue(Margins.orphans(WEB, b).isEmpty());
        assertEquals(Margins.Result.OK, Margins.erase(WEB, b, "w.might"));
        assertEquals(List.of(st), Margins.orphans(WEB, b));
        assertTrue(b.sockets().isEmpty());
    }

    @Test
    void aStrayThreadLetsNearPlacesBeWrittenWithNoRoad() {
        MarginBook b = toWell();
        MarginNode well = WEB.node("w.might");
        MarginNode near = WEB.nodes().stream().filter(n -> n.kind() == MarginNode.Kind.STROKE && Margins.within(well, n)
                && Margins.check(WEB, b, n.key(), 5) == Margins.Result.NOT_JOINED).findFirst().orElseThrow();
        Margins.socket(WEB, b, "w.might", new Inkstone(Rarity.RARE, "stray_thread", "", Map.of()));
        assertEquals(Margins.Result.OK, Margins.write(WEB, b, near.key(), 5));
        // Taken out, the thread's place is cut off and goes.
        Margins.socket(WEB, b, "w.might", null);
        assertFalse(b.planned(near.key()));
    }

    @Test
    void aBlotAndSpilledInkChangeWhatStrokesNearThemGive() {
        MarginBook b = toWell();
        List<String> lit = b.plan();
        Map<String, Double> plain = Margins.steadyStats(WEB, b, lit);
        Margins.socket(WEB, b, "w.might", new Inkstone(Rarity.RARE, "spilled_ink", "", Map.of()));
        Map<String, Double> spilled = Margins.steadyStats(WEB, b, lit);
        Margins.socket(WEB, b, "w.might", new Inkstone(Rarity.RARE, "blot", "", Map.of()));
        Map<String, Double> blotted = Margins.steadyStats(WEB, b, lit);
        double p = plain.values().stream().mapToDouble(Double::doubleValue).sum();
        assertTrue(spilled.values().stream().mapToDouble(Double::doubleValue).sum() > p);
        assertTrue(blotted.values().stream().mapToDouble(Double::doubleValue).sum() < p);
    }

    @Test
    void lookingGlassInkCopiesTheBestPlainStoneLit() {
        MarginBook b = toWell();
        for (String k : Margins.road(WEB, b, "w.hub0")) Margins.write(WEB, b, k, 5);
        Margins.socket(WEB, b, "w.hub0", new Inkstone(Rarity.MYTHIC, "", "", Map.of(Stats.ARMOR, 4.0)));
        Margins.socket(WEB, b, "w.might", new Inkstone(Rarity.RARE, "looking_glass_ink", "", Map.of()));
        assertEquals(8.0, Margins.steadyStats(WEB, b, b.plan()).get(Stats.ARMOR) - armourWithout(b), 1e-9);
    }

    private static double armourWithout(MarginBook b) {
        MarginBook c = new MarginBook();
        c.copyFrom(b);
        c.socket("w.hub0", null);
        c.socket("w.might", null);
        return Margins.steadyStats(WEB, c, c.plan()).getOrDefault(Stats.ARMOR, 0.0);
    }

    @Test
    void watchingInkHoldsNearACrewmate() {
        MarginBook b = toWell();
        Margins.socket(WEB, b, "w.might", new Inkstone(Rarity.RARE, "watching_ink", "", Map.of(Stats.ARMOR, 2.0)));
        assertTrue(Margins.conditional(WEB, b, b.plan()).stream().anyMatch(g -> g.id().equals("watching_ink")));
        assertEquals(Margins.forbidden(WEB, b, b.plan()), "");
        Margins.socket(WEB, b, "w.might", new Inkstone(Rarity.RARE, "forbidden_margin", "clot", Map.of()));
        assertEquals("clot", Margins.forbidden(WEB, b, b.plan()));
    }
}
