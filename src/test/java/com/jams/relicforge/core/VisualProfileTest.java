package com.jams.relicforge.core;

import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.VisualProfile;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class VisualProfileTest {

    @Test
    void hsvRoundTrips() {
        for (int rgb : new int[]{0x3FA9F5, 0xFF6A2B, 0xBDEBFF, 0x000000, 0xFFFFFF, 0x5B4A8A}) {
            float[] hsv = ColorMath.toHsv(rgb);
            int back = ColorMath.fromHsv(hsv[0], hsv[1], hsv[2]);
            for (int shift : new int[]{16, 8, 0}) {
                assertTrue(Math.abs(((rgb >> shift) & 0xFF) - ((back >> shift) & 0xFF)) <= 1,
                        Integer.toHexString(rgb) + " -> " + Integer.toHexString(back));
            }
        }
    }

    @Test
    void deterministicAndVaried() {
        assertEquals(VisualProfile.of(7, List.of("fire"), "bolt", 2), VisualProfile.of(7, List.of("fire"), "bolt", 2));
        Set<Integer> primaries = new HashSet<>();
        for (long s = 0; s < 200; s++) primaries.add(VisualProfile.of(s, List.of("water"), "bolt", 1).primary());
        assertTrue(primaries.size() > 50, "two water relics should rarely look identical");
    }

    @Test
    void elementsShapeMotion() {
        Map<VisualProfile.Motion, Integer> ice = new EnumMap<>(VisualProfile.Motion.class);
        for (long s = 0; s < 1000; s++) ice.merge(VisualProfile.of(s, List.of("ice"), "bolt", 1).motion(), 1, Integer::sum);
        assertTrue(ice.get(VisualProfile.Motion.FRACTURE) > 400, ice.toString());
    }

    @Test
    void secondElementColoursTheSecondary() {
        assertEquals(VisualProfile.elementColor("fire"), VisualProfile.of(3, List.of("water", "fire"), "beam", 3).secondary());
    }

    @Test
    void densityClimbsWithRarity() {
        for (long s = 0; s < 200; s++) {
            float prev = 0;
            for (int tier = 0; tier < 5; tier++) {
                // Compare tier averages rather than single rolls, since each roll has +/- jitter.
                float sum = 0;
                for (long k = 0; k < 20; k++) sum += VisualProfile.of(s * 31 + k, List.of("fire"), "bolt", tier).density();
                float avg = sum / 20;
                assertTrue(avg > prev, "tier " + tier + " avg " + avg + " <= " + prev);
                prev = avg;
            }
        }
        assertTrue(VisualProfile.of(1, List.of("fire"), "bolt", 0).density() >= 1.6f, "common relics are denser than before");
    }

    @Test
    void valuesInRange() {
        for (long s = 0; s < 500; s++) {
            for (int tier = 0; tier < 5; tier++) {
                VisualProfile v = VisualProfile.of(s, List.of("void", "blood"), "aura", tier);
                assertTrue(v.scale() > 0.05 && v.scale() < 0.5);
                assertTrue(v.lifetime() >= 10 && v.lifetime() <= 40);
                assertTrue(v.glow() > 0 && v.glow() <= 1);
                assertTrue(v.sparkle() >= 0 && v.sparkle() <= 1);
            }
        }
    }
}
