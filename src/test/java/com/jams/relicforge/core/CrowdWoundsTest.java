package com.jams.relicforge.core;

import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.LimbQuery;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.core.gore.WoundStyle;
import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.horde.HordeTuning;
import com.jams.relicforge.core.horde.HordeWire;
import com.jams.relicforge.core.horde.WoundRecord;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Crowd wounds: the kept-blow record, Broken limbs, cut in two, the wire to late viewers, and LimbQuery. */
class CrowdWoundsTest {
    @Test
    void recordKeepsTheHeaviestFour() {
        int[] a = new int[4];
        int n = 0;
        int plain = AgentEvents.hit(AgentEvents.LOST_ARM_L, 1, 20, 0, WoundStyle.SLASH.ordinal(), 1, false);
        int broke = AgentEvents.hit(AgentEvents.LOST_LEG_R, -1, 6, 0, WoundStyle.SLASH.ordinal(), 1, true);
        int arrow = AgentEvents.hit(0, 0, 18, 3, WoundStyle.ARROW.ordinal(), 2, false);
        n = WoundRecord.push(a, 0, n, broke);
        n = WoundRecord.push(a, 0, n, plain);
        n = WoundRecord.push(a, 0, n, arrow);
        n = WoundRecord.push(a, 0, n, plain + 8);
        assertEquals(4, n);
        // Full: a plain blow drops the oldest plain one; the Broken and the arrow stay.
        n = WoundRecord.push(a, 0, n, plain + 16);
        assertArrayEquals(new int[]{broke, arrow, plain + 8, plain + 16}, a);
        // A lighter blow than any kept one is not kept.
        int[] heavy = {broke, broke, broke, broke};
        assertEquals(4, WoundRecord.push(heavy, 0, 4, plain));
        assertArrayEquals(new int[]{broke, broke, broke, broke}, heavy);
    }

    @Test
    void brokenLimbsLimpAndGoOutOnTheWireWithTheKeptBlows() {
        HordeCombatTest.Yard y = new HordeCombatTest.Yard(32, new HordeTuning());
        y.h.setSenses(0, new double[0], new float[0], new float[0]);
        int a = y.add(10.5, 10.5, 5L), b = y.add(14.5, 10.5, 6L);
        y.h.setFace(a, 0f);   // facing +x: its left is -z
        int ia = y.h.index(a);
        float max = y.h.maxHealth(ia);
        // 25% of max on the left shin: past the leg's 20%, under 250% of it: Broken, kept.
        y.h.blow(WoundStyle.SLASH.ordinal(), WoundFamily.CUT.ordinal());
        assertFalse(y.h.hurtAt(a, max * 0.25f, 10.5, 64.3, 10.2, 1, 0, 0));
        assertEquals(AgentEvents.LOST_LEG_L, y.h.brokenParts(ia));
        assertEquals(0, y.h.lostParts(ia));
        assertEquals(1, y.h.keptHits(ia));
        assertTrue(AgentEvents.hitBroken(y.h.keptHit(ia, 0)));
        // A late viewer (seed not known): Broken mask and the kept blow come with the seed; an unwounded body sends no
        // wounds byte; a viewer who already has the seed gets the Broken mask only.
        HordeWire w = new HordeWire();
        int[] ids = {Math.min(a, b), Math.max(a, b)};
        w.write(10, 10, 5, y.h, ids, 2, id -> false);
        HordeWire.Snapshot s = HordeWire.read(w.bytes());
        int ka = s.id[0] == a ? 0 : 1;
        assertEquals(AgentEvents.LOST_LEG_L, s.broken[ka]);
        assertArrayEquals(new int[]{y.h.keptHit(ia, 0)}, s.hits[ka]);
        assertNull(s.hits[1 - ka]);
        assertEquals(0, s.broken[1 - ka]);
        HordeWire known = new HordeWire();
        known.write(10, 10, 5, y.h, ids, 2, id -> true);
        HordeWire.Snapshot s2 = HordeWire.read(known.bytes());
        assertNull(s2.hits[ka]);
        assertEquals(AgentEvents.LOST_LEG_L, s2.broken[ka]);
        HordeWire whole = new HordeWire(), wounded = new HordeWire();
        whole.write(10, 10, 5, y.h, new int[]{b}, 1, id -> true);
        wounded.write(10, 10, 5, y.h, new int[]{a}, 1, id -> true);
        assertEquals(whole.length() + 2, wounded.length(), "a Broken leg costs two bytes (wounds byte + mask)");
        // The client: the snapshot's kept blows and Broken mask land in the body's record, the same as the server's.
        CrowdBodies cb = new CrowdBodies();
        int slot = cb.add(a, 0);
        cb.broken[slot] = s.broken[ka];
        cb.setHits(slot, s.hits[ka]);
        assertEquals(1, cb.nHits[slot]);
        assertEquals(y.h.keptHit(ia, 0), cb.hits[slot * WoundRecord.KEEP]);
        assertTrue(LimbQuery.unusable(0, cb.broken[slot], BodyPlan.Role.LEG, -1));
        assertFalse(LimbQuery.unusable(0, cb.broken[slot], BodyPlan.Role.LEG, 1));
        assertFalse(LimbQuery.unusable(0, cb.broken[slot], BodyPlan.Role.LEG, 0));
        // Limping: a Broken leg slows its pace.
        assertEquals(0.7, new HordeTuning().legBrokenPace, 1e-9);
    }

