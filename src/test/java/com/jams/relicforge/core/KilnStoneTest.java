package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.works.WritStone;
import com.jams.relicforge.core.workshop.KilnStone;
import com.jams.relicforge.core.workshop.KilnStore;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Kiln stones (Jams 2026-11-07, K5-K8 A): wall families give the kiln a quirk; the biggest full, a second at half. */
class KilnStoneTest {
    private static Map<WritStone, Integer> walls(Object... pairs) {
        Map<WritStone, Integer> m = new EnumMap<>(WritStone.class);
        for (int i = 0; i < pairs.length; i += 2) m.put((WritStone) pairs[i], (Integer) pairs[i + 1]);
        return m;
    }

    @Test
    void plainStoneDoesNothing() {
        KilnStone.Mix mix = KilnStone.mix(walls(WritStone.PLAIN, 40), 40);
        assertEquals(KilnStone.Quirk.PLAIN, mix.quirk());
    }

    @Test
    void theBiggestFamilyCountsFullAndASecondQuarterHalf() {
        KilnStone.Mix mix = KilnStone.mix(walls(WritStone.GRANITE, 28, WritStone.BRICKS, 12), 40);
        assertEquals(WritStone.GRANITE, mix.lead());
        assertEquals(1.25, mix.quirk().pace(), 1e-9);
        assertEquals(1.25, mix.quirk().stoke(), 1e-9, "firebrick at half: a pump 25% longer");
        // Under a quarter is trim.
        KilnStone.Mix trim = KilnStone.mix(walls(WritStone.GRANITE, 32, WritStone.BRICKS, 8), 40);
        assertEquals(1.0, trim.quirk().stoke(), 1e-9);
        assertEquals(0.0, trim.shares().get(1).weight());
    }

    @Test
    void redNetherBricksAreNetherBricksAndPurpurIsEndStone() {
        KilnStone.Mix mix = KilnStone.mix(walls(WritStone.NETHER_BRICKS, 10, WritStone.RED_NETHER_BRICKS, 10), 20);
        assertEquals(1, mix.shares().size());
        assertEquals(2.0, mix.quirk().stoke(), 1e-9);
        assertEquals(1.5, KilnStone.mix(walls(WritStone.PURPUR, 20), 20).quirk().room(), 1e-9);
    }

    @Test
    void weatheredCopperIsHalfCopper() {
        assertEquals(2.0, KilnStone.mix(walls(WritStone.COPPER, 20), 20).quirk().duct(), 1e-9);
        assertEquals(1.5, KilnStone.mix(walls(WritStone.WEATHERED_COPPER, 20), 20).quirk().duct(), 1e-9);
    }

    @Test
    void sandstoneRunsAStepCoolerButOnlyInFull() {
        assertEquals(-1, KilnStone.mix(walls(WritStone.SANDSTONE, 20), 20).quirk().heat());
        assertEquals(0, KilnStone.mix(walls(WritStone.PLAIN, 12, WritStone.SANDSTONE, 8), 20).quirk().heat());
    }

    @Test
    void purityFollowsTheStone() {
        KilnStone.Quirk magma = KilnStone.of(WritStone.MAGMA);
        assertEquals(KilnStore.COLD + 0.15, KilnStone.purity(magma, false, false), 1e-9, "magma is never cold");
        assertEquals(KilnStore.STOKED, KilnStone.purity(magma, true, false), 1e-9);
        KilnStone.Quirk amethyst = KilnStone.of(WritStone.AMETHYST);
        assertTrue(KilnStone.purity(amethyst, true, true) > KilnStone.purity(amethyst, true, false));
    }

    private static KilnStore fed(int units) {
        KilnStore k = new KilnStore();
        for (int i = 0; i < units; i++) k.queue.add(new KilnStore.Feed("iron", "minecraft:iron_ingot", 1, 1));
        return k;
    }

    /** Ticks until {@code units} have melted (or the cap runs out). */
    private static int meltAll(KilnStore k, KilnStone.Quirk q, int units) {
        int t = 0;
        while (k.units() < units && t < 100_000) {
            k.tick(t, 1, 1, q);
            t++;
        }
        return t;
    }

    @Test
    void graniteMeltsFasterAndBurnsMore() {
        KilnStore plain = fed(4), granite = fed(4);
        plain.burn = granite.burn = 10_000;
        int tp = meltAll(plain, KilnStone.Quirk.PLAIN, 4), tg = meltAll(granite, KilnStone.of(WritStone.GRANITE), 4);
        assertTrue(tg < tp, "granite melts faster");
        int usedPlain = 10_000 - plain.burn, usedGranite = 10_000 - granite.burn;
        assertTrue(usedGranite * 1.0 / tg > usedPlain * 1.0 / tp, "and burns more a tick");
    }

    @Test
    void tuffMakesFuelLast() {
        KilnStore k = fed(2);
        k.burn = 10_000;
        int t = meltAll(k, KilnStone.of(WritStone.TUFF), 2);
        assertTrue(10_000 - k.burn < t, "less than a tick of fuel per tick");
    }

    @Test
    void netherrackMeltsWithNoFuelSlowly() {
        KilnStore k = fed(1);
        assertFalse(KilnStone.Quirk.PLAIN.selfFuel() > 0);
        int t = meltAll(k, KilnStone.of(WritStone.NETHERRACK), 1);
        assertEquals(1, k.units());
        assertEquals(0, k.burn);
        assertTrue(t >= KilnStore.MELT_TICKS * 4 - 1, "a quarter pace");
        KilnStore cold = fed(1);
        for (int i = 0; i < 2000; i++) cold.tick(i, 1, 1, KilnStone.Quirk.PLAIN);
        assertEquals(0, cold.units(), "a plain kiln with no fuel melts nothing");
    }

    @Test
    void prismarineSetsCastingsFaster() {
        assertEquals(0.5, KilnStone.setTime(KilnStone.mix(walls(WritStone.DARK_PRISMARINE, 20), 20)), 1e-9);
        assertEquals(0.75, KilnStone.setTime(KilnStone.mix(walls(WritStone.PLAIN, 12, WritStone.PRISMARINE, 8), 20)), 1e-9);
        assertEquals(1.0, KilnStone.setTime(KilnStone.mix(walls(WritStone.GRANITE, 20), 20)), 1e-9);
    }
}
