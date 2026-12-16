package com.jams.relicforge.core;

import com.jams.relicforge.core.city.CitySite;
import com.jams.relicforge.core.dressing.BoxCity;
import com.jams.relicforge.core.dressing.DressRules;
import com.jams.relicforge.core.dressing.Dresser;
import com.jams.relicforge.core.dressing.Growth;
import com.jams.relicforge.core.dressing.Placement;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Outbreak thread G: Bloom dressing plans (anchors, caps, rules, determinism). */
class DressTest {
    static final BoxCity CITY = new BoxCity(96, 7);

    static List<Placement> plan(int sx, int sy, int sz, CitySite s, int stage) {
        return Dresser.plan(CITY, sx, sy, sz, s, stage, 1234L);
    }

    @Test
    void sameInputsSamePlan() {
        assertEquals(plan(32, 0, 32, CitySite.HOME, 2), plan(32, 0, 32, CitySite.HOME, 2));
        assertNotEquals(plan(32, 0, 32, CitySite.HOME, 2), Dresser.plan(CITY, 32, 0, 32, CitySite.HOME, 2, 99L));
    }

    @Test
    void capsHoldEverywhere() {
        for (CitySite s : CitySite.values()) for (int st = 1; st <= 3; st++)
            for (int sx = 0; sx < 96; sx += 16) for (int sy = -16; sy < 32; sy += 16) for (int sz = 0; sz < 96; sz += 16) {
                List<Placement> p = plan(sx, sy, sz, s, st);
                int features = 0, faces = 0;
                for (Placement q : p) {
                    if (q.growth() == Growth.FILM) faces += Integer.bitCount(q.data());
                    else features++;
                }
                // a feature can be up to 3 blocks (gill tiers) but counts once
                long distinctFeatures = p.stream().filter(q -> q.growth() != Growth.FILM && q.growth() != Growth.GILLS).count();
                assertTrue(distinctFeatures <= DressRules.MAX_FEATURES[st], s + " " + st);
                assertTrue(faces <= DressRules.MAX_FILM[st], s + " " + st + " film " + faces);
            }
    }

    @Test
    void growthOnlyInCoveredAirAgainstSupport() {
        for (CitySite s : CitySite.values()) for (int st = 1; st <= 3; st++) {
            LongOpenHashSet cells = new LongOpenHashSet();
            for (int sx = 0; sx < 96; sx += 16) for (int sz = 0; sz < 96; sz += 16) for (int sy = -16; sy < 32; sy += 16)
                for (Placement p : plan(sx, sy, sz, s, st)) {
                    for (int[] c : Dresser.cells(p)) {
                        assertTrue(CITY.air(c[0], c[1], c[2]) && CITY.covered(c[0], c[1], c[2]), p.toString());
                        assertTrue(c[0] >= sx && c[0] < sx + 16 && c[1] >= sy && c[1] < sy + 16 && c[2] >= sz && c[2] < sz + 16, "left its section " + p);
                        assertTrue(cells.add(Dresser.key(c[0], c[1], c[2])), "two growths in one cell " + p);
                    }
                    switch (p.growth()) {
                        case FILM -> {
                            for (int f = 0; f < 6; f++) if ((p.data() & 1 << f) != 0) {
                                int[] d = Placement.DIR[f];
                                assertTrue(CITY.solid(p.x() + d[0], p.y() + d[1], p.z() + d[2]), "film on air " + p);
                            }
                        }
                        case CAPS, PUFFBALL, STALK, NEST, MOUND, CAP_STAND, TOWERING_CAP, STIPE_PILLAR, SPORE_MINE, SNARE_MAT, CRIER_CAP, TRIPSTRAND ->
                                assertTrue(CITY.solid(p.x(), p.y() - 1, p.z()), p.toString());
                        case CURTAIN, VEIL, LANTERNS -> assertTrue(CITY.solid(p.x(), p.y() + 1, p.z()), p.toString());
                        case BRACKET, GILLS -> {
                            int[] d = Placement.DIR[p.data()];
                            assertTrue(CITY.solid(p.x() + d[0], p.y(), p.z() + d[2]), p.toString());
                        }
                        case SAC -> assertTrue(CITY.solid(p.x(), p.y() + (p.data() == Placement.UP ? 1 : -1), p.z()), p.toString());
                    }
                }
        }
    }

    @Test
    void sitesGrowTheirOwn() {
        Map<Growth, Integer> hosp = count(CitySite.HOSPITAL, 3), metro = count(CitySite.METRO, 3), home = count(CitySite.HOME, 3);
        Map<Growth, Integer> mil = count(CitySite.MILITARY, 3), ind = count(CitySite.INDUSTRIAL, 3), turned = count(CitySite.HOSPITAL, 1);
        assertTrue(hosp.getOrDefault(Growth.SAC, 0) > 0);
        assertTrue(metro.getOrDefault(Growth.GILLS, 0) > 0 && metro.getOrDefault(Growth.CURTAIN, 0) > 0);
        assertTrue(mil.getOrDefault(Growth.PUFFBALL, 0) > 0);
        assertTrue(ind.getOrDefault(Growth.STALK, 0) > 0);
        assertTrue(home.getOrDefault(Growth.BRACKET, 0) > 0);
        assertEquals(0, home.getOrDefault(Growth.GILLS, 0) + home.getOrDefault(Growth.PUFFBALL, 0) + home.getOrDefault(Growth.STALK, 0));
        assertEquals(0, turned.getOrDefault(Growth.SAC, 0) + turned.getOrDefault(Growth.CURTAIN, 0), "Turned grows no sacs or curtains");
    }

