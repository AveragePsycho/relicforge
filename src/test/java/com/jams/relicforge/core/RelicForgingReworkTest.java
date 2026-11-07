package com.jams.relicforge.core;

import com.jams.relicforge.core.fusion.FusionOdds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.Matrix;
import com.jams.relicforge.core.workshop.Mold;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.StationLevel;
import com.jams.relicforge.core.workshop.Twist;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The relic half of the forging rework: fusion bloom odds, matrices, the relic cast's twists and the kiln's cap. */
class RelicForgingReworkTest {
    private static final Rarity R = Rarity.RARE, U = Rarity.UNCOMMON, C = Rarity.COMMON;

    @Test
    void onlyTwoOrMoreCountedRelicsReachForTheNextRank() {
        assertEquals(1, FusionOdds.weight(List.of(R, U)));
        assertEquals(R, FusionOdds.ceiling(List.of(R, U)));
        assertEquals(2, FusionOdds.weight(List.of(R, U, U)));       // two a rank below count as one
        assertEquals(Rarity.FABLED, FusionOdds.ceiling(List.of(R, U, U)));
        assertEquals(2, FusionOdds.weight(List.of(R, R, C, C)));    // two ranks below count nothing
        assertEquals(4, FusionOdds.weight(List.of(R, R, R, R, U)));
    }

    @Test
    void kinshipBands() {
        Set<String> a = Set.of("delivery:projectile", "element:fire", "role:damage", "payload:burn");
        Set<String> b = Set.of("delivery:projectile", "element:fire", "role:damage", "payload:slow");
        Set<String> c = Set.of("delivery:area", "element:ice", "role:control");
        assertEquals(0.6, FusionOdds.alike(a, b), 1e-9);
        assertEquals(0, FusionOdds.alike(a, c), 1e-9);
        assertEquals(0, FusionOdds.alike(Set.of(), Set.of()), 1e-9);
        assertEquals(FusionOdds.Band.AKIN, FusionOdds.band(FusionOdds.kinship(List.of(a, b))));
        assertEquals(FusionOdds.Band.KINDRED, FusionOdds.band(FusionOdds.kinship(List.of(a, a, a))));
        assertEquals(FusionOdds.Band.UNLIKE, FusionOdds.band(FusionOdds.kinship(List.of(a, c))));
        assertEquals(FusionOdds.Band.AKIN, FusionOdds.band(0.25));
        assertEquals(FusionOdds.Band.AKIN, FusionOdds.band(0.6));
    }

    @Test
    void oddsGrowWithCountAndKinship() {
        assertEquals(0, FusionOdds.chance(1, FusionOdds.Band.KINDRED, R), 1e-9);
        assertEquals(0.05, FusionOdds.chance(2, FusionOdds.Band.UNLIKE, R), 1e-9);
        assertEquals(0.30, FusionOdds.chance(2, FusionOdds.Band.KINDRED, R), 1e-9);
        assertEquals(0.85, FusionOdds.chance(4, FusionOdds.Band.KINDRED, R), 1e-9);
        assertEquals(1.0, FusionOdds.chance(5, FusionOdds.Band.KINDRED, R), 1e-9);
        assertEquals(1.0, FusionOdds.chance(7, FusionOdds.Band.KINDRED, R), 1e-9); // more than five counts as five
        // Fabled: three quarters, five kindred stay sure; Mythic: half, never sure.
        assertEquals(0.75 * 0.30, FusionOdds.chance(2, FusionOdds.Band.KINDRED, Rarity.FABLED), 1e-9);
        assertEquals(1.0, FusionOdds.chance(5, FusionOdds.Band.KINDRED, Rarity.FABLED), 1e-9);
        assertEquals(0.5, FusionOdds.chance(5, FusionOdds.Band.KINDRED, Rarity.MYTHIC), 1e-9);
        for (FusionOdds.Band b : FusionOdds.Band.values())
            for (int n = 2; n < 5; n++) assertTrue(FusionOdds.chance(n + 1, b, R) > FusionOdds.chance(n, b, R));
    }

    @Test
    void matrixPatternsAndProfiles() {
        assertEquals("projectile", Matrix.fromPattern(Matrix.pattern("projectile")));
        assertNull(Matrix.fromPattern("matrix:nonsense"));
        assertNull(Matrix.fromPattern("blueprint:sword"));
        assertEquals("", Matrix.leanOf(Matrix.BLANK));
        assertEquals("zone", Matrix.leanOf("zone"));
        for (String lean : List.of(Matrix.BLANK, "projectile", "area", "touch", "conjured", "channel", "zone", "construct", "dash")) {
            double[] w = Matrix.profile(lean);
            assertEquals(Mold.COLUMNS, w.length);
            for (double x : w) assertTrue(x >= 0.08 && x <= 0.95, lean);
            assertArrayEquals(w, Matrix.profile(lean), 0); // client and server agree
        }
        double channel = 0, zone = 0;
        for (double x : Matrix.profile("channel")) channel += x;
        for (double x : Matrix.profile("zone")) zone += x;
        assertTrue(channel < zone);
    }

    @Test
    void relicCastTwistsComeAtTheMeltFirst() {
        for (long seed = 0; seed < 200; seed++) {
            assertTrue(Twist.rollRelicCast(seed, Rarity.RARE, 3).isEmpty());
            Map<Stage, Twist> fabled = Twist.rollRelicCast(seed, Rarity.FABLED, 3);
            assertEquals(Set.of(Stage.CAST), fabled.keySet());
            assertTrue(Twist.wheel(Stage.HEAT).contains(fabled.get(Stage.CAST)));
            assertEquals(fabled.get(Stage.CAST), Twist.relicMelt(seed, Rarity.FABLED));
            Map<Stage, Twist> mythic = Twist.rollRelicCast(seed, Rarity.MYTHIC, 1);
            assertEquals(Set.of(Stage.CAST, Stage.QUENCH), mythic.keySet()); // one element: no altar
        }
    }

    @Test
    void theKilnCapsTheRank() {
        assertEquals(Rarity.UNCOMMON, StationLevel.relicCap(1));
        assertEquals(Rarity.RARE, StationLevel.relicCap(2));
        assertEquals(Rarity.FABLED, StationLevel.relicCap(4));
        assertEquals(Rarity.MYTHIC, StationLevel.relicCap(5));
        assertEquals(List.of(Stage.CAST, Stage.RESONANCE, Stage.QUENCH, Stage.FACET, Stage.INSCRIBE), Stage.RELIC_ORDER);
    }
}
