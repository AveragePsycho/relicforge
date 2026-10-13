package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyLimbs;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import com.jams.relicforge.core.facsimile.FacsimileKit.Fight;
import com.jams.relicforge.core.facsimile.FacsimileKit.Move;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.facsimile.Reach;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Mutant Facsimile: a boss body, boss numbers, its own moves, and mutations that change the fight. */
class MutantTest {

    static BodyStats stats(BodyPool pool, BodyGenome g) {
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
        return Mutant.stats(BodyStats.of(pool, g, a), g, a);
    }

    @Test
    void aMutantIsABigToughBossBuiltFromTheSameParts() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Map<String, Integer> plans = new HashMap<>();
        double minH = Double.MAX_VALUE, maxH = 0;
        for (long seed = 0; seed < 300; seed++) {
            BodyGenome g = Mutant.body(pool, seed * 7_919 + 1);
            assertTrue(Mutant.PLANS.contains(g.plan()), "no long low bodies: " + g.plan());
            assertTrue(g.scale() >= Mutant.SCALE_MIN && g.scale() <= Mutant.SCALE_MAX);
            for (String q : g.quirks()) assertTrue(Mutant.QUIRKS.contains(q), "never freezes: " + q);
            assertFalse(g.growths().isEmpty(), "always grown something");
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            BodyStats ordinary = BodyStats.of(pool, g, a), s = Mutant.stats(ordinary, g, a);
            assertTrue(s.health() >= 240 && s.health() <= Mutant.MAX_HEALTH, "boss health: " + s.health());
            assertTrue(s.attack() > ordinary.attack() * 1.5, "hits much harder");
            assertTrue(s.armor() >= ordinary.armor() + 6);
            assertTrue(s.width() <= Mutant.MAX_WIDTH && s.height() <= Mutant.MAX_HEIGHT);
            assertTrue(s.height() > 2.5, "towers: " + s.height() + " " + g.plan());
            assertTrue(s.moves().containsAll(FacsimileKit.BOSS), "has its own moves");
            plans.merge(g.plan(), 1, Integer::sum);
            minH = Math.min(minH, s.height());
            maxH = Math.max(maxH, s.height());
        }
        assertEquals(Mutant.PLANS.size(), plans.size(), "every allowed plan comes up: " + plans);
        System.out.printf("  mutant height %.1f to %.1f blocks; plans %s%n", minH, maxH, plans);
    }

    @Test
    void stagesFallAtTwoThirdsAndOneThird() {
        assertEquals(0, Mutant.stageFor(300, 300));
        assertEquals(0, Mutant.stageFor(201, 300));
        assertEquals(1, Mutant.stageFor(199, 300));
        assertEquals(1, Mutant.stageFor(101, 300));
        assertEquals(2, Mutant.stageFor(99, 300));
        assertEquals(2, Mutant.stageFor(0.5, 300));
        assertEquals(Rarity.FABLED, Mutant.awakened(1));
        assertNull(Mutant.awakened(0));
        assertNull(Mutant.awakened(2));
        for (Rarity r : Mutant.START_RELICS) assertFalse(r.atLeast(Rarity.FABLED));
    }

    @Test
    void mutationsGrowSomethingNewAndUsuallyAMove() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int gained = 0, n = 0;
        for (long seed = 0; seed < 300; seed++) {
            BodyGenome g = Mutant.body(pool, seed * 104_729 + 3);
            BodyGenome once = Mutant.mutate(pool, g, seed, 1), twice = Mutant.mutate(pool, once, seed, 2);
            assertEquals(once.toJson(), Mutant.mutate(pool, g, seed, 1).toJson(), "same seed, same mutation");
            assertNotEquals(g.toJson(), once.toJson(), "the first mutation changes it: " + g.toJson());
            for (BodyGenome b : new BodyGenome[]{once, twice}) {
                BodyAssembly.Assembled a = BodyAssembly.assemble(pool, b);
                assertEquals(0.0, a.min()[1], 1e-6, "still stands on the ground");
                assertEquals(g.scale(), b.scale(), 0.0, "same size");
                assertEquals(g.quirks(), b.quirks());
                assertNotNull(stats(pool, b));
            }
            Set<Move> before = Mutant.movesOf(pool, g), after = Mutant.movesOf(pool, twice);
            if (after.size() > before.size()) gained++;
            assertTrue(after.containsAll(before) || !g.head().equals(twice.head()) || !java.util.Objects.equals(g.armL(), twice.armL()),
                    "only a new head or new arms can trade moves away");
            n++;
        }
        System.out.printf("  %d of %d mutants gained a move over their two mutations%n", gained, n);
        assertTrue(gained > n * 0.8, "mutations mostly bring new moves: " + gained + "/" + n);
    }

    private static void assertNotEquals(String a, String b, String m) {
        assertFalse(a.equals(b), m);
    }

    @Test
    void itsOwnMovesFitTheirRangesAndThrowRespectsAGrasp() {
        Map<Move, Integer> none = new EnumMap<>(Move.class);
        Set<Move> boss = FacsimileKit.BOSS;
        for (int i = 0; i < 100; i++) {
            double roll = i / 100.0;
            Move close = FacsimileKit.choose(boss, new Fight(1.5, true, 0, false), none, roll).orElseThrow();
            assertTrue(close == Move.SLAM || close == Move.THROW || close == Move.ROAR, "close: " + close);
            Move far = FacsimileKit.choose(boss, new Fight(10, true, 0, false), none, roll).orElseThrow();
            assertEquals(Move.LEAP, far);
            Move pinned = FacsimileKit.choose(boss, new Fight(1.5, true, 0, true), none, roll).orElseThrow();
            assertTrue(pinned != Move.THROW, "won't throw someone already held");
        }
        assertTrue(FacsimileKit.choose(boss, new Fight(10, false, 0, false), none, 0.5).isEmpty(), "no leaping blind");
        assertEquals(1.0, Mutant.rangeScale(1.0), 1e-9);
        assertTrue(Mutant.rangeScale(1.7) > 1.3 && Mutant.rangeScale(1.7) < 1.6);
        assertTrue(Move.values().length <= 15, "a move (its ordinal + 1, in four bits) and its phase still pack into one synced byte");
    }

    @Test
    void lootIsLowerTierShardsAndLootingAddsMore() {
        for (long seed = 0; seed < 50; seed++) {
            Mutant.Loot l = Mutant.loot(new SeededRandom(seed), 0), more = Mutant.loot(new SeededRandom(seed), 3);
            assertTrue(l.uncommonShards() >= 18 && l.rareShards() >= 8, "several relics' worth");
            assertTrue(more.uncommonShards() > l.uncommonShards() && more.rareShards() > l.rareShards());
        }
    }

    @Test
    void itsMovesPoseItsArmsAndALeapCrouches() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int bipeds = 0;
        for (long seed = 0; seed < 200 && bipeds < 20; seed++) {
            BodyGenome g = Mutant.body(pool, seed * 31 + 9);
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            BodyPose.Rigging rig = BodyPose.Rigging.build(a);
            Reach reach = rig.reach();
            if (reach == null) continue;
            BodyFrame frame = new BodyFrame(0, 64, 0, 0, a.scale());
            double[] prey = frame.toWorld(0, 20, -60);
            // Slam: arms up through the wind-up.
            for (int t = 0; t < 30; t++) reach.tick(frame, 0, new Reach.Aim(prey, false, false, false, false, Move.SLAM, FacsimileKit.Phase.WINDUP, Math.min(1, t / 18.0)), rig.rig());
            Mat4[] up = BodyPose.pose(a, com.jams.relicforge.core.facsimile.BodyAnimator.pose(a, new com.jams.relicforge.core.facsimile.BodyAnimator.Input(0, 0, 0, 0, 0, false, false, false, false, 0, 1, g.gait(), false)), rig, frame, 1f);
            for (Mat4 m : up) for (double v : m.origin()) assertTrue(Double.isFinite(v), g.toJson());
            if (!a.family().equals("biped")) continue;
            BodyLimbs.Limb arm = BodyLimbs.reaching(a).get(0);
            double[] hand = up[arm.chain()[arm.chain().length - 1]].origin();
            assertTrue(hand[1] > arm.hip()[1], "a slam's hands go up over the shoulder: " + hand[1] + " vs " + arm.hip()[1] + " " + g.toJson());
            // Leap: the body sinks in its crouch.
            reach.tick(frame, 0, new Reach.Aim(prey, false, false, false, false, Move.LEAP, FacsimileKit.Phase.WINDUP, 0.9), rig.rig());
            reach.tick(frame, 0, new Reach.Aim(prey, false, false, false, false, Move.LEAP, FacsimileKit.Phase.WINDUP, 0.95), rig.rig());
            assertTrue(reach.crouch(1f) > 0.9);
            bipeds++;
        }
        assertTrue(bipeds >= 5, "checked " + bipeds);
    }

    @Test
    void aPartyFacesMoreHealthButNoMoreThanItCounts() {
        assertEquals(1.0, Mutant.partyHealthScale(0), 1e-9);
        assertEquals(1.0, Mutant.partyHealthScale(1), 1e-9);
        assertEquals(1.5, Mutant.partyHealthScale(2), 1e-9);
        assertEquals(2.5, Mutant.partyHealthScale(Mutant.PARTY_MAX), 1e-9);
        assertEquals(Mutant.partyHealthScale(Mutant.PARTY_MAX), Mutant.partyHealthScale(20), 1e-9);
        // Each player's share of it never grows as the party does.
        for (int n = 2; n <= Mutant.PARTY_MAX; n++) {
            assertTrue(Mutant.partyHealthScale(n) / n < Mutant.partyHealthScale(n - 1) / (n - 1), "n=" + n);
        }
    }

    @Test
    void aBehemothsBodyIsWingedOrOfTheSeaWhenItsCalamitySaysSo() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 120; seed++) {
            long s = seed * 7_919 + 3;
            BodyGenome sky = Mutant.mountBody(pool, s, "sky");
            assertTrue(com.jams.relicforge.core.facsimile.BodyTraits.of(pool, sky).winged(), "always winged: " + sky.toJson());
            assertTrue(Mutant.PLANS.contains(sky.plan()));
            BodyGenome sea = Mutant.mountBody(pool, s, "sea");
            com.jams.relicforge.core.facsimile.BodyTraits t = com.jams.relicforge.core.facsimile.BodyTraits.of(pool, sea);
            assertTrue(t.aquatic() && t.fish(), "a creature of the deep: " + sea.toJson());
            assertTrue(sea.scale() >= Mutant.SEA_MOUNT_MIN && sea.scale() <= Mutant.SEA_MOUNT_MAX);
            for (String q : sea.quirks()) assertTrue(Mutant.QUIRKS.contains(q), "never freezes: " + q);
            assertEquals(Mutant.body(pool, s), Mutant.mountBody(pool, s, "any"), "any is a mutant's own body");
        }
    }

    @Test
    void aNaturalOneNobodyComesNearSinksAwayButNeverMidFight() {
        assertFalse(Mutant.sinksAway(0, Mutant.LONELY_TICKS - 1, false), "not before ten minutes alone");
        assertTrue(Mutant.sinksAway(0, Mutant.LONELY_TICKS, false), "ten minutes with nobody near: it goes");
        assertFalse(Mutant.sinksAway(0, Mutant.LONELY_TICKS * 3, true), "never while it has someone to fight");
        assertTrue(Mutant.LONELY_RANGE >= 128, "further than vanilla's despawn range");
    }
}
