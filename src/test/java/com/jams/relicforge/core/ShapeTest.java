package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.shape.ApexBody;
import com.jams.relicforge.core.shape.Graft;
import com.jams.relicforge.core.shape.GraftMotion;
import com.jams.relicforge.core.shape.Shape;
import com.jams.relicforge.core.shape.ShapeRoll;
import com.jams.relicforge.core.shape.ShapeRules;
import com.jams.relicforge.core.shape.Worn;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Metamorph relic's shapes (rf122): what rolls, what it's made of, and the full body a Mythic one becomes. */
class ShapeTest {

    private static RelicGenome relic(long seed, Rarity rarity, List<String> payloads, List<String> elements) {
        return new RelicGenome(seed, rarity, 1, 1.0, ShapeRoll.DELIVERY, payloads, List.of(), List.of(), elements, List.of(),
                List.of(), "test");
    }

    @Test
    void shapesPerRarityStartWithArmsAndNeverRepeat() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 300; seed++) {
                List<Shape> s = ShapeRoll.roll(relic(seed * 7919 + 3, r, List.of("burst_damage"), List.of("fire")), pool);
                assertEquals(ShapeRoll.count(r), s.size(), r + " seed " + seed);
                assertEquals(Shape.Slot.ARMS, s.get(0).slot);
                assertEquals(s.size(), new HashSet<>(s).size());
                assertEquals(s, ShapeRoll.roll(relic(seed * 7919 + 3, r, List.of("burst_damage"), List.of("fire")), pool), "same relic, same shapes");
            }
        }
        RelicGenome other = new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("fire"),
                List.of(), List.of(), "bolt");
        assertTrue(ShapeRoll.roll(other, pool).isEmpty());
        assertTrue(ShapeRoll.hasApex(relic(1, Rarity.MYTHIC, List.of("burst_damage"), List.of("fire"))));
        assertFalse(ShapeRoll.hasApex(relic(1, Rarity.FABLED, List.of("burst_damage"), List.of("fire"))));
    }

    @Test
    void aRareRelicUsuallyHasSomethingBesidesArms() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int mixed = 0, n = 400;
        for (long seed = 0; seed < n; seed++) {
            List<Shape> s = ShapeRoll.roll(relic(seed * 31 + 1, Rarity.RARE, List.of("burst_damage"), List.of("water")), pool);
            if (s.get(1).slot != Shape.Slot.ARMS) mixed++;
        }
        System.out.println("  rare metamorphs with a hide or senses second: " + mixed + "/" + n);
        assertTrue(mixed > n / 2, "only " + mixed);
    }

    /** The relic's axes pull its shapes their way, through the Facsimile parts' own affinities. */
    @Test
    void shapesLeanTowardsTheRelicsAxes() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Map<String, Map<Shape, Integer>> seen = new HashMap<>();
        Map<String, List<String>[]> relics = new HashMap<>();
        for (String[] kind : new String[][]{{"shred", "blood"}, {"ground_eruption", "earth"}, {"pull", "blood"}}) {
            Map<Shape, Integer> counts = new EnumMap<>(Shape.class);
            for (long seed = 0; seed < 600; seed++) {
                for (Shape s : ShapeRoll.roll(relic(seed * 104729 + 17, Rarity.FABLED, List.of(kind[0]), List.of(kind[1])), pool)) {
                    counts.merge(s, 1, Integer::sum);
                }
            }
            seen.put(kind[0], counts);
        }
        System.out.println("  shapes by relic: " + seen);
        assertTrue(seen.get("shred").getOrDefault(Shape.CLAWS, 0) > seen.get("ground_eruption").getOrDefault(Shape.CLAWS, 0));
        assertTrue(seen.get("ground_eruption").getOrDefault(Shape.HAMMERFIST, 0) > seen.get("shred").getOrDefault(Shape.HAMMERFIST, 0));
        assertTrue(seen.get("ground_eruption").getOrDefault(Shape.CARAPACE, 0) > seen.get("pull").getOrDefault(Shape.CARAPACE, 0));
        assertTrue(seen.get("pull").getOrDefault(Shape.WHIPFIST, 0) > seen.get("shred").getOrDefault(Shape.WHIPFIST, 0));
        // Every shape turns up somewhere.
        Set<Shape> all = new HashSet<>();
        seen.values().forEach(m -> all.addAll(m.keySet()));
        assertEquals(Set.of(Shape.values()), all);
    }

    @Test
    void everyShapeIsMadeOfRealPartsThatGraft() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (Shape s : Shape.values()) {
            for (String[] p : s.parts()) {
                assertTrue(pool.get(BodyPart.Slot.byId(p[0]), p[1]).isPresent(), s + " needs " + p[0] + " " + p[1]);
            }
            if (s.slot == Shape.Slot.LEGS) {
                // (rf147) Legs: fitted to reach the ground from the hip, with a knee to fold.
                BodyPart leg = pool.get(BodyPart.Slot.LEG, s.arm).orElseThrow();
                List<Graft.Bone> bones = Graft.of(leg, false);
                assertTrue(Graft.length(bones) > 6, s + " is " + Graft.length(bones) + " px long");
                assertTrue(bones.stream().anyMatch(b -> b.role().equals("lower")), s + " has no shin");
                assertEquals(0, s.graftLength, s + " is fitted to the hip's drop, not scaled");
            } else if (!s.arm.isEmpty()) {
                BodyPart arm = pool.get(BodyPart.Slot.ARM, s.arm).orElseThrow();
                for (boolean mirror : new boolean[]{false, true}) {
                    List<Graft.Bone> bones = Graft.of(arm, mirror);
                    double length = Graft.length(bones);
                    assertTrue(length > 10 && length < 45, s + " is " + length + " px long");
                    assertTrue(bones.stream().anyMatch(b -> b.name().equals("lower")), s + " has no forearm");
                    // Mirrored is the same length.
                    assertEquals(Graft.length(Graft.of(arm, false)), length, 1e-9);
                }
                // Drawn about as long as a player's arm, give or take the monster in it.
                double drawn = Graft.length(Graft.of(arm, false)) * s.graftLength;
                assertTrue(drawn > 10 && drawn < 24, s + " drawn " + drawn + " px");
            }
            for (String g : s.growths) {
                String place = g.substring(g.indexOf('@') + 1);
                assertNotNull(com.jams.relicforge.core.shape.GraftPlace.of(place));
            }
        }
        List<Graft.Bone> shield = Graft.of(pool.get(BodyPart.Slot.ARM, "bone_shield").orElseThrow(), false);
        assertTrue(shield.stream().anyMatch(b -> b.name().equals("shield") && b.role().equals("shield")));
    }

    @Test
    void wornShapesToggleInTheirSlotAndSurviveTheWire() {
        Worn w = Worn.NONE.toggle(Shape.CLAWS).toggle(Shape.CARAPACE);
        assertEquals(Shape.CLAWS, w.arms());
        assertEquals(Shape.CARAPACE, w.hide());
        w = w.toggle(Shape.BLADE);
        assertEquals(Shape.BLADE, w.arms(), "a new arms shape replaces the old");
        w = w.toggle(Shape.BLADE);
        assertNull(w.arms(), "choosing the one you wear takes it off");
        assertEquals(w, Worn.decode(w.encode()));
        Worn full = Worn.NONE.toggle(Shape.WHIPFIST).toggle(Shape.MUSCLEMASS).toggle(Shape.MANY_EYES);
        assertEquals(full, Worn.decode(full.encode()));
        assertEquals(3, full.count());
        assertEquals(Worn.NONE, Worn.decode(""));
        assertEquals(Worn.NONE, Worn.decode("nonsense,more"));
        Worn first = Worn.firstOfEach(List.of(Shape.HAMMERFIST, Shape.CLAWS, Shape.BONE_SHIELD));
        assertEquals(Shape.HAMMERFIST, first.arms());
        assertEquals(Shape.BONE_SHIELD, first.hide());
        assertNull(first.senses());
        assertEquals(Worn.NONE.toggle(Shape.HAMMERFIST), full.toggle(Shape.HAMMERFIST).within(List.of(Shape.HAMMERFIST)));
    }

    @Test
    void theFullBodyIsAnUprightFacsimileGrownFromTheShapes() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Map<String, Integer> plans = new HashMap<>();
        for (long seed = 0; seed < 200; seed++) {
            List<Shape> shapes = ShapeRoll.roll(relic(seed * 6151 + 5, Rarity.MYTHIC, List.of("burst_damage"), List.of("void")), pool);
            BodyGenome g = ApexBody.of(seed * 6151 + 5, shapes, pool, 0xFFE0E0);
            assertEquals(g, ApexBody.of(seed * 6151 + 5, shapes, pool, 0xFFE0E0), "same relic, same body");
            plans.merge(g.plan(), 1, Integer::sum);
            assertTrue(List.of("upright", "hunched").contains(g.plan()), g.plan());
            Shape arms = shapes.get(0);
            assertEquals(arms.arm, g.armL());
            assertEquals(arms.arm, g.armR());
            assertEquals("biomass", g.skin());
            assertEquals("borrowed", g.head());
            assertTrue(g.quirks().isEmpty());
            assertTrue(g.growths().stream().anyMatch(gr -> gr.part().equals("rib_maw")), "it feeds");
            if (shapes.contains(Shape.CARAPACE)) assertTrue(g.growths().stream().anyMatch(gr -> gr.part().equals("carapace")));
            BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
            assertTrue(a.heightBlocks() > 2.4 && a.heightBlocks() < 4, "height " + a.heightBlocks());
            // Every growth found its socket.
            long growthBones = a.bones().stream().filter(b -> b.kind() == BodyAssembly.Kind.GROWTH).count();
            assertTrue(growthBones >= g.growths().size(), "growths " + g.growths() + " bones " + growthBones);
        }
        System.out.println("  full-body plans: " + plans);
    }

    @Test
    void theNumbersHoldTogether() {
        assertTrue(ShapeRules.upkeepScale(1) < ShapeRules.upkeepScale(2));
        assertTrue(ShapeRules.upkeepScale(2) < ShapeRules.upkeepScale(3));
        assertEquals(ShapeRules.upkeepScale(1), ShapeRules.upkeepScale(0), "switching on with nothing out still costs one");
        assertTrue(ShapeRules.consumable(5, 20));
        assertTrue(ShapeRules.consumable(4, 100), "anything near dead");
        assertFalse(ShapeRules.consumable(15, 20));
        assertFalse(ShapeRules.consumable(1, 300), "never a boss");
        assertEquals(1, ShapeRules.diveScale(0), 1e-9);
        assertEquals(ShapeRules.DIVE_MAX, ShapeRules.diveScale(40), 1e-9);
        for (Shape s : Shape.values()) {
            ShapeRules.Arms a = ShapeRules.arms(s);
            if (s.slot == Shape.Slot.ARMS) {
                assertFalse(a.special().isEmpty(), s + " has a move");
                assertTrue(a.cooldown() > 0 && a.share() > 0);
            }
        }
        // Slower arms hit harder: damage per second stays within a band.
        for (Shape s : new Shape[]{Shape.CLAWS, Shape.BLADE, Shape.HAMMERFIST, Shape.WHIPFIST, Shape.TENDRILS}) {
            ShapeRules.Arms a = ShapeRules.arms(s);
            double dps = (1 + a.damage()) * (4 + a.attackSpeed());
            assertTrue(dps > 9 && dps < 18, s + " " + dps);
        }
        assertTrue(ShapeRules.consumeHeal(20) > 0 && ShapeRules.consumeBiomass(20) > 0);
        assertTrue(ShapeRules.consumeBiomass(1000) <= ShapeRules.BIOMASS_MAX);
    }

    /** The new parts grow on Facsimiles too, each with its own move (Jams: 7A). */
    @Test
    void theNewPartsGrowOnFacsimiles() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<String> want = new HashSet<>(Set.of("claws", "hammerfist", "whipfist", "bone_shield", "tendrils", "carapace", "hump", "biomass", "eye_spread"));
        Set<String> found = new HashSet<>();
        for (long seed = 0; seed < 4000 && !found.containsAll(want); seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 2654435761L + 11);
            for (String p : new String[]{g.armL(), g.armR(), g.skin()}) if (want.contains(p)) found.add(p);
            for (BodyGenome.Growth gr : g.growths()) if (want.contains(gr.part())) found.add(gr.part());
            if ("whipfist".equals(g.armL()) || "whipfist".equals(g.armR())) {
                BodyPart plan = pool.get(BodyPart.Slot.PLAN, g.plan()).orElseThrow();
                assertEquals("biped", plan.plan().family(), "nothing walks on a whip");
            }
            BodyAssembly.assemble(pool, g);
        }
        assertEquals(want, found);
        assertTrue(FacsimileKit.kit(pool.get(BodyPart.Slot.ARM, "hammerfist").orElseThrow().attacks()).contains(FacsimileKit.Move.SLAM));
        assertTrue(FacsimileKit.kit(pool.get(BodyPart.Slot.ARM, "whipfist").orElseThrow().attacks()).contains(FacsimileKit.Move.TETHER));
        assertTrue(FacsimileKit.kit(pool.get(BodyPart.Slot.ARM, "claws").orElseThrow().attacks()).contains(FacsimileKit.Move.BLADE));
        assertTrue(pool.get(BodyPart.Slot.ARM, "bone_shield").orElseThrow().provides().contains("shielded"));
        assertNotNull(BodyStats.class);
    }

    /** rf137: grafts knit out of their mount bone by bone, root first, and are whole when done. */
    @Test
    void graftsKnitOutFromTheirRoot() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (Shape s : Shape.values()) {
            for (String[] p : s.parts()) {
                List<Graft.Bone> bones = Graft.of(pool.get(BodyPart.Slot.byId(p[0]), p[1]).orElseThrow(), false);
                for (double g : Graft.knit(bones, 0)) assertEquals(0, g, 1e-9, s + " " + p[1] + " starts unborn");
                for (double g : Graft.knit(bones, 1)) assertEquals(1, g, 1e-9, s + " " + p[1] + " ends whole");
                double[] before = Graft.knit(bones, 0);
                for (double k = 0.05; k <= 1.0001; k += 0.05) {
                    double[] now = Graft.knit(bones, k);
                    for (int i = 0; i < bones.size(); i++) {
                        assertTrue(now[i] >= before[i] - 1e-9, "never shrinks while knitting");
                        int parent = bones.get(i).parent();
                        if (parent >= 0) assertTrue(now[i] <= now[parent] + 1e-9, p[1] + " bone " + i + " outgrew its parent");
                    }
                    before = now;
                }
                // Partway, the root is well on and the deepest bone has barely begun (when there is a chain).
                double[] half = Graft.knit(bones, 0.4);
                assertTrue(half[0] > 0.3, p[1] + " root at 0.4: " + half[0]);
            }
        }
        // Grown frames: a fully knit graft is drawn as before.
        List<Graft.Bone> claws = Graft.of(pool.get(BodyPart.Slot.ARM, "claws").orElseThrow(), false);
        com.jams.relicforge.core.facsimile.Mat4 root = com.jams.relicforge.core.facsimile.Mat4.identity();
        com.jams.relicforge.core.facsimile.Mat4[] whole = Graft.frames(claws, root, null, null);
        com.jams.relicforge.core.facsimile.Mat4[] knit = Graft.frames(claws, root, null, null, Graft.knit(claws, 1));
        for (int i = 0; i < claws.size(); i++) {
            for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) assertEquals(whole[i].get(r, c), knit[i].get(r, c), 1e-9);
        }
    }

    /** rf137: the places grafts grow, and the right side's drawn mirrored so a part made for the left reads the same. */
    @Test
    void graftPlacesMirrorOnTheRight() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (String[] lr : new String[][]{{"temple_l", "temple_r"}, {"shoulder_l", "shoulder_r"}, {"shoulder_cap_l", "shoulder_cap_r"}}) {
            com.jams.relicforge.core.shape.GraftPlace.Place l = com.jams.relicforge.core.shape.GraftPlace.of(lr[0]);
            com.jams.relicforge.core.shape.GraftPlace.Place r = com.jams.relicforge.core.shape.GraftPlace.of(lr[1]);
            assertFalse(l.mirror());
            assertTrue(r.mirror(), lr[1]);
            assertEquals(-l.at()[0], r.at()[0], 1e-9, lr[1] + " is across from " + lr[0]);
            assertEquals(-l.rot()[2], r.rot()[2], 1e-9);
        }
        // The pauldron is the carapace's alone: no Facsimile rolls it.
        assertEquals(0, pool.get(BodyPart.Slot.GROWTH, "pauldron").orElseThrow().weight());
        assertTrue(Shape.CARAPACE.growths.stream().anyMatch(g -> g.startsWith("pauldron@")));
        assertTrue(Shape.MANY_EYES.growths.stream().filter(g -> g.startsWith("eye_spread@")).count() >= 3, "eyes open across the head");
    }

    @Test
    void wornWithEmptySlotsKeepsToAnImmutableCarriedList() {
        // rf122 crash: List.of(...).contains(null) throws, and empty slots are null.
        com.jams.relicforge.core.shape.Worn w = com.jams.relicforge.core.shape.Worn.NONE
                .with(com.jams.relicforge.core.shape.Shape.Slot.ARMS, com.jams.relicforge.core.shape.Shape.CLAWS);
        org.junit.jupiter.api.Assertions.assertEquals(w, w.within(java.util.List.of(com.jams.relicforge.core.shape.Shape.CLAWS)));
        org.junit.jupiter.api.Assertions.assertEquals(com.jams.relicforge.core.shape.Worn.NONE,
                com.jams.relicforge.core.shape.Worn.NONE.within(java.util.List.of(com.jams.relicforge.core.shape.Shape.BLADE)));
    }

    @Test
    void legsAreTheirOwnSlot() {
        Worn w = Worn.NONE.toggle(Shape.CLAWS).toggle(Shape.HINDLEGS);
        assertEquals(Shape.HINDLEGS, w.legs());
        assertEquals(Shape.CLAWS, w.arms());
        w = w.toggle(Shape.PILLARS);
        assertEquals(Shape.PILLARS, w.legs(), "new legs replace the old");
        assertEquals(w, Worn.decode(w.encode()));
        assertEquals(Shape.Slot.LEGS, Shape.CLINGERS.slot);
        assertEquals("leg", Shape.CLINGERS.limbSlot());
        assertEquals("arm", Shape.CLAWS.limbSlot());
        assertEquals(Shape.CLINGERS, Worn.firstOfEach(List.of(Shape.BLADE, Shape.CLINGERS)).legs());
    }

    @Test
    void springsSettleAndHeavyArmsOvershoot() {
        GraftMotion.Limb target = new GraftMotion.Limb(-90, 0, 0, 0);
        Map<Shape, Double> peak = new HashMap<>();
        for (Shape s : new Shape[]{Shape.CLAWS, Shape.HAMMERFIST}) {
            GraftMotion.Spring sp = new GraftMotion.Spring();
            sp.step(GraftMotion.Limb.ZERO, GraftMotion.spring(s));
            double most = 0;
            for (int t = 0; t < 80; t++) {
                sp.step(target, GraftMotion.spring(s));
                most = Math.min(most, sp.at(1).pitch());
            }
            assertEquals(-90, sp.at(1).pitch(), 0.5, s + " settles on its target");
            peak.put(s, most);
        }
        // A hammerfist swings past and comes back; claws barely do.
        assertTrue(peak.get(Shape.HAMMERFIST) < -100, "hammerfist overshoots: " + peak.get(Shape.HAMMERFIST));
        assertTrue(peak.get(Shape.HAMMERFIST) < peak.get(Shape.CLAWS));
        // ...and gets there later.
        GraftMotion.Spring claws = new GraftMotion.Spring(), hammer = new GraftMotion.Spring();
        claws.step(GraftMotion.Limb.ZERO, GraftMotion.spring(Shape.CLAWS));
        hammer.step(GraftMotion.Limb.ZERO, GraftMotion.spring(Shape.HAMMERFIST));
        for (int t = 0; t < 2; t++) {
            claws.step(target, GraftMotion.spring(Shape.CLAWS));
            hammer.step(target, GraftMotion.spring(Shape.HAMMERFIST));
        }
        assertTrue(claws.at(1).pitch() < hammer.at(1).pitch(), "claws are quicker off the mark");
    }

    @Test
    void strikesRunTheirKeysAndComeBack() {
        GraftMotion.Input in = GraftMotion.Input.STILL;
        for (Shape s : Shape.values()) {
            if (s.slot != Shape.Slot.ARMS) continue;
            GraftMotion.Limb rest = GraftMotion.arm(s, false, true, -1, in);
            assertEquals(rest, GraftMotion.arm(s, false, true, 0, in), s + " starts where it hangs");
            GraftMotion.Limb end = GraftMotion.arm(s, false, true, 1, in);
            assertEquals(rest.pitch(), end.pitch(), 1e-6, s + " ends where it hangs");
            double highest = 0;
            for (double t = 0; t <= 1; t += 0.02) highest = Math.min(highest, GraftMotion.arm(s, false, true, t, in).pitch());
            assertTrue(highest < -60, s + " raises the arm into its blow");
            assertTrue(GraftMotion.strikeTicks(s) >= 6 && GraftMotion.strikeTicks(s) <= 16);
        }
        assertTrue(GraftMotion.strikeTicks(Shape.HAMMERFIST) > GraftMotion.strikeTicks(Shape.CLAWS));
    }

    @Test
    void legsStrideAndTuck() {
        GraftMotion.Input walk = new GraftMotion.Input(Math.PI / 0.6662 / 2, 1, false, false, 0, false, false, 0, 0);
        GraftMotion.Limb l = GraftMotion.leg(Shape.HINDLEGS, true, walk), r = GraftMotion.leg(Shape.HINDLEGS, false, walk);
        assertTrue(l.bend() != r.bend(), "one knee lifts while the other plants");
        GraftMotion.Input rising = new GraftMotion.Input(0, 0, false, true, 0.4, false, false, 0, 0);
        assertTrue(GraftMotion.leg(Shape.PILLARS, true, rising).bend() > 50, "legs tuck as you rise");
        assertEquals(0, ShapeRules.pillarSlam(2.5));
        assertTrue(ShapeRules.pillarSlam(10) > ShapeRules.pillarSlam(4));
        assertEquals(ShapeRules.PILLAR_SLAM_MAX, ShapeRules.pillarSlam(200), 1e-9);
    }
}
