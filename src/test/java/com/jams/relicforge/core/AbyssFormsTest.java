package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.BodyTraits;
import com.jams.relicforge.core.facsimile.Disguise;
import com.jams.relicforge.core.facsimile.SeaForm;
import com.jams.relicforge.core.facsimile.Surroundings;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/** Abyss step 3: the Abyss's own Sunken Facsimiles (bells, fry, crawlers, anglers) and its water mimics. */
class AbyssFormsTest {

    private static List<BodyPart> parts(BodyPool pool, BodyGenome g) {
        return BodyStats.parts(pool, g);
    }

    @Test
    void everyFormGrowsFromSeaPartsOnly() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (SeaForm form : SeaForm.values()) {
            for (long seed = 0; seed < 60; seed++) {
                BodyGenome g = BodyGenerator.sea(pool, seed, 99, form, true);
                for (BodyPart p : parts(pool, g)) {
                    if (p.slot() == BodyPart.Slot.QUIRK || p.slot() == BodyPart.Slot.GAIT) continue;   // (looked up by their modes)
                    assertFalse(p.excludes().contains("sea"), form + " " + seed + " grew land part " + p.id());
                }
                BodyAssembly.Assembled a = BodyAssembly.assemble(pool, g);
                assertTrue(a.bones().size() > 3, form + " " + seed);
                assertTrue(BodyTraits.of(pool, g).aquatic(), form + " " + seed + " can't breathe water");
                assertEquals(form == SeaForm.FRY || form == SeaForm.ANGLER ? SeaForm.FISH : form, SeaForm.ofBody(g));
            }
        }
    }

    @Test
    void eachFormLooksTheWayItShould() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 60; seed++) {
            BodyGenome bell = BodyGenerator.sea(pool, seed, 99, SeaForm.BELL, true);
            assertEquals("bell", bell.plan());
            assertTrue(bell.growths().stream().filter(gr -> gr.part().equals("stinging_tendrils")).count() >= 4, "bell " + seed);
            assertTrue(bell.growths().stream().filter(gr -> pool.get(BodyPart.Slot.GROWTH, gr.part()).get().provides().contains("remnant")).count() >= 2,
                    "a bell trails someone's arms and legs");
            assertFalse(BodyTraits.of(pool, bell).fish(), "a bell drifts, it doesn't swim like a fish");

            BodyGenome crab = BodyGenerator.sea(pool, seed, 99, SeaForm.CRAWLER, true);
            assertEquals("sea_crawler", crab.plan());
            assertEquals("pincer", crab.armL());
            assertNotNull(crab.legL());
            assertEquals("scuttle", crab.gait());
            assertFalse(BodyTraits.of(pool, crab).fish(), "a crab doesn't flop about on land");

            BodyGenome fry = BodyGenerator.sea(pool, seed, 99, SeaForm.FRY, true);
            assertTrue(fry.scale() < BodyGenerator.Size.SMALL.min, "fry are smaller than any other");
            assertTrue(pool.get(BodyPart.Slot.HEAD, fry.head()).get().provides().contains("face"), "one face each");
            assertTrue(fry.growths().stream().allMatch(gr -> gr.socket().equals("pec_l") || gr.socket().equals("pec_r") || gr.socket().equals("fluke")));

            BodyGenome angler = BodyGenerator.sea(pool, seed, 99, SeaForm.ANGLER, true);
            assertEquals("angler", angler.head());
            assertTrue(angler.growths().stream().anyMatch(gr -> gr.part().equals("lure") && gr.segment() < 0), "an angler has its lure");

            assertNotEquals(BodyGenerator.Size.MEGALODON, BodyGenerator.Size.of(bell.scale()));
            assertNotEquals(BodyGenerator.Size.MEGALODON, BodyGenerator.Size.of(crab.scale()));
        }
    }

    @Test
    void theOverworldNeverGrowsTheAbyssFormsAndFishGrowAsTheyAlwaysDid() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 300; seed++) {
            BodyGenome g = BodyGenerator.sea(pool, seed, 99);
            assertEquals(g.toJson(), BodyGenerator.sea(pool, seed, 99, SeaForm.FISH, false).toJson());
            assertTrue(g.plan().equals("fish") || g.plan().equals("eel"), g.plan());
            BodyGenome land = BodyGenerator.generate(pool, seed);
            assertFalse(List.of("bell", "sea_crawler").contains(land.plan()));
        }
    }

    @Test
    void theAbyssGrowsThemBig() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Map<BodyGenerator.Size, Integer> home = new EnumMap<>(BodyGenerator.Size.class), abyss = new EnumMap<>(BodyGenerator.Size.class);
        for (long seed = 0; seed < 600; seed++) {
            home.merge(BodyGenerator.Size.of(BodyGenerator.sea(pool, seed, 99).scale()), 1, Integer::sum);
            abyss.merge(BodyGenerator.Size.of(BodyGenerator.sea(pool, seed, 99, SeaForm.FISH, true).scale()), 1, Integer::sum);
        }
        int bigHome = home.getOrDefault(BodyGenerator.Size.GREAT, 0) + home.getOrDefault(BodyGenerator.Size.MEGALODON, 0);
        int bigAbyss = abyss.getOrDefault(BodyGenerator.Size.GREAT, 0) + abyss.getOrDefault(BodyGenerator.Size.MEGALODON, 0);
        assertTrue(bigAbyss > bigHome * 1.4, home + " vs " + abyss);
        assertTrue(abyss.getOrDefault(BodyGenerator.Size.MEGALODON, 0) > home.getOrDefault(BodyGenerator.Size.MEGALODON, 0) * 1.6, home + " vs " + abyss);
    }

    @Test
    void theFormsTurnUpInTheirShares() {
        Map<SeaForm, Integer> n = new EnumMap<>(SeaForm.class);
        for (int i = 0; i < 1000; i++) n.merge(SeaForm.abyssRoll(i / 1000.0), 1, Integer::sum);
        for (SeaForm f : SeaForm.values()) assertEquals(f.abyssWeight() * 10, n.getOrDefault(f, 0), 1, f.toString());
        assertEquals(SeaForm.FISH, SeaForm.of("nonsense"));
        for (SeaForm f : SeaForm.values()) assertEquals(f, SeaForm.of(f.id()));
    }

    @Test
    void aSwimmingCrabKeepsItsClawsFoldedAndPaddlesItsLegs() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 0; seed < 20; seed++) {
            BodyGenome g = BodyGenerator.sea(pool, seed, 99, SeaForm.CRAWLER, true);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            double clawMin = 1e9, clawMax = -1e9, legMin = 1e9, legMax = -1e9;
            for (int age = 0; age < 60; age++) {
                // Swimming hard (a big stride), which used to fling its claws round with a swimmer's stroke.
                BodyAnimator.Input in = new BodyAnimator.Input(age * 0.6f, 1f, age, 0, 0, false, false, false, false, 0, seed,
                        g.gait(), false, 0, false, true, null, com.jams.relicforge.core.facsimile.FacsimileKit.Phase.NONE, 0);
                double[][] o = BodyAnimator.pose(body, in);
                for (int i = 0; i < o.length; i++) {
                    BodyAssembly.Placed b = body.bones().get(i);
                    if (b.kind() == BodyAssembly.Kind.ARM && b.role().equals("upper")) {
                        clawMin = Math.min(clawMin, o[i][0]);
                        clawMax = Math.max(clawMax, o[i][0]);
                    }
                    if (b.kind() == BodyAssembly.Kind.GROWTH && b.role().equals("twitch") && (b.chain() & 1) == 0) {
                        legMin = Math.min(legMin, o[i][0]);
                        legMax = Math.max(legMax, o[i][0]);
                    }
                }
            }
            assertTrue(clawMax - clawMin < 15, "claws swing " + (clawMax - clawMin) + " degrees");
            assertTrue(legMax - legMin > 25, "legs paddle " + (legMax - legMin) + " degrees");
        }
    }

    // ---- water mimics ---------------------------------------------------------------------------------------

    /** Open water everywhere unless set otherwise. */
    static final class Sea implements Surroundings {
        final Map<Long, String> blocks = new HashMap<>();

        Sea set(int x, int y, int z, String id) {
            blocks.put(DisguiseTest.Scene.key(x, y, z), id);
            return this;
        }

        @Override
        public String block(int x, int y, int z) {
            return blocks.getOrDefault(DisguiseTest.Scene.key(x, y, z), "minecraft:water");
        }

        @Override
        public boolean solid(int x, int y, int z) {
            String b = block(x, y, z);
            return !b.equals("minecraft:water") && !b.equals("minecraft:air");
        }

        @Override
        public boolean empty(int x, int y, int z) {
            return block(x, y, z).equals("minecraft:air");
        }

        @Override
        public boolean is(int x, int y, int z, String kind) {
            return false;
        }

        @Override
        public boolean sky(int x, int y, int z) {
            return false;
        }

        @Override
        public boolean water(int x, int y, int z) {
            return block(x, y, z).equals("minecraft:water");
        }
    }

    @Test
    void inOpenWaterAMimicFindsEveryWaterForm() {
        Map<Disguise.Form, Integer> seen = new EnumMap<>(Disguise.Form.class);
        for (Disguise d : Disguise.candidates(new Sea(), 7)) seen.merge(d.form(), 1, Integer::sum);
        for (Disguise.Form f : Disguise.WATER) assertTrue(seen.containsKey(f), f + " never fits in open water");
        for (Disguise.Form f : Disguise.LAND) assertFalse(seen.containsKey(f), f + " out in the water");
    }

    @Test
    void anAirPocketIsAHullOverWaterAndItsPocketIsNoHitbox() {
        Sea sea = new Sea();
        for (long seed = 0; seed < 40; seed++) {
            Optional<Disguise> d = Disguise.pick(sea, seed, java.util.Set.of(Disguise.Form.AIR_POCKET), x -> true);
            assertTrue(d.isPresent());
            Disguise p = d.get();
            assertTrue(p.blocks().stream().anyMatch(b -> b.state().equals(Disguise.POCKET) && b.y() == -1 && b.x() == 0 && b.z() == 0));
            assertTrue(p.body().stream().noneMatch(b -> b.state().equals(Disguise.POCKET)), "you can put your head in it");
            assertEquals(1, p.height());
            assertEquals(Disguise.Flaw.BREATHES, p.flaw());
            // Round-trips as it syncs.
            assertEquals(p.blocks(), Disguise.fromJson(p.toJson()).get().blocks());
        }
    }

    @Test
    void aWaterMimicNeedsWaterAllRound() {
        // Walls of concrete a block off on every side: no room for a buoy, a boat or anything hung.
        Sea sea = new Sea();
        for (int x = -7; x <= 7; x++) for (int y = -5; y <= 6; y++) for (int z = -7; z <= 7; z++) {
            if ((x & 1) == 0 && (z & 1) == 0) sea.set(x, y, z, "relicforge:concrete");
        }
        assertTrue(Disguise.candidates(sea, 3).isEmpty());
        // On land, none of them: they're the Abyss's.
        DisguiseTest.Scene room = new DisguiseTest.Scene().box(-8, -4, -8, 8, -1, 8, "stone");
        assertTrue(Disguise.candidates(room, 3).stream().noneMatch(d -> d.form().water()));
    }

    @Test
    void aHangingChairTurnsToFaceYou() {
        Sea sea = new Sea();
        Disguise chair = null;
        for (long seed = 0; seed < 200 && chair == null; seed++) {
            chair = Disguise.pick(sea, seed, java.util.Set.of(Disguise.Form.HANGING_CHAIR), d -> d.flaw() == Disguise.Flaw.TURNS).orElse(null);
        }
        assertNotNull(chair);
        String to = chair.facing().equals("north") ? "south" : "north";
        Disguise turned = chair.facing(to);
        assertTrue(turned.blocks().get(0).state().contains("facing=" + to), turned.blocks().get(0).state());
    }
}