    @Test
    void laterStagesGrowMore() {
        int a = total(CitySite.HOME, 1), b = total(CitySite.HOME, 2), c = total(CitySite.HOME, 3);
        assertTrue(a < b && b < c, a + " " + b + " " + c);
    }

    @Test
    void guardedBlocksAreLeftAlone() {
        BoxCity city = new BoxCity(64, 3);
        List<Placement> before = Dresser.plan(city, 0, 0, 0, CitySite.HOME, 3, 5);
        assertFalse(before.isEmpty());
        for (int x = -1; x < 18; x++) for (int y = -2; y < 18; y++) for (int z = -1; z < 18; z++) city.guarded.add(Dresser.key(x, y, z));
        assertTrue(Dresser.plan(city, 0, 0, 0, CitySite.HOME, 3, 5).isEmpty());
    }

    @Test
    void hallsGrowBigPiecesAndTraps() {
        // the test city's lobby (an open hall 7 high at its first plot) and its storeys, deep in the city
        Map<Growth, Integer> fruiting = new EnumMap<>(Growth.class), turned = new EnumMap<>(Growth.class);
        for (long seed = 1; seed <= 6; seed++)
            for (int sx = 0; sx < 96; sx += 16) for (int sz = 0; sz < 96; sz += 16) for (int sy = -16; sy < 32; sy += 16) {
                for (Placement p : Dresser.plan(CITY, sx, sy, sz, CitySite.OFFICE, 3, seed)) fruiting.merge(p.growth(), 1, Integer::sum);
                for (Placement p : Dresser.plan(CITY, sx, sy, sz, CitySite.OFFICE, 1, seed)) turned.merge(p.growth(), 1, Integer::sum);
            }
        for (Growth g : new Growth[]{Growth.TOWERING_CAP, Growth.STIPE_PILLAR, Growth.LANTERNS, Growth.CAP_STAND, Growth.MOUND,
                Growth.TRIPSTRAND, Growth.SPORE_MINE, Growth.SNARE_MAT, Growth.CRIER_CAP})
            assertTrue(fruiting.getOrDefault(g, 0) > 0, "no " + g + " at Fruiting: " + fruiting);
        assertEquals(0, turned.getOrDefault(Growth.TOWERING_CAP, 0) + turned.getOrDefault(Growth.STIPE_PILLAR, 0)
                + turned.getOrDefault(Growth.LANTERNS, 0) + turned.getOrDefault(Growth.CRIER_CAP, 0), "Turned: stands and mounds only " + turned);
        int trapsLate = 0, trapsEarly = 0;
        for (Growth g : Growth.values()) if (g.trap()) {
            trapsLate += fruiting.getOrDefault(g, 0);
            trapsEarly += turned.getOrDefault(g, 0);
        }
        assertTrue(trapsLate > trapsEarly * 2, "more traps deeper in: " + trapsEarly + " -> " + trapsLate);
    }

    @Test
    void bigPiecesStandInOpenRoomsAndTrapsHoldTheirCaps() {
        for (int st = 1; st <= 3; st++)
            for (int sx = 0; sx < 96; sx += 16) for (int sz = 0; sz < 96; sz += 16) for (int sy = -16; sy < 32; sy += 16) {
                List<Placement> p = Dresser.plan(CITY, sx, sy, sz, CitySite.HOME, st, 77);
                int traps = 0;
                for (Placement q : p) {
                    if (q.growth().trap()) traps++;
                    switch (q.growth()) {
                        case TOWERING_CAP, STIPE_PILLAR -> {
                            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                                assertTrue(CITY.air(q.x() + dx, q.y(), q.z() + dz), "crowded " + q);
                            if (q.growth() == Growth.STIPE_PILLAR) assertTrue(CITY.solid(q.x(), q.y() + q.data(), q.z()), "pillar short of the ceiling " + q);
                        }
                        case TRIPSTRAND -> {
                            boolean x = CITY.solid(q.x() - 1, q.y(), q.z()) && CITY.solid(q.x() + 1, q.y(), q.z());
                            boolean z = CITY.solid(q.x(), q.y(), q.z() - 1) && CITY.solid(q.x(), q.y(), q.z() + 1);
                            assertTrue(q.data() == 0 ? x : z, "tripstrand not across a doorway " + q);
                        }
                        default -> {}
                    }
                }
                assertTrue(traps <= DressRules.MAX_TRAPS[st], "traps " + traps);
            }
    }

    @Test
    void keysRoundTrip() {
        for (int[] c : new int[][] {{0, 0, 0}, {-30000000, -2048, 29999999}, {12345, 319, -54321}, {-1, -1, -1}}) {
            long k = Dresser.key(c[0], c[1], c[2]);
            assertEquals(c[0], Dresser.unX(k));
            assertEquals(c[1], Dresser.unY(k));
            assertEquals(c[2], Dresser.unZ(k));
        }
    }

    static Map<Growth, Integer> count(CitySite s, int st) {
        Map<Growth, Integer> m = new EnumMap<>(Growth.class);
        for (int sx = 0; sx < 96; sx += 16) for (int sz = 0; sz < 96; sz += 16) for (int sy = -16; sy < 32; sy += 16)
            for (Placement p : plan(sx, sy, sz, s, st)) m.merge(p.growth(), 1, Integer::sum);
        return m;
    }

    static int total(CitySite s, int st) {
        return count(s, st).values().stream().mapToInt(Integer::intValue).sum();
    }
}
