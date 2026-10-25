package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import com.jams.relicforge.core.facsimile.FacsimileKit.Fight;
import com.jams.relicforge.core.facsimile.FacsimileKit.Move;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Fighting parts: which moves a body gets, which it goes for, and its brood. */
class KitTest {
    private static BodyStats stats(BodyPool pool, BodyGenome g) {
        return BodyStats.of(pool, g, BodyAssembly.assemble(pool, g));
    }

    private static BodyGenome body(String head, String armL, String armR, List<BodyGenome.Growth> growths) {
        return new BodyGenome(3, "upright", "slender", 1, head, armL, armR, "human", "human", growths, "waxy", "offbeat",
                List.of("stare"), 1.0, 0xFFFFFF);
    }

    @Test
    void partsGiveTheirMoves() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        // rf557: a body whose parts give no move rakes with its arms (or grabs, or slams: BodyStats.fallback)
        assertEquals(EnumSet.of(Move.BLADE), stats(pool, body("blank", "gaunt", "gaunt", List.of())).moves());
        assertEquals(EnumSet.of(Move.GRAB), stats(pool, body("blank", "many_fingers", "gaunt", List.of())).moves());
        assertEquals(EnumSet.of(Move.SLAM), stats(pool, body("blank", "swollen", "swollen", List.of())).moves());
        // a sea move on a body that can't swim goes (and leaves it the fallback)
        assertEquals(EnumSet.of(Move.DEVOUR), stats(pool, body("gulper", "gaunt", "gaunt", List.of())).moves());
        assertEquals(EnumSet.of(Move.BLADE), stats(pool, body("blank", "blade", "gaunt", List.of())).moves());
        assertEquals(EnumSet.of(Move.GRAB, Move.LUNGE), stats(pool, body("lamprey", "grasping", "grasping", List.of())).moves());
        assertEquals(EnumSet.of(Move.LUNGE), stats(pool, body("long_neck", "gaunt", "gaunt", List.of())).moves());
        BodyStats sacs = stats(pool, body("blank", "gaunt", "gaunt",
                List.of(new BodyGenome.Growth("brood_sac", 0, "back"), new BodyGenome.Growth("spit_gland", 0, "chest"))));
        assertEquals(EnumSet.of(Move.BROOD, Move.SPIT), sacs.moves());
    }

    /** rf557 (audit P11 B): 45% of land bodies used to roll no move; now none do, and none keeps a sea move it can't swim to use. */
    @Test
    void everyLandBodyHasAMoveItCanMake() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int empty = 0, n = 4000;
        for (long seed = 0; seed < n; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed);
            BodyStats s = stats(pool, g);
            Set<Move> land = EnumSet.copyOf(s.moves().isEmpty() ? EnumSet.noneOf(Move.class) : s.moves());
            boolean swims = com.jams.relicforge.core.facsimile.BodyTraits.of(pool, g).aquatic();
            if (!swims) assertTrue(java.util.Collections.disjoint(land, BodyStats.SEA_ONLY), "a sea move on a body that can't swim: " + land);
            land.removeAll(BodyStats.SEA_ONLY);
            if (land.isEmpty()) empty++;
        }
        assertTrue(empty <= n * 0.05, "at most 5% of land bodies without a land move: " + empty + "/" + n);
    }

    @Test
    void itPicksOnlyMovesThatFitTheFight() {
        // The moves parts give (a mutant's own are tested in MutantTest).
        Set<Move> all = EnumSet.allOf(Move.class);
        all.removeAll(FacsimileKit.BOSS);
        Map<Move, Integer> none = new EnumMap<>(Move.class);
        for (int i = 0; i < 200; i++) {
            double roll = i / 200.0;
            Move close = FacsimileKit.choose(all, new Fight(1.5, true, 3, false), none, roll).orElseThrow();
            assertTrue(close == Move.BLADE || close == Move.GRAB || close == Move.DEVOUR || close == Move.THRASH, "close in: " + close);
            Move far = FacsimileKit.choose(all, new Fight(12, true, 3, false), none, roll).orElseThrow();
            assertTrue(far == Move.SPIT || far == Move.SWOOP || far == Move.TETHER, "far off, with a full brood: " + far);
            Move mid = FacsimileKit.choose(all, new Fight(5, true, 3, false), none, roll).orElseThrow();
            assertTrue(mid == Move.LUNGE || mid == Move.SPIT || mid == Move.SWOOP || mid == Move.TETHER, "a few blocks off: " + mid);
            Move beyond = FacsimileKit.choose(all, new Fight(15, true, 3, false), none, roll).orElseThrow();
            assertEquals(Move.SPIT, beyond, "past a swoop or a cord's reach");
            // Dragging under only happens in the water.
            Move wet = FacsimileKit.choose(all, new Fight(1.5, true, 3, false, true), none, roll).orElseThrow();
            assertTrue(wet == Move.BLADE || wet == Move.GRAB || wet == Move.DEVOUR || wet == Move.DROWN || wet == Move.THRASH, "close in, in the water: " + wet);
        }
        assertTrue(FacsimileKit.choose(EnumSet.of(Move.DROWN), new Fight(1.5, true, 0, false), none, 0.5).isEmpty());
        assertEquals(Move.DROWN, FacsimileKit.choose(EnumSet.of(Move.DROWN), new Fight(1.5, true, 0, false, true), none, 0.5).orElseThrow());
        assertTrue(FacsimileKit.choose(EnumSet.of(Move.DROWN), new Fight(1.5, true, 0, true, true), none, 0.5).isEmpty(), "one hold at a time");
        // The synced move byte keeps four bits for it.
        assertTrue(Move.values().length <= 15);
        // Out of sight: only the brood (which needs none).
        assertEquals(Move.BROOD, FacsimileKit.choose(all, new Fight(10, false, 0, false), none, 0.3).orElseThrow());
        assertTrue(FacsimileKit.choose(all, new Fight(10, false, FacsimileKit.MAX_MINIONS, false), none, 0.3).isEmpty());
        // Not twice on a held victim, nor on cooldown.
        Map<Move, Integer> bladeCooling = new EnumMap<>(Move.class);
        bladeCooling.put(Move.BLADE, 10);
        for (int i = 0; i < 50; i++) {
            assertTrue(FacsimileKit.choose(EnumSet.of(Move.BLADE, Move.GRAB), new Fight(1.5, true, 0, true), bladeCooling, i / 50.0).isEmpty());
        }
    }

    @Test
    void spittingIsLikelierTheFurtherOffYouAre() {
        Set<Move> kit = EnumSet.of(Move.SPIT, Move.LUNGE);
        Map<Move, Integer> none = new EnumMap<>(Move.class);
        int nearSpits = 0, farSpits = 0;
        for (int i = 0; i < 1000; i++) {
            if (FacsimileKit.choose(kit, new Fight(5, true, 0, false), none, i / 1000.0).orElseThrow() == Move.SPIT) nearSpits++;
            if (FacsimileKit.choose(kit, new Fight(7.4, true, 0, false), none, i / 1000.0).orElseThrow() == Move.SPIT) farSpits++;
        }
        assertTrue(farSpits > nearSpits, nearSpits + " vs " + farSpits);
    }

    @Test
    void everyFightingPartTurnsUpAndBroodSpawnAreSmallFrailAndNeverBreed() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<Move> seen = new HashSet<>();
        for (long seed = 0; seed < 600; seed++) {
            seen.addAll(stats(pool, BodyGenerator.generate(pool, seed)).moves());
            seen.addAll(stats(pool, BodyGenerator.sea(pool, seed, 99)).moves());   // the sea's own (ram, thrash)
        }
        Set<Move> fromParts = EnumSet.allOf(Move.class);
        fromParts.removeAll(FacsimileKit.BOSS);
        fromParts.add(Move.SLAM);   // rf122: a hammerfist slams too
        assertEquals(fromParts, seen, "every move rolls on some body, and no body rolls a mutant's own but the hammerfist's slam");
        for (long seed = 0; seed < 300; seed++) {
            BodyGenome m = BodyGenerator.minion(pool, seed);
            assertTrue(m.scale() >= 0.45 && m.scale() <= 0.55, "small: " + m.scale());
            assertTrue(m.quirks().isEmpty(), "no quirks");
            assertTrue(m.growths().size() <= 1);
            assertTrue(m.growths().stream().noneMatch(g -> g.part().equals("brood_sac")), "a spawn never births more");
            BodyStats s = stats(pool, m);
            assertFalse(s.moves().contains(Move.BROOD));
            assertTrue(s.health() <= 30, "frail (the entity caps a spawn lower still): " + s.health());
        }
    }

    @Test
    void aFacsimileIsAMiniBoss() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        double health = 0, attack = 0;
        int n = 0;
        for (long seed = 0; seed < 200; seed++, n++) {
            BodyStats s = stats(pool, BodyGenerator.generate(pool, seed));
            health += s.health();
            attack += s.attack();
        }
        assertTrue(health / n >= 40 && health / n <= 70, "about a vindicator's health or more: " + health / n);
        assertTrue(attack / n >= 6, "hits hard: " + attack / n);
    }
}
