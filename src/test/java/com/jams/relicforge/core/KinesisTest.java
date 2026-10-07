package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.kinesis.KinesisRules;
import com.jams.relicforge.core.kinesis.KinesisRules.Material;
import com.jams.relicforge.core.visual.KinesisShape;
import com.jams.relicforge.core.visual.LiquidShape;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Element kinesis (rf99): the delivery, its material, the mass's numbers and its shapes. */
class KinesisTest {

    @Test
    void kinesisIsAHeldDelivery() {
        var pool = DefaultAxisPool.create();
        var entry = pool.get(AxisType.DELIVERY, KinesisRules.DELIVERY);
        assertTrue(entry.isPresent());
        assertTrue(entry.get().provides().contains("channel"), "it's held");
        var demo = com.jams.relicforge.core.explain.DemoRelics.all(pool).stream()
                .filter(d -> d.id().equals("kinesis_earth")).findFirst().orElseThrow();
        assertEquals(CastMode.CHANNEL, CastProfile.of(demo.genome(), pool).mode());
    }

    @Test
    void theLeadElementPicksTheMaterial() {
        assertEquals(Material.WATER, KinesisRules.material(List.of("water", "fire")));
        assertEquals(Material.WATER, KinesisRules.material(List.of("corrosive")));
        assertEquals(Material.MAGMA, KinesisRules.material(List.of("fire")));
        assertEquals(Material.ICE, KinesisRules.material(List.of("ice")));
        assertEquals(Material.BLOOD, KinesisRules.material(List.of("necrotic")));
        assertEquals(Material.EARTH, KinesisRules.material(List.of("psychic", "lightning")), "telekinesis heaves the ground");
        assertEquals(Material.EARTH, KinesisRules.material(List.of()));
        assertTrue(Material.EARTH.solid && Material.ICE.solid);
        assertFalse(Material.WATER.solid || Material.BLOOD.solid || Material.MAGMA.solid);
        for (Material m : Material.values()) assertEquals(m, Material.byIndex(m.ordinal()));
    }

    @Test
    void aBiggerMassHitsHarderAndRarerRelicsHoldMore() {
        for (int r = 1; r < 5; r++) assertTrue(KinesisRules.capacity(r) > KinesisRules.capacity(r - 1));
        assertTrue(KinesisRules.gather(Material.EARTH, 2) > KinesisRules.gather(Material.EARTH, 0));
        assertTrue(KinesisRules.radius(18) > KinesisRules.radius(4));
        assertTrue(KinesisRules.radius(18) < 2, "even a mythic mass stays something you hold, not a hill");
        assertEquals(0.6, KinesisRules.hurlShare(0), 1e-9);
        assertEquals(2.0, KinesisRules.hurlShare(1), 1e-9);
        assertEquals(KinesisRules.hurlShare(1), KinesisRules.hurlShare(3), 1e-9, "overfilling doesn't add");
        assertTrue(KinesisRules.whipReach(1) > KinesisRules.whipReach(0));
        assertTrue(KinesisRules.wallHalf(1) > KinesisRules.wallHalf(0));
        assertTrue(KinesisRules.contactShare(0) > 0, "even a scrap of a mass hurts to touch");
        assertTrue(KinesisRules.flightTicks(28) >= 3 && KinesisRules.flightTicks(0) == 3);
    }

    @Test
    void borrowedBlocksAlwaysGoBack() {
        assertTrue(KinesisRules.RETURN_TICKS > 0);
        assertTrue(KinesisRules.HOLD_GRACE >= 20, "a lost mass's blocks still come back on their own");
        assertTrue(KinesisRules.TRICKLE < KinesisRules.gather(Material.BLOOD, 0) * 2);
    }

    @Test
    void aSolidMassIsAClumpOfChunks() {
        var chunks = KinesisShape.chunks(5, 9);
        assertEquals(9, chunks.size());
        assertArrayEquals(new double[]{0, 0, 0}, chunks.get(0).offset(), "one in the middle");
        for (var c : chunks) {
            double d = Math.sqrt(c.offset()[0] * c.offset()[0] + c.offset()[1] * c.offset()[1] + c.offset()[2] * c.offset()[2]);
            assertTrue(d <= 0.7, "packed inside the mass");
            assertTrue(c.scale() > 0.4, "big enough to overlap its neighbours");
        }
        assertEquals(KinesisShape.MAX_CHUNKS, KinesisShape.chunks(5, 100).size());
        assertEquals(chunks.get(3).offset()[1], KinesisShape.chunks(5, 9).get(3).offset()[1], "the same seed, the same clump");
    }

    @Test
    void pulledMaterialArcsInAndAWhipCracksAcross() {
        double[] from = {0, 0, 0}, to = {4, 2, 0};
        assertArrayEquals(from, KinesisShape.pull(from, to, 0, 1), 1e-9);
        assertArrayEquals(to, KinesisShape.pull(from, to, 1, 1), 1e-9);
        assertTrue(KinesisShape.pull(from, to, 0.5, 1)[1] > 1.0 + 0.9, "it arcs over");

        double h = KinesisRules.WHIP_HALF_ANGLE;
        var start = KinesisShape.lash(0.34, 5, h);
        var end = KinesisShape.lash(1, 5, h);
        assertEquals(KinesisShape.LASH_POINTS, end.size());
        double[] tip0 = start.get(start.size() - 1), tip1 = end.get(end.size() - 1);
        assertTrue(tip0[2] < 0 && tip1[2] > 0, "it sweeps from one side to the other");
        assertEquals(5, Math.hypot(tip1[0], tip1[2]), 1e-6, "it reaches out to its full length");
        var mid = KinesisShape.lash(0.6, 5, h);
        double baseAngle = Math.atan2(mid.get(2)[2], mid.get(2)[0]), tipAngle = Math.atan2(mid.get(13)[2], mid.get(13)[0]);
        assertTrue(tipAngle < baseAngle, "the tip trails the sweep");
        assertNotNull(LiquidShape.LAVA);
    }
}
