package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.Disguise;
import com.jams.relicforge.core.facsimile.Disguise.Form;
import com.jams.relicforge.core.plenum.StokerBodies;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Nether step 2: the Stokers' bodies and the pipework mimics' disguises. */
class PlenumStaffTest {

    @Test
    void stokersWearThePlantsOwnPartsAndStillAssemble() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        int tooled = 0, kitted = 0;
        for (long seed = 1; seed <= 60; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 7919);
            BodyGenome s = StokerBodies.dress(pool, g, seed);
            BodyPart head = pool.get(BodyPart.Slot.HEAD, s.head()).orElseThrow();
            assertTrue(head.requiresAny().contains(StokerBodies.TAG), "a heat-shield head: " + s.head());
            assertEquals("soot", s.skin());
            if (s.armR() != null && pool.get(BodyPart.Slot.ARM, s.armR()).orElseThrow().requiresAny().contains(StokerBodies.TAG)) tooled++;
            if (!s.fixtures().isEmpty()) kitted++;
            assertNotNull(BodyAssembly.assemble(pool, s));
        }
        assertTrue(tooled > 20, "most carry tongs or a shovel: " + tooled);
        assertTrue(kitted > 40, "most wear some kit (a body with nowhere free goes without): " + kitted);
    }

    @Test
    void ordinaryBodiesNeverRollThePlantsParts() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 1; seed <= 300; seed++) {
            BodyGenome g = BodyGenerator.generate(pool, seed * 31 + 5);
            for (String id : new String[] {g.head(), g.armL(), g.armR(), g.skin()}) {
                if (id == null) continue;
                assertFalse(Set.of("welder_visor", "gauge_face", "firebox_mouth", "tongs_arm", "shovel_arm", "soot").contains(id), id);
            }
        }
    }

    /** A Main's hollow: a mainsteel floor and a mainsteel wall on the north side, with a one-block nook in it. */
    static DisguiseTest.Scene hollow() {
        DisguiseTest.Scene s = new DisguiseTest.Scene();
        s.box(-8, -1, -8, 8, -1, 8, "relicforge:mainsteel_plate");
        s.box(-8, 0, -4, 8, 4, -4, "relicforge:mainsteel_plate");
        s.set(2, 0, -4, "air");
        s.box(2, 0, -5, 2, 1, -5, "relicforge:mainsteel_band");
        s.set(2, 1, -4, "relicforge:mainsteel_plate");
        return s;
    }

    @Test
    void pipeworkMimicsHideAsPlantAgainstMainsteelOnly() {
        Set<Form> seen = EnumSet.noneOf(Form.class);
        for (long seed = 1; seed <= 40; seed++) {
            for (Disguise d : Disguise.candidates(hollow(), seed)) if (Disguise.PLANT.contains(d.form())) seen.add(d.form());
            Disguise d = Disguise.pick(hollow(), seed, Disguise.PLANT, x -> true).orElseThrow();
            assertTrue(Disguise.PLANT.contains(d.form()));
            for (Disguise.Shown b : d.blocks()) assertTrue(b.state().startsWith("relicforge:") || b.state().equals("minecraft:magma_block"), b.state());
        }
        assertEquals(Disguise.PLANT, seen, "every plant form fits somewhere in a Main");
        // Against a stone wall there's no plant to be.
        for (DisguiseTest.Scene s : DisguiseTest.SCENES) {
            for (Disguise d : Disguise.candidates(s, 3)) assertFalse(Disguise.PLANT.contains(d.form()), d.form() + " outside the plant");
        }
        // And ordinary mimics never take a plant form.
        assertTrue(Disguise.LAND.stream().noneMatch(Disguise.PLANT::contains));
    }
}
