package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.BodyTraits;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf54: the Sunken Facsimile is a fish (or an eel), from sea parts only, in sizes up to a megalodon. */
class FishTest {
    private static final Set<String> SEA_GATES = Set.of("sea", "fish_body", "eel_body");

    private static boolean seaPart(BodyPart p) {
        return p.requiresAny().stream().anyMatch(SEA_GATES::contains);
    }

    @Test
    void aSeaBodyIsAllSeaPartsWithFinsAndATail() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int eels = 0, matched = 0, stumps = 0;
        for (long seed = 0; seed < 500; seed++) {
            BodyGenome g = BodyGenerator.sea(pool, seed, 99);
            assertTrue(g.plan().equals("fish") || g.plan().equals("eel"), g.toJson());
            assertNull(g.armL());
            assertNull(g.legL());
            for (BodyPart p : BodyStats.parts(pool, g)) {
                boolean ok = seaPart(p) || p.slot() == BodyPart.Slot.QUIRK || p.id().equals("waterlogged");
                assertTrue(ok, "a land part on a fish: " + p.slot() + "/" + p.id() + " in " + g.toJson());
            }
            List<BodyGenome.Growth> pecs = g.growths().stream().filter(gr -> gr.socket().startsWith("pec_")).toList();
            assertEquals(2, pecs.size(), g.toJson());
            if (pecs.get(0).part().equals(pecs.get(1).part())) matched++;
            if (pecs.stream().anyMatch(gr -> gr.part().equals("stump"))) stumps++;
            // Mangled: always something of the people it took.
            assertTrue(BodyStats.parts(pool, g).stream().anyMatch(p -> p.provides().contains("remnant")), "a remnant: " + g.toJson());
            assertTrue(g.growths().stream().anyMatch(gr -> gr.socket().equals("fluke") && gr.segment() == g.segments() - 1), "a tail on the end");
            BodyTraits t = BodyTraits.of(pool, g);
            assertTrue(t.fish() && t.aquatic() && !t.winged(), g.toJson());
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            assertEquals("fish", a.family());
            // Long and low: it lies along its way.
            assertTrue(a.max()[2] - a.min()[2] > a.max()[1] - a.min()[1], "longer than tall: " + g.toJson());
            if (g.plan().equals("eel")) eels++;
        }
        assertTrue(eels > 50 && eels < 250, "eels " + eels);
        assertTrue(matched > 100 && matched < 400, "fins as often mismatched as matched: " + matched);
        assertTrue(stumps > 20, "now and then one torn off: " + stumps);
    }

    @Test
    void landBodiesNeverGetSeaParts() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 800; seed++) {
            for (BodyGenome g : List.of(BodyGenerator.generate(pool, seed), BodyGenerator.minion(pool, seed))) {
                for (BodyPart p : BodyStats.parts(pool, g)) assertFalse(seaPart(p), p.id() + " on land: " + g.toJson());
                assertFalse(BodyTraits.of(pool, g).fish());
            }
        }
    }

    @Test
    void bigOnesNeedDeepWaterAndEelsNeverGrowToAMegalodon() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Map<BodyGenerator.Size, Integer> deep = new EnumMap<>(BodyGenerator.Size.class);
        for (long seed = 0; seed < 1500; seed++) {
            BodyGenome shallow = BodyGenerator.sea(pool, seed, 3);
            BodyGenerator.Size s = BodyGenerator.Size.of(shallow.scale());
            assertTrue(s == BodyGenerator.Size.SMALL || s == BodyGenerator.Size.COMMON, "too big for shallow water: " + shallow.scale());
            BodyGenome g = BodyGenerator.sea(pool, seed, 99);
            BodyGenerator.Size size = BodyGenerator.Size.of(g.scale());
            deep.merge(size, 1, Integer::sum);
            if (g.plan().equals("eel")) assertNotEquals(BodyGenerator.Size.MEGALODON, size);
        }
        for (BodyGenerator.Size s : BodyGenerator.Size.values()) assertTrue(deep.getOrDefault(s, 0) > 40, s + ": " + deep);
        // Big on average: most are bigger than a person.
        double mean = 0;
        for (long seed = 0; seed < 500; seed++) mean += BodyGenerator.sea(pool, seed, 99).scale() / 500;
        assertTrue(mean > 1.7, "average size " + mean);
        assertTrue(deep.get(BodyGenerator.Size.COMMON) > deep.get(BodyGenerator.Size.MEGALODON) * 3, deep.toString());
    }

    @Test
    void aMegalodonIsABossInAllButName() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        double megaHealth = 0, smallHealth = Double.MAX_VALUE, megaAttack = 0, smallAttack = Double.MAX_VALUE;
        for (long seed = 0; seed < 1500; seed++) {
            BodyGenome g = BodyGenerator.sea(pool, seed, 99);
            BodyStats s = BodyStats.of(pool, g, BodyAssembly.assemble(pool, g));
            assertTrue(s.width() <= 8 && s.height() <= 5, s.width() + " x " + s.height());
            switch (BodyGenerator.Size.of(g.scale())) {
                case MEGALODON -> {
                    megaHealth = Math.max(megaHealth, s.health());
                    megaAttack = Math.max(megaAttack, s.attack());
                    assertTrue(s.health() >= 200, "megalodon health " + s.health());
                    assertTrue(s.width() > 3, "megalodon width " + s.width());
                }
                case SMALL -> {
                    smallHealth = Math.min(smallHealth, s.health());
                    smallAttack = Math.min(smallAttack, s.attack());
                }
                default -> {}
            }
        }
        assertTrue(megaHealth > smallHealth * 8 && megaAttack > smallAttack * 2, megaHealth + "/" + smallHealth + ", " + megaAttack + "/" + smallAttack);
    }

    @Test
    void itSwimsWithItsWholeBodyAndFlopsOnLand() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = BodyGenerator.sea(pool, 3, 99);
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
        int tail = -1;
        for (int i = 0; i < a.bones().size(); i++) if (a.bones().get(i).role().equals("tail") && tail < 0) tail = i;
        assertTrue(tail >= 0, g.toJson());
        double lo = 0, hi = 0;
        for (int t = 0; t < 40; t++) {
            double yaw = BodyAnimator.pose(a, input(true, t, 0.5f, null, FacsimileKit.Phase.NONE))[tail][2];
            lo = Math.min(lo, yaw);
            hi = Math.max(hi, yaw);
        }
        assertTrue(hi - lo > 25, "the tail sweeps: " + lo + ".." + hi);
        double slow = 0;
        for (int t = 0; t < 40; t++) slow = Math.max(slow, Math.abs(BodyAnimator.pose(a, input(true, t, 0, null, FacsimileKit.Phase.NONE))[tail][2]));
        assertTrue(slow < hi - lo, "idling, it barely moves its tail");
        // On land it lies on its side.
        double[][] land = BodyAnimator.pose(a, input(false, 10, 0, null, FacsimileKit.Phase.NONE));
        assertEquals(78, land[0][2], 1e-9);
        // Its jaw drops open to bite.
        int jaw = -1;
        for (int i = 0; i < a.bones().size(); i++) if (a.bones().get(i).role().equals("jaw")) jaw = i;
        if (jaw >= 0) {
            double open = BodyAnimator.pose(a, input(true, 10, 0, FacsimileKit.Move.THRASH, FacsimileKit.Phase.WINDUP))[jaw][0];
            assertTrue(open < -30, "jaw " + open);
        }
    }

    @Test
    void theSeasPartsDropThings() {
        for (String t : List.of("shark_jaws", "hammer", "angler", "gulper", "moray", "fish", "eel", "crescent_tail", "lure", "barbels",
                "size_great", "size_megalodon")) {
            assertTrue(Files.exists(Path.of("src/main/resources/data/relicforge/loot_tables/facsimile_parts/" + t + ".json")), t);
        }
    }

    @Test
    void ramAndThrashAreTheSeasOwn() {
        Map<FacsimileKit.Move, Integer> none = new EnumMap<>(FacsimileKit.Move.class);
        Set<FacsimileKit.Move> kit = Set.of(FacsimileKit.Move.RAM);
        assertTrue(FacsimileKit.choose(kit, new FacsimileKit.Fight(8, true, 0, false, false, false), none, 0.5).isEmpty(), "no ramming on land");
        assertTrue(FacsimileKit.choose(kit, new FacsimileKit.Fight(8, true, 0, false, false, true), none, 0.5).isPresent());
        assertTrue(FacsimileKit.pins(FacsimileKit.Move.THRASH));
    }

    private static BodyAnimator.Input input(boolean swimming, float age, float amount, FacsimileKit.Move move, FacsimileKit.Phase phase) {
        return new BodyAnimator.Input(age * amount * 2, amount, age, 0, 0, false, false, false, false, 0, 7, "swim", false, 0,
                false, swimming, move, phase, 1);
    }
}
