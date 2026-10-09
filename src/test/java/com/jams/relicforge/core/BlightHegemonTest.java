package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.HegemonPose;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Part 3, step 1: the Hegemon's body grammar, genome and pose. */
class BlightHegemonTest {
    private static final int[] STRAINS = {100, 160, 250, 400};

    @Test
    void theSameSeedGrowsTheSameBody() {
        for (long seed = 1; seed <= 40; seed++) {
            HegemonGenome a = HegemonGen.generate(seed, 220, Aspect.HOLLOW), b = HegemonGen.generate(seed, 220, Aspect.HOLLOW);
            assertEquals(a, b);
            assertEquals(HegemonPose.at(a, HegemonPose.Act.REST, 0, 123), HegemonPose.at(b, HegemonPose.Act.REST, 0, 123), "posed alike");
        }
    }

    @Test
    void everyBodyKeepsItsBudgetsAndPassesItsChecks() {
        Map<HegemonGenome.Locomotion, Integer> seen = new EnumMap<>(HegemonGenome.Locomotion.class);
        int fallbacks = 0, n = 0;
        for (int strain : STRAINS) {
            for (long seed = 1; seed <= 1500; seed++) {
                HegemonGenome g = HegemonGen.generate(seed * 7919, strain);
                n++;
                if (g.fallback()) fallbacks++;
                seen.merge(g.locomotion(), 1, Integer::sum);
                assertEquals(List.of(), HegemonGen.problems(g), g.name() + " seed " + seed + " strain " + strain);
                assertTrue(g.hitboxes() <= 32 && g.parts().size() <= Hegemon.MAX_PARTS && g.cores() <= 6);
                assertEquals(-1, g.root().parent());
                assertEquals(HegemonPart.Kind.CORE, g.root().kind());
                for (int i = 1; i < g.parts().size(); i++) assertTrue(g.parts().get(i).parent() < i && g.parts().get(i).parent() >= 0, "parents first");
                assertFalse(g.name().isBlank());
            }
        }
        assertEquals(HegemonGenome.Locomotion.values().length, seen.size(), "every way of moving turns up: " + seen);
        assertTrue(fallbacks < n / 100, "the grammar rarely needs its templates: " + fallbacks + " of " + n);
    }

    @Test
    void aCoreAlwaysComesIntoReach() {
        for (int strain : STRAINS) {
            for (long seed = 1; seed <= 300; seed++) {
                HegemonGenome g = HegemonGen.generate(seed, strain);
                double low = HegemonGen.lowestCore(HegemonPose.at(g, HegemonPose.Act.EXPOSE, 1, seed * 37));
                assertTrue(low <= Hegemon.REACH, g.locomotion() + " core at " + low);
            }
        }
    }

    @Test
    void aStridersFeetStayPlantedAsItKneels() {
        int striders = 0;
        for (long seed = 1; seed <= 200 && striders < 20; seed++) {
            HegemonGenome g = HegemonGen.generate(seed, 250);
            if (g.locomotion() != HegemonGenome.Locomotion.STRIDER) continue;
            striders++;
            List<HegemonPose.Posed> rest = HegemonPose.at(g, HegemonPose.Act.REST, 0, 0), knelt = HegemonPose.at(g, HegemonPose.Act.EXPOSE, 1, 0);
            for (int i = 0; i < g.parts().size(); i++) {
                HegemonPart p = g.parts().get(i);
                if (!p.has(HegemonPart.FOOT)) continue;
                assertEquals(0, rest.get(i).end().sub(knelt.get(i).end()).length(), 1e-6, "the foot stays put");
                assertEquals(0, rest.get(i).end().y(), 1e-3, "on the floor");
                HegemonPose.Posed thigh = knelt.get(p.parent()), shin = knelt.get(i);
                assertEquals(g.parts().get(p.parent()).size(), thigh.end().sub(thigh.at()).length(), 1e-3, "bones keep their length");
                assertEquals(p.size(), shin.end().sub(shin.at()).length(), 1e-3);
            }
        }
        assertTrue(striders > 5);
    }

    @Test
    void nothingIsBilateralOrAFace() {
        for (long seed = 1; seed <= 500; seed++) {
            HegemonGenome g = HegemonGen.generate(seed, 300);
            assertFalse(HegemonGen.faceLike(g));
            assertTrue(g.symmetry() >= 3, "radial, never two-sided");
        }
    }

    @Test
    void packedPartsRoundTrip() {
        for (long seed = 1; seed <= 30; seed++) {
            HegemonGenome g = HegemonGen.generate(seed, 300);
            assertEquals(g.parts(), HegemonGenome.unpackParts(g.packParts()));
        }
    }

    @Test
    void theNumbersFollowThePlan() {
        assertEquals(20, Hegemon.span(100));
        assertEquals(48, Hegemon.span(1000));
        assertEquals(10_500, Hegemon.health(100, 1), 1e-6);
        assertEquals(24, Hegemon.tell(100));
        assertEquals(Hegemon.TELL_FLOOR, Hegemon.tell(10_000));
        assertEquals(2, Hegemon.threats(1, 1));
        assertEquals(4, Hegemon.threats(3, 4));
        assertEquals(32, Hegemon.hitboxes(400));
        assertEquals(6, Hegemon.cores(400));
        assertEquals(3, Hegemon.depth(100));
    }
}
