package com.jams.relicforge.core;

import com.jams.relicforge.core.compose.DamageRules;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** rf209: resist, guard and link. */
class DamageRulesTest {
    @Test
    void resistancesMultiplyWeaknessesAddImmunityWins() {
        assertEquals(1.0, DamageRules.multiplier(List.of()), 1e-9);
        assertEquals(0.4, DamageRules.multiplier(List.of(0.6)), 1e-9);
        assertEquals(0.2, DamageRules.multiplier(List.of(0.6, 0.5)), 1e-9, "two resistances never make immunity");
        assertEquals(1.5, DamageRules.multiplier(List.of(-0.3, -0.2)), 1e-9);
        assertEquals(0.0, DamageRules.multiplier(List.of(-1.0, 1.0)), 1e-9, "immunity beats any weakness");
        assertEquals(DamageRules.MAX_WEAKNESS, DamageRules.multiplier(List.of(-1.0, -1.0, -1.0)), 1e-9);
        assertEquals(0.6, DamageRules.multiplier(List.of(0.6, -0.5)), 1e-9);
    }

    @Test
    void guardsNeverDieOfIt() {
        double[] c = DamageRules.carry(10, 0.5, 20, false);
        assertArrayEquals(new double[]{5, 5}, c, 1e-9);
        c = DamageRules.carry(10, 0.5, 3, false);
        assertArrayEquals(new double[]{8, 2}, c, 1e-9, "a guard on 3 health carries 2 and keeps 1");
        c = DamageRules.carry(10, 0.5, 3, true);
        assertEquals(5, c[1], 1e-9, "a foe linked to you may die of your pain");
        assertEquals(0, DamageRules.carry(10, 0.5, 0.5, false)[1], 1e-9);
    }

    @Test
    void splitLinksMoveAtMostNineTenths() {
        List<Double> s = DamageRules.splitShares(List.of(0.4, 0.4, 0.4));
        assertEquals(DamageRules.MAX_SPLIT, s.stream().mapToDouble(Double::doubleValue).sum(), 1e-9);
        assertEquals(List.of(0.4), DamageRules.splitShares(List.of(0.4)));
    }
}
