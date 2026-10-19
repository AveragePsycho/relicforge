package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonBoxes;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.HegemonPose;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Part 3, steps 1 and 2: the Hegemon's body grammar, genome, pose and hitboxes. */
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

    /** Strain grows the body and the fight but never past its caps; the tell shortens to its floor. */
    @Test
    void theNumbersGrowWithStrainUpToTheirCaps() {
        for (int strain = Hegemon.MIN_STRAIN; strain < 3000; strain += 10) {
            int next = strain + 10;
            assertTrue(Hegemon.span(next) >= Hegemon.span(strain) && Hegemon.span(strain) <= 48);
            assertTrue(Hegemon.health(next, 1) > Hegemon.health(strain, 1));
            assertTrue(Hegemon.health(strain, 2) > Hegemon.health(strain, 1), "more players, more health");
            assertTrue(Hegemon.hitboxes(next) >= Hegemon.hitboxes(strain) && Hegemon.hitboxes(strain) <= 32);
            assertTrue(Hegemon.cores(next) >= Hegemon.cores(strain) && Hegemon.cores(strain) <= 6);
            assertTrue(Hegemon.depth(next) >= Hegemon.depth(strain));
            assertTrue(Hegemon.tell(next) <= Hegemon.tell(strain) && Hegemon.tell(strain) >= Hegemon.TELL_FLOOR);
        }
        assertEquals(Hegemon.TELL_FLOOR, Hegemon.tell(10_000));
        assertEquals(Hegemon.span(Hegemon.MIN_STRAIN), Hegemon.span(1), "strain below the least counts as the least");
        for (int phase = 1; phase <= 3; phase++) {
            for (int players = 1; players <= 6; players++) {
                assertTrue(Hegemon.threats(phase, players) >= 2 && Hegemon.threats(phase, players) <= 4);
                assertTrue(Hegemon.threats(phase, players + 1) >= Hegemon.threats(phase, players));
            }
        }
        assertTrue(Hegemon.threats(3, 1) > Hegemon.threats(1, 1), "the last phase presses harder");
    }

    @Test
    void itsHitboxesKeepToTheBudgetAndCoverItsCores() {
        for (int strain : STRAINS) {
            for (long seed = 1; seed <= 300; seed++) {
                HegemonGenome g = HegemonGen.generate(seed * 104729, strain);
                int max = Math.min(32, Hegemon.hitboxes(strain));
                for (double t : new double[]{0, 77, 400}) {
                    List<HegemonPose.Posed> posed = HegemonPose.at(g, HegemonPose.Act.REST, 0, t);
                    List<HegemonBoxes.Box> boxes = HegemonBoxes.of(posed, HegemonBoxes.alive(g.parts(), HegemonBoxes.all(g.parts().size())), max);
                    assertTrue(boxes.size() <= max, g.name());
                    assertEquals(g.hitboxes(), boxes.size(), "every part that needs a box gets one: " + g.name());
                    // Every core (not a bud's) has a box round where it's drawn.
                    for (HegemonPose.Posed p : posed) {
                        if (p.part().kind() != HegemonPart.Kind.CORE || p.part().has(HegemonPart.BUDDED)) continue;
                        assertTrue(boxes.stream().anyMatch(b -> b.index() == p.index() && b.a().sub(p.at()).length() < 1e-9), g.name());
                    }
                }
            }
        }
    }

    @Test
    void anyClassCanBeAskedFor() {
        for (HegemonGenome.Locomotion l : HegemonGenome.Locomotion.values()) {
            for (long seed = 1; seed <= 40; seed++) {
                HegemonGenome g = HegemonGen.generate(seed, 150, Aspect.VOID, l);
                assertEquals(l, g.locomotion());
                assertEquals(List.of(), HegemonGen.problems(g), l + " seed " + seed);
            }
        }
    }
}