    @Test
    void aHeavyKillingCutOnTheTrunkCanTakeABodyInTwo() {
        HordeTuning tune = new HordeTuning();
        tune.bisectChance = 1;
        HordeCombatTest.Yard y = new HordeCombatTest.Yard(32, tune);
        y.h.setSenses(0, new double[0], new float[0], new float[0]);
        int a = y.add(10.5, 10.5, 0L);
        y.h.setFace(a, 0f);
        y.h.blow(WoundStyle.CLEAVE.ordinal(), WoundFamily.CUT.ordinal());
        var log = y.h.combat().log;
        log.n = 0;
        assertTrue(y.h.hurtAt(a, 30, 10.5, 65.2, 10.5, 1, 0, 0));   // chest, 150% of max
        int lost = -1;
        for (int k = 0; k < log.n; k++) if (log.type[k] == AgentEvents.LOST) lost = log.arg[k];
        assertEquals(AgentEvents.LOST_HALF, lost & AgentEvents.LOST_HALF);
        assertTrue(LimbQuery.unusable(lost, 0, BodyPlan.Role.ARM, 0));
        assertTrue(LimbQuery.unusable(lost, 0, BodyPlan.Role.HEAD, 0));
        // A thrust never does.
        int b = y.add(20.5, 20.5, 0L);
        y.h.setFace(b, 0f);
        y.h.blow(WoundStyle.STAB.ordinal(), WoundFamily.PIERCE.ordinal());
        log.n = 0;
        assertTrue(y.h.hurtAt(b, 30, 20.5, 65.2, 20.5, 1, 0, 0));
        for (int k = 0; k < log.n; k++) if (log.type[k] == AgentEvents.LOST) assertEquals(0, log.arg[k] & AgentEvents.LOST_HALF);
    }

    @Test
    void limbQueryReadsACreaturesPlan() {
        BodyPlan plan = BodyPlan.humanoid("t", false, true);
        long state = 0;
        int armL = -1;
        for (int slot : plan.of(BodyPlan.Role.ARM)) if (plan.limb(slot).side() < 0) armL = slot;
        assertFalse(LimbQuery.unusable(plan, state, BodyPlan.Role.ARM, -1));
        state = com.jams.relicforge.core.gore.LimbState.with(state, armL, com.jams.relicforge.core.gore.LimbState.BROKEN, WoundFamily.CUT,
                com.jams.relicforge.core.gore.LimbState.FRONT);
        assertTrue(LimbQuery.unusable(plan, state, BodyPlan.Role.ARM, -1));
        assertFalse(LimbQuery.unusable(plan, state, BodyPlan.Role.ARM, 1));
        assertFalse(LimbQuery.unusable(plan, state, BodyPlan.Role.ARM, 0));
        assertFalse(LimbQuery.unusable(null, state, BodyPlan.Role.ARM, -1));
    }
}
