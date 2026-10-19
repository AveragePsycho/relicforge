package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.nav.MapMotif;
import com.jams.relicforge.core.nav.MinimapRules;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.Roles;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf386: the minimap boon, its map motifs, how they roll, and the map's geometry. */
class MinimapTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static final Map<Rarity, List<RelicGenome>> PASSIVES = new EnumMap<>(Rarity.class);

    /** Pure passives of that rank, rolled once (passives and minimaps three times likelier, so plenty of both). */
    private static synchronized List<RelicGenome> passives(Rarity r) {
        return PASSIVES.computeIfAbsent(r, rank -> {
            RelicGenerator gen = new RelicGenerator(DefaultAxisPool.create());
            List<RelicGenome> out = new ArrayList<>();
            for (long seed = 0; seed < 3000; seed++) {
                RelicGenome g = gen.generate(rank, Seeds.mix(seed * 31 + 7), Set.of(Roles.PASSIVE, MapMotif.TAG));
                if (!g.hasDelivery()) out.add(g);
            }
            return out;
        });
    }

    @Test
    void everyMapMotifIsInThePoolAndNeedsTheMinimap() {
        for (MapMotif m : MapMotif.values()) {
            var e = pool.require(AxisType.MOTIF, m.id);
            assertEquals(Set.of(MapMotif.TAG), e.requiresAny(), m.id);
            assertTrue(e.provides().contains(Roles.BOON_MOTIF), m.id);
        }
        assertTrue(pool.require(AxisType.BOON, "minimap").provides().contains(MapMotif.TAG));
    }

    @Test
    void minimapsRollMapMotifsAndOtherPassivesNone() {
        Set<String> seen = new HashSet<>();
        int minimaps = 0;
        for (Rarity r : Rarity.values()) {
            for (RelicGenome g : passives(r)) {
                assertNull(CoreTestSupport.firstIncoherence(pool, g), g.toString());
                if (!g.boon().equals("minimap")) {
                    assertTrue(g.motifs().isEmpty(), "a " + g.boon() + " passive with motifs: " + g);
                    continue;
                }
                minimaps++;
                assertEquals(Roles.boonMotifSlots(r), g.motifs().size(), "a minimap fills its motif slots: " + g);
                for (String m : g.motifs()) {
                    MapMotif mm = MapMotif.byId(m);
                    assertNotNull(mm, m);
                    assertTrue(r.atLeast(mm.minRarity), m + " below its rank");
                    seen.add(m);
                }
            }
        }
        assertTrue(minimaps > 20, "minimaps roll: " + minimaps);
        for (MapMotif m : MapMotif.values()) assertTrue(seen.contains(m.id), m.id + " never rolled");
    }

    @Test
    void aMinimapsShiftsOnlyAddMapMotifs() {
        boolean added = false;
        for (RelicGenome g : passives(Rarity.COMMON)) {
            if (!g.boon().equals("minimap")) {
                for (Mutation m : g.dormant()) assertNotEquals(Mutation.Kind.ADD_ENTRY, m.kind(), "only a minimap passive gains entries: " + g);
                continue;
            }
            for (Mutation m : g.dormant()) {
                if (m.kind() != Mutation.Kind.ADD_ENTRY) continue;
                assertEquals(AxisType.MOTIF, m.axis());
                assertNotNull(MapMotif.byId(m.entryId()), m.entryId());
                assertFalse(g.motifs().contains(m.entryId()), "a shift adds a motif it doesn't have");
                added = true;
            }
        }
        assertTrue(added, "some minimap gains a motif as it levels");
    }

    @Test
    void fusingMinimapsKeepsTheirMotifs() {
        List<RelicGenome> maps = new ArrayList<>();
        for (RelicGenome g : passives(Rarity.UNCOMMON)) if (g.boon().equals("minimap") && maps.size() < 2) maps.add(g);
        assertEquals(2, maps.size());
        Fusion fusion = new Fusion(pool);
        for (long salt = 0; salt < 40; salt++) {
            RelicGenome out = fusion.fuse(maps, salt);
            assertNull(CoreTestSupport.firstIncoherence(pool, out), out.toString());
            if (out.boon().equals("minimap") && !out.hasDelivery()) {
                assertFalse(out.motifs().isEmpty());
                for (String m : out.motifs()) assertNotNull(MapMotif.byId(m), m);
            }
        }
    }

    @Test
    void aStrayMotifOnAPurePassiveIsIncoherent() {
        RelicGenome good = null;
        for (RelicGenome g : passives(Rarity.RARE)) if (g.boon().equals("minimap")) good = g;
        assertNotNull(good);
        List<String> stray = new ArrayList<>(good.motifs());
        stray.set(0, "chain_reaction");
        RelicGenome bad = new RelicGenome(good.seed(), good.rarity(), good.level(), good.potency(), good.delivery(), good.form(),
                good.payloads(), stray, good.modifiers(), good.elements(), good.dormant(), good.lineage(), good.name(), good.roles(),
                good.trigger(), good.boon(), good.signature(), good.rank());
        assertNotNull(CoreTestSupport.firstIncoherence(pool, bad));
    }

    @Test
    void horizonsDoublesTheLandShown() {
        assertEquals(40, MinimapRules.radius(40, List.of(MapMotif.WATCH)), 1e-9);
        assertEquals(80, MinimapRules.radius(40, List.of(MapMotif.HORIZONS)), 1e-9);
    }

    @Test
    void theHelmPutsTheWayYouFaceUp() {
        for (double yaw = -180; yaw <= 180; yaw += 15) {
            double r = Math.toRadians(yaw);
            double[] ahead = MinimapRules.toScreen(-Math.sin(r) * 10, Math.cos(r) * 10, MinimapRules.turn(yaw, true), 1);
            assertEquals(0, ahead[0], 1e-6, "yaw " + yaw);
            assertEquals(-10, ahead[1], 1e-6, "yaw " + yaw);
        }
        // North up without it: north is up and east is right.
        double[] north = MinimapRules.toScreen(0, -5, MinimapRules.turn(37, false), 2);
        assertArrayEquals(new double[] {0, -10}, north, 1e-9);
        double[] east = MinimapRules.toScreen(5, 0, 0, 2);
        assertArrayEquals(new double[] {10, 0}, east, 1e-9);
    }

    @Test
    void farMarksSitOnTheRim() {
        double[] in = MinimapRules.rim(10, -5, 40);
        assertArrayEquals(new double[] {10, -5, 0}, in, 1e-9);
        double[] out = MinimapRules.rim(200, -100, 40);
        assertEquals(40, out[0], 1e-9);
        assertEquals(-20, out[1], 1e-9);
        assertEquals(1, out[2], 1e-9);
    }

    @Test
    void facingNamesTheEightWays() {
        assertEquals(0, MinimapRules.facing(180));   // north
        assertEquals(2, MinimapRules.facing(-90));   // east
        assertEquals(4, MinimapRules.facing(0));     // south
        assertEquals(6, MinimapRules.facing(90));    // west
        assertEquals(7, MinimapRules.facing(135));   // north-west
    }

    @Test
    void warningSeesWhatsBehindYouNotAhead() {
        // Facing south (yaw 0): something to the south is ahead, something to the north behind.
        assertFalse(MinimapRules.behind(0, 6, 0));
        assertTrue(MinimapRules.behind(0, -6, 0));
        assertFalse(MinimapRules.behind(0, -30, 0), "too far to warn of");
    }

    @Test
    void footstepsAreSpacedForgottenAndBrokenByJumps() {
        MinimapRules.Footsteps f = new MinimapRules.Footsteps();
        for (int i = 0; i <= 20; i++) f.walk(i * 0.5, 0, i);
        assertEquals(6, f.steps().size(), "a step every 2 blocks over 10 blocks");
        f.walk(500, 0, 30);
        assertEquals(1, f.steps().size(), "a gate jump starts a new trail");
        f.walk(503, 0, 30 + MinimapRules.STEP_TICKS + 1);
        assertEquals(1, f.steps().size(), "old steps are forgotten");
        assertEquals(1.0, MinimapRules.Footsteps.fade(f.steps().get(0), 30 + MinimapRules.STEP_TICKS + 1), 1e-9);
    }

    @Test
    void reliefLightsSlopesFacingNorthAndContoursRunAlongSteps() {
        assertTrue(MinimapRules.relief(70, 68) > MinimapRules.relief(70, 70));
        assertTrue(MinimapRules.relief(70, 70) > MinimapRules.relief(68, 70));
        assertTrue(MinimapRules.contour(68, 67, 68));
        assertFalse(MinimapRules.contour(65, 66, 64));
    }
}
