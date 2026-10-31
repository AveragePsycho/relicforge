package com.jams.relicforge.core;

import com.jams.relicforge.core.leaf.Echo;
import com.jams.relicforge.core.leaf.LeafBook;
import com.jams.relicforge.core.leaf.Leaves;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.stats.Assimilation;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** New Leaf: the page rules (penalty, cap, offers) and the book. */
class NewLeafTest {
    @Test
    void penaltyIsThirtyPercentPerPageLinearAndCapped() {
        assertEquals(1.0, Leaves.xpFactor(0), 1e-9);
        assertEquals(1 / 1.3, Leaves.xpFactor(1), 1e-9);
        assertEquals(1 / 2.5, Leaves.xpFactor(5), 1e-9);
        assertEquals(Leaves.xpFactor(5), Leaves.xpFactor(9), 1e-9);
        assertEquals(150, Leaves.penaltyPercent(5));
        // Reaching 60 again after two pages takes 1.6x the XP.
        long need = Assimilation.totalFor(60);
        assertEquals(need * 1.6, need / Leaves.xpFactor(2), need * 1e-6);
        assertEquals(1, Leaves.afterPenalty(1, 5)); // a deed still counts for something
        assertEquals(0, Leaves.afterPenalty(0, 2));
    }

    @Test
    void pagesTurnOnlyAtSixtyAndAtMostFive() {
        assertFalse(Leaves.canTurn(59, 0));
        assertTrue(Leaves.canTurn(60, 0));
        assertTrue(Leaves.canTurn(60, 4));
        assertFalse(Leaves.canTurn(60, 5));
    }

    @Test
    void paragonWidensTheOffer() {
        long sixty = Assimilation.totalFor(60);
        assertEquals(0, Leaves.paragon(sixty));
        assertEquals(3, Leaves.paragon(sixty + 3 * 40_000L));
        assertEquals(3, Leaves.offerCount(0));
        assertEquals(4, Leaves.offerCount(3));
        assertEquals(6, Leaves.offerCount(50));
    }

    @Test
    void offersAreStableDistinctAndSkipHeldEchoes() {
        List<Echo> a = Leaves.offers(42, 1, List.of(Echo.MENTOR), new int[6], 4);
        assertEquals(a, Leaves.offers(42, 1, List.of(Echo.MENTOR), new int[6], 4));
        assertEquals(4, new HashSet<>(a).size());
        assertFalse(a.contains(Echo.MENTOR));
        assertEquals(Echo.values().length - 1, Leaves.offers(7, 0, List.of(Echo.MENTOR), null, 99).size());
    }

    @Test
    void aRunsLeaningWeightsItsFamily() {
        int[] craft = new int[Echo.Family.values().length];
        craft[Echo.Family.CRAFT.ordinal()] = 100;
        int leaned = 0, plain = 0;
        for (long seed = 0; seed < 400; seed++) {
            for (Echo e : Leaves.offers(seed, 0, List.of(), craft, 3)) if (e.family == Echo.Family.CRAFT) leaned++;
            for (Echo e : Leaves.offers(seed, 0, List.of(), null, 3)) if (e.family == Echo.Family.CRAFT) plain++;
        }
        assertTrue(leaned > plain * 1.5, leaned + " vs " + plain);
    }

    @Test
    void theBookKeepsPagesPathAndEchoes() {
        LeafBook b = new LeafBook();
        assertNull(b.path());
        b.lean(Echo.Family.KIN, 5);
        LeafBook.Page p = b.turn(Path.BLOODCASTER, Echo.STEADY_HAND, 2, 10);
        assertEquals(1, p.number());
        assertEquals(Path.BLOODCASTER, b.path());
        assertEquals(0, b.tally()[Echo.Family.KIN.ordinal()]); // a fresh run leans nowhere yet
        b.turn(null, null, 0, 20);
        assertEquals(Path.UNBOUND, b.path());
        assertEquals(2, b.leaves());
        assertEquals(List.of(Echo.STEADY_HAND), b.echoes());
        assertEquals(Set.of(Path.BLOODCASTER, Path.UNBOUND), b.walked());
        LeafBook copy = new LeafBook();
        copy.copyFrom(b);
        assertEquals(b.pages(), copy.pages());
        assertEquals(Path.UNBOUND, copy.path());
    }

