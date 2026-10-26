package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.Disguise;
import com.jams.relicforge.core.facsimile.Disguise.Form;
import com.jams.relicforge.core.facsimile.Surroundings;
import com.jams.relicforge.core.plenum.StokerBodies;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** End step 5: the Splicers' bodies and the Interstice's mimics. */
class IntersticeLifeTest {
    static final String TAG = BodyGenerator.LEVEL_TAG + "interstice";

    @Test
    void splicersWearTheStrandsOwnPartsAndStillAssemble() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int legged = 0, tooled = 0;
        for (long seed = 1; seed <= 60; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 7919);
            BodyGenome s = StokerBodies.dress(pool, g, seed, TAG);
            assertTrue(pool.get(BodyPart.Slot.HEAD, s.head()).orElseThrow().requiresAny().contains(TAG), "a Splicer's head: " + s.head());
            assertEquals("grout", s.skin());
            if ("climbing_leg".equals(s.legL())) legged++;
            if (s.armR() != null && pool.get(BodyPart.Slot.ARM, s.armR()).orElseThrow().requiresAny().contains(TAG)) tooled++;
            assertNotNull(BodyAssembly.assemble(pool, s));
        }
        assertTrue(legged > 10, "two-legged bodies climb on crampons: " + legged);
        assertTrue(tooled > 20, "most carry a hook or an awl: " + tooled);
    }

    @Test
    void ordinaryBodiesAndStokersNeverRollTheSplicersParts() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Set<String> theirs = Set.of("lamp_face", "bundle_gauge", "hook_arm", "awl_arm", "climbing_leg", "grout");
        for (long seed = 1; seed <= 300; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 31 + 5);
            BodyGenome stoker = StokerBodies.dress(pool, g, seed);
            for (BodyGenome b : new BodyGenome[] {g, stoker}) {
                for (String id : new String[] {b.head(), b.armL(), b.armR(), b.legL(), b.legR(), b.skin()}) {
                    if (id != null) assertFalse(theirs.contains(id), id);
                }
            }
        }
    }

    /** A Strand's top: a bundle (with its whole state, as the level reports it) under open air, end stone off to one side. */
    static final class StrandTop implements Surroundings {
        final DisguiseTest.Scene scene = new DisguiseTest.Scene();
        static final String BUNDLE = "relicforge:strand_bundle[axis=x,room=lobby,twist=0]";

        StrandTop() {
            scene.box(-8, -1, -2, 8, -1, 2, "relicforge:strand_bundle");
            scene.box(-8, -1, 5, 8, -1, 8, "minecraft:end_stone");
        }

        @Override
        public String block(int x, int y, int z) {
            return scene.block(x, y, z);
        }

        @Override
        public String state(int x, int y, int z) {
            String b = scene.block(x, y, z);
            return b.equals("relicforge:strand_bundle") ? BUNDLE : b;
        }

        @Override
        public boolean solid(int x, int y, int z) {
            return scene.solid(x, y, z);
        }

        @Override
        public boolean empty(int x, int y, int z) {
            return scene.empty(x, y, z);
        }

        @Override
        public boolean is(int x, int y, int z, String kind) {
            return scene.is(x, y, z, kind);
        }

        @Override
        public boolean sky(int x, int y, int z) {
            return scene.sky(x, y, z);
        }
    }

    @Test
    void strandMimicsHideAsTheInterstice() {
        Set<Form> seen = EnumSet.noneOf(Form.class);
        boolean wrongRoom = false;
        for (long seed = 1; seed <= 80; seed++) {
            StrandTop w = new StrandTop();
            for (Disguise d : Disguise.candidates(w, seed)) if (Disguise.STRAND.contains(d.form())) seen.add(d.form());
            Disguise d = Disguise.pick(w, seed, Disguise.STRAND, x -> true).orElseThrow();
            assertTrue(Disguise.STRAND.contains(d.form()));
            if (d.form() == Form.BINDING) {
                String shown = d.blocks().get(0).state();
                assertTrue(shown.startsWith("relicforge:strand_binding["), shown);
                if (shown.contains("room=annex")) wrongRoom = true;
            }
        }
        assertTrue(seen.containsAll(EnumSet.of(Form.BINDING, Form.END_ROD)), "a binding on the Strand, a rod on end stone: " + seen);
        assertTrue(wrongRoom, "now and then a binding of the wrong room's colours gives one away");
        // Ordinary mimics never take an Interstice form, and the Interstice's never stand where there's no end stone or Strand.
        assertTrue(Disguise.LAND.stream().noneMatch(Disguise.STRAND::contains));
        for (DisguiseTest.Scene s : DisguiseTest.SCENES) {
            for (Disguise d : Disguise.candidates(s, 3)) assertFalse(Disguise.STRAND.contains(d.form()), d.form() + " outside the Interstice");
        }
    }
}
