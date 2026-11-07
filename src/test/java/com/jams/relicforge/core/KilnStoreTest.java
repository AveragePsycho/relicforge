package com.jams.relicforge.core;

import com.jams.relicforge.core.workshop.KilnStore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** rf769: the kiln's store melts what's fed while it burns, keeps it, and gives it up only whole. */
class KilnStoreTest {
    private static final KilnStore.Feed IRON = new KilnStore.Feed("iron", "minecraft:iron_ingot", 1, 1);

    @Test
    void itMeltsOnlyWhileItBurns() {
        KilnStore k = new KilnStore();
        k.queue.add(IRON);
        int t = KilnStore.meltTicks(1, false);
        for (int i = 0; i < t * 2; i++) assertFalse(k.tick(i, 1), "no fuel, no melt");
        k.burn = t;
        boolean melted = false;
        for (int i = 0; i < t; i++) melted |= k.tick(i, 1);
        assertTrue(melted);
        assertEquals(Map.of("iron", 1), k.molten);
        assertEquals(0, k.burn);
    }

    @Test
    void stokingIsFasterAndPurer() {
        assertEquals(KilnStore.meltTicks(1, false) / 2, KilnStore.meltTicks(1, true));
        assertTrue(KilnStore.meltTicks(5, false) < KilnStore.meltTicks(1, false));
        KilnStore k = new KilnStore();
        k.burn = 10_000;
        k.stokedUntil = Long.MAX_VALUE;
        k.queue.add(IRON);
        for (int i = 0; i < 200 && k.units() == 0; i++) k.tick(i, 1);
        assertEquals(KilnStore.STOKED, k.purity, 1e-9);
    }

    @Test
    void itRespectsCapacityAndHeat() {
        KilnStore k = new KilnStore();
        assertFalse(k.accepts(new KilnStore.Feed("netherite", "x", 1, 5), 10, 3), "too cold");
        for (int i = 0; i < 4; i++) k.queue.add(IRON);
        assertTrue(k.accepts(IRON, 5, 3));
        k.queue.add(IRON);
        assertFalse(k.accepts(IRON, 5, 3), "full");
    }

    @Test
    void takingIsAllOrNothingAndItSaves() {
        KilnStore k = new KilnStore();
        k.molten.put("iron", 4);
        k.icons.put("iron", "minecraft:iron_ingot");
        k.queue.add(IRON);
        assertFalse(k.take(Map.of("iron", 5)));
        assertEquals(4, k.units());
        KilnStore copy = new KilnStore();
        copy.decode(k.encodeMolten(), k.encodeQueue());
        assertEquals(k.molten, copy.molten);
        assertEquals(List.copyOf(k.queue), List.copyOf(copy.queue));
        assertTrue(k.take(Map.of("iron", 4)));
        assertEquals(0, k.units());
        k.putBack(Map.of("iron", 4), Map.of("iron", "minecraft:iron_ingot"));
        assertEquals(4, k.units());
    }

    @Test
    void onlyLavaMeltsTheHottestMetalAndFaster() {
        KilnStore.Feed mythril = new KilnStore.Feed("mythril", "x", 1, KilnStore.LAVA_HEAT);
        KilnStore k = new KilnStore();
        k.burn = 10_000;
        k.queue.add(mythril);
        for (int i = 0; i < 500; i++) assertFalse(k.tick(i, 1), "a coal fire leaves it waiting");
        assertEquals(10_000, k.burn, "and burns nothing while it waits");
        k.lava = 5_000;
        assertTrue(k.hot());
        int t = KilnStore.meltTicks(1, false, true);
        assertTrue(t < KilnStore.meltTicks(1, false));
        boolean melted = false;
        for (int i = 0; i < t; i++) melted |= k.tick(i, 1);
        assertTrue(melted);
        assertEquals(5_000 - t, k.lava, "lava burns first");
    }

    @Test
    void ductsQuickenItAndTheFaucetTurnsTheLayers() {
        KilnStore one = new KilnStore(), three = new KilnStore();
        one.burn = three.burn = 10_000;
        one.queue.add(IRON);
        three.queue.add(IRON);
        int a = 0, b = 0;
        while (!one.tick(a, 1)) a++;
        while (!three.tick(b, 1, 1 + 2 * KilnStore.DUCT_PACE)) b++;
        assertTrue(b < a / 1.8, "two attached kilns melt twice as fast: " + a + " vs " + b);
        KilnStore k = new KilnStore();
        k.molten.put("iron", 2);
        k.molten.put("gold", 3);
        assertEquals("iron", k.bottom());
        k.turn();
        assertEquals("gold", k.bottom());
        assertEquals(5, k.units());
    }
}