    @Test
    void romanNumerals() {
        assertEquals("I", Leaves.roman(1));
        assertEquals("IV", Leaves.roman(4));
        assertEquals("V", Leaves.roman(5));
        assertEquals("", Leaves.roman(0));
    }

    @Test
    void pathNumbersStayInBounds() {
        assertEquals(0, com.jams.relicforge.core.leaf.PathRules.feralFist(0), 1e-9);
        assertEquals(com.jams.relicforge.core.leaf.PathRules.FERAL_FIST_MAX, com.jams.relicforge.core.leaf.PathRules.feralFist(500), 1e-9);
        assertEquals(1.0, com.jams.relicforge.core.leaf.PathRules.huntPower(99), 1e-9); // never past a full cast
        assertTrue(com.jams.relicforge.core.leaf.PathRules.huntHealth(5) > com.jams.relicforge.core.leaf.PathRules.huntHealth(0));
        assertEquals(com.jams.relicforge.core.leaf.PathRules.huntHealth(5), com.jams.relicforge.core.leaf.PathRules.huntHealth(50), 1e-9);
        assertEquals(0.6, com.jams.relicforge.core.leaf.PathRules.ironArt(0.3), 1e-9);
        assertEquals(1.0, com.jams.relicforge.core.leaf.PathRules.ironArt(0.8), 1e-9);
        assertEquals(0, com.jams.relicforge.core.leaf.PathRules.ironArt(0), 1e-9);
    }

    @Test
    void deepInkwellScalesTheFundAndManyNamesAddsASlot() {
        assertEquals(com.jams.relicforge.core.research.Fund.capacity(10) * 1.3, com.jams.relicforge.core.research.Fund.capacity(10, 1.3), 1e-9);
        assertEquals(com.jams.relicforge.core.research.Fund.capacity(10, 1.3),
                com.jams.relicforge.core.research.Fund.refilled(0, 10 * com.jams.relicforge.core.research.Fund.DAY, 10, 1.3), 1e-9);
        assertEquals(com.jams.relicforge.core.research.Dossier.slots(0) + 1, com.jams.relicforge.core.research.Dossier.slots(0, 1));
    }

    /** Vanilla attribute math: (base + flats) x (1 + base shares) x (1 + total share). */
    private static double attr(double flats, double baseShare, double totalShare) {
        return Math.max(0, (20 + flats) * (1 + baseShare) * (1 + totalShare));
    }

    @Test
    void bloodcasterPoolSitsOnHealthWhateverIntellect() {
        double target = com.jams.relicforge.core.leaf.PathRules.bloodPool(20);
        assertEquals(57, target, 1e-9);
        // A Title's +8% Mana (total share) and a 10% relic reserve, at 0 to 50 points of Intellect (+4 Mana each).
        for (double[] shares : new double[][] {{0, 0}, {0, 0.08}, {0, -0.1}, {0.15, 0.08}}) {
            for (int intellect = 0; intellect <= 50; intellect += 5) {
                double flats = intellect * 4.0;
                double x = com.jams.relicforge.core.leaf.PathRules.bloodOffset(target,
                        attr(flats, shares[0], shares[1]), attr(flats + 1, shares[0], shares[1]));
                assertEquals(target, attr(flats + x, shares[0], shares[1]), 1e-6, "intellect " + intellect);
            }
        }
        // The old flat "health minus the rest" fell further short with each point under a Title (the bug).
        double old0 = attr(0 + (target - attr(0, 0, 0.08)), 0, 0.08), old50 = attr(200 + (target - attr(200, 0, 0.08)), 0, 0.08);
        assertTrue(old50 < old0 - 10);
        assertEquals(0, com.jams.relicforge.core.leaf.PathRules.bloodOffset(57, 0, 0), 1e-9);
    }
}
