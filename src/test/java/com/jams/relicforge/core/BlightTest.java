package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.Mutation;
import com.jams.relicforge.core.blight.Rot;
import com.jams.relicforge.core.blight.Strain;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Blight, step 1: strain numbers, mutations, aspects and the rot painted over a skin. */
class BlightTest {

    @Test
    void strainKeepsGrowingWithNoCeiling() {
        for (int s = 0; s < 1000; s++) {
            assertTrue(Strain.health(s + 1) > Strain.health(s), "health at " + s);
            assertTrue(Strain.damage(s + 1) > Strain.damage(s), "damage at " + s);
            assertTrue(Strain.mutations(s + 1) >= Strain.mutations(s));
        }
        assertEquals(1, Strain.health(0), 1e-9);
        assertEquals(6, Strain.health(100), 1e-9, "x6 at strain 100");
        assertEquals(1, Strain.mutations(0));
        assertEquals(Strain.BLIGHTED, Strain.stage(0));
        assertEquals(Strain.DEEP, Strain.stage(Strain.DEEP_FROM));
        assertTrue(Strain.armour(10_000) <= 20);
    }

    @Test
    void mutationsAreDistinctAndStable() {
        for (long seed = 0; seed < 200; seed++) {
            List<Mutation> a = Mutation.roll(seed, 4);
            assertEquals(a, Mutation.roll(seed, 4), "same seed, same mutations");
            assertEquals(4, EnumSet.copyOf(a).size(), "no repeats");
            assertEquals(a.subList(0, 2), Mutation.roll(seed, 2), "more strain adds mutations, keeps the old ones");
        }
        assertEquals(Mutation.values().length, Mutation.roll(1, 99).size());
    }

    @Test
    void aspectsFollowThePlace() {
        assertEquals(Aspect.CINDER, Aspect.of("minecraft:the_nether", 64, false));
        assertEquals(Aspect.VOID, Aspect.of("minecraft:the_end", 64, false));
        assertEquals(Aspect.MANNEQUIN, Aspect.of("relicforge:mall", 64, false));
        assertEquals(Aspect.DROWNED, Aspect.of("minecraft:overworld", 40, true));
        assertEquals(Aspect.ABYSSAL, Aspect.of("minecraft:overworld", -40, false));
        assertEquals(Aspect.HOLLOW, Aspect.of("minecraft:overworld", 10, false));
        assertEquals(Aspect.OVERGROWN, Aspect.of("minecraft:overworld", 80, false));
        assertEquals(Aspect.HOLLOW, Aspect.of("somemod:strange_place", 80, false), "unknown dimensions fall back");
        for (Aspect a : Aspect.values()) assertEquals(a, Aspect.byId(a.id()));
    }

    @Test
    void rotHardensAndLightsMoreWithStage() {
        int w = 64, h = 32;
        int[] skin = new int[w * h];
        for (int i = 0; i < skin.length; i++) skin[i] = 0xFF8B5A2B; // a cow's brown
        for (int i = 0; i < w; i++) skin[i] = 0; // a transparent row stays clear
        int prevSeams = -1;
        double prevDark = -1;
        for (int stage = Strain.INFECTED; stage <= Strain.DEEP; stage++) {
            Rot.Layers l = Rot.paint(skin, w, h, stage, 42);
            int seams = 0;
            double dark = 0;
            for (int i = 0; i < skin.length; i++) {
                if (i < w) {
                    assertEquals(0, l.rot()[i] >>> 24, "transparent skin stays transparent");
                    assertEquals(0, l.seams()[i]);
                    continue;
                }
                assertEquals(0xFF, l.rot()[i] >>> 24);
                if (l.seams()[i] != 0) seams++;
                int c = l.rot()[i];
                dark += 255 - (((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255)) / 3.0;
            }
            assertTrue(seams > prevSeams, "more light at stage " + stage + ": " + seams);
            assertTrue(dark > prevDark, "more chitin at stage " + stage);
            assertTrue(seams < skin.length / 3, "seams stay thin: " + seams);
            prevSeams = seams;
            prevDark = dark;
        }
        Rot.Layers a = Rot.paint(skin, w, h, Strain.BLIGHTED, 7), b = Rot.paint(skin, w, h, Strain.BLIGHTED, 7);
        assertArrayEquals(a.rot(), b.rot(), "deterministic");
    }

    @Test
    void aHiveBeatsInUnison() {
        for (long t = 0; t < 200; t++) {
            double v = Rot.beat(t, 0, 99, 40);
            assertTrue(v >= 0 && v <= 1);
            assertEquals(v, Rot.beat(t + 40, 0, 99, 40), 1e-9, "periodic");
        }
    }
}
