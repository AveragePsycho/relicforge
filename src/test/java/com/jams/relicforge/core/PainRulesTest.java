package com.jams.relicforge.core;

import com.jams.relicforge.core.juice.PainRules;
import com.jams.relicforge.core.juice.PainRules.Kind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Pain (2026-10-29): relic damage feels sized by the health it took, and sustained damage can't pile up. */
class PainRulesTest {

    @Test
    void onlyBigSingleBlowsShove() {
        assertEquals(0, PainRules.shove(Kind.HIT, 0.05), "a beam pulse doesn't move you");
        assertEquals(0, PainRules.shove(Kind.TICK, 0.4), "damage over time never shoves");
        assertEquals(0, PainRules.shove(Kind.SPEND, 0.4), "paying health never shoves");
        float big = PainRules.shove(Kind.HIT, 0.2), huge = PainRules.shove(Kind.HIT, 0.9);
        assertTrue(big > 0 && big < 0.4f, "a big blow shoves less than vanilla's 0.4 at first");
        assertTrue(huge > big && huge <= 0.6f);
    }

    @Test
    void lightBlowsAndTicksDontKick() {
        assertEquals(0, PainRules.kick(Kind.HIT, 0.02));
        assertEquals(0, PainRules.kick(Kind.TICK, 0.3));
        assertEquals(0, PainRules.kick(Kind.SPEND, 0.3));
        assertTrue(PainRules.kick(Kind.HIT, 0.3) > PainRules.kick(Kind.HIT, 0.05));
        assertTrue(PainRules.kick(Kind.HIT, 5) <= 0.7f);
    }

    @Test
    void theKickBudgetStopsStackedBeamsRattlingTheView() {
        PainRules.Budget b = new PainRules.Budget();
        float total = 0;
        for (int t = 0; t < 20; t += 2) total += b.take(0.3f, 1000 + t);
        // Unthrottled that's 3.0; the budget lets through its 0.8 plus what refills over the second.
        assertTrue(total >= PainRules.KICK_BUDGET && total <= 2 * PainRules.KICK_BUDGET + 1e-4, "about one budget a second, got " + total);
        assertEquals(0.3f, new PainRules.Budget().take(0.3f, 5), 1e-6);
        PainRules.Budget rested = new PainRules.Budget();
        rested.take(0.8f, 0);
        assertEquals(0.3f, rested.take(0.3f, 40), 1e-6, "a second's rest refills it");
    }

    @Test
    void edgesFollowWhereTheHitCameFrom() {
        // Facing south (yaw 0): a hit from the south is ahead, from the west (-x, yaw 90) is to the right.
        assertEquals(0, PainRules.edge(PainRules.yaw(0, 1), 0));
        assertEquals(1, PainRules.edge(PainRules.yaw(-1, 0), 0));
        assertEquals(2, PainRules.edge(PainRules.yaw(0, -1), 0));
        assertEquals(3, PainRules.edge(PainRules.yaw(1, 0), 0));
        assertEquals(-1, PainRules.edge(Float.NaN, 0));
        assertEquals(0, PainRules.edge(350, -5), "wraps round");
    }

    @Test
    void ticksGlowFainterThanBlowsAndSpendsDontGlow() {
        assertTrue(PainRules.glow(Kind.TICK, 0.1) < PainRules.glow(Kind.HIT, 0.1));
        assertEquals(0, PainRules.glow(Kind.SPEND, 0.3));
        assertTrue(PainRules.glow(Kind.HIT, 9) <= 0.75f);
        assertTrue(PainRules.sustain(9) <= PainRules.SUSTAIN_MAX);
    }

    @Test
    void flashesAndHurtSoundsThrottle() {
        assertTrue(PainRules.mayRepeat(-1, 0));
        assertFalse(PainRules.mayRepeat(100, 105));
        assertTrue(PainRules.mayRepeat(100, 110));
        assertTrue(PainRules.mayRepeat(100, 50), "a clock that went back (a new world) never blocks");
    }

    @Test
    void kindsRoundTrip() {
        for (Kind k : Kind.values()) assertEquals(k, Kind.of(k.ordinal()));
        assertEquals(Kind.HIT, Kind.of(99));
    }

    @Test
    void flashTintsFollowTheElement() {
        float[] fire = PainRules.tint(0xFF6A2B);
        assertEquals(1f, fire[0], 1e-4, "fire keeps its red");
        assertTrue(fire[2] < 0.6f && fire[1] < fire[0], "and loses its blue");
        float[] ice = PainRules.tint(0xBDEBFF);
        assertTrue(ice[0] < ice[2] - 0.2f, "even a pale ice blue reads as blue");
        float[] force = PainRules.tint(0xE8E8E8);
        assertEquals(PainRules.GREY_FLASH, force[0], 1e-6, "hueless elements still flash");
        for (int c : new int[]{0x3FA9F5, 0x9BE33A, 0xC77DFF, 0xFFE44D, 0x5B4A8A, 0x000000}) {
            for (float v : PainRules.tint(c)) assertTrue(v >= 1 - PainRules.TINT_MIX - 1e-4 && v <= 1, "multipliers stay in range");
        }
    }
}
