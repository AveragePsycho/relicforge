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
    private static int at(int limb, int x, int y, int z, WoundStyle st, boolean broken) {
        return AgentEvents.hit(limb, x, y, z, st.ordinal(), 1, broken);
    }

    @Test
    void recordKeepsEightMergesNearbyBlowsAndDropsTheLeastSeen() {
        int[] a = new int[WoundRecord.KEEP];
        int n = 0;
        int broke = at(AgentEvents.LOST_LEG_R, -1, 6, 0, WoundStyle.SLASH, true);
        int arrow = at(0, 0, 18, 3, WoundStyle.ARROW, false);
        n = WoundRecord.push(a, 0, n, broke);
        n = WoundRecord.push(a, 0, n, arrow);
        // Six plain cuts on the chest, 5 px apart: all kept (8 in all).
        for (int k = 0; k < 6; k++) n = WoundRecord.push(a, 0, n, at(0, -12 + k * 5, 20, -3, WoundStyle.SLASH, false));
        assertEquals(8, n);
        // Rapid blows on one spot (within 3 px of a kept cut, same kind): merged into it, no slot used, it deepens.
        int[] before = a.clone();
        for (int k = 0; k < 10; k++) n = WoundRecord.push(a, 0, n, at(0, -12 + (k % 3), 20 + (k % 2), -3, WoundStyle.SLASH, false));
        assertEquals(8, n);
        assertEquals(before[2] | WoundRecord.DEEP, a[2], "the cut that was hit again deepened in place");
        for (int k = 0; k < 8; k++) if (k != 2) assertEquals(before[k], a[k], "slot " + k + " untouched");
        // A plain cut somewhere new, with the record full: one plain cut makes room.
        n = WoundRecord.push(a, 0, n, at(0, 20, 26, -3, WoundStyle.SLASH, false));
        assertEquals(8, n);
        // Full: a plain blow elsewhere drops a plain one; never the Broken, the arrow, the deepened one or the two newest.
        int[] kept = java.util.Arrays.copyOf(a, n);
        assertTrue(contains(kept, broke) && contains(kept, arrow));
        assertTrue(contains(kept, before[2] | WoundRecord.DEEP));
        // A blow lighter than any kept one is not kept.
        int[] heavy = new int[WoundRecord.KEEP];
        for (int k = 0; k < WoundRecord.KEEP; k++) heavy[k] = at(AgentEvents.LOST_LEG_R, -1, 6 + k * 4, 0, WoundStyle.SLASH, true);
        int[] h0 = heavy.clone();
        assertEquals(WoundRecord.KEEP, WoundRecord.push(heavy, 0, WoundRecord.KEEP, at(0, 0, 30, 0, WoundStyle.SLASH, false)));
        assertArrayEquals(h0, heavy);
    }

    @Test
    void theNewestTwoAreSparedAndTheCrowdedOneGoes() {
        int[] a = new int[WoundRecord.KEEP];
        int n = 0;
        // Plain cuts: one pair 4 px apart (crowded), the rest 10 px apart.
        int[] xs = {-20, -16, -6, 4, 14, 24, -30, 30};
        for (int x : xs) n = WoundRecord.push(a, 0, n, at(0, x, 20, -3, WoundStyle.SLASH, false));
        int fresh = at(0, 0, 40, -3, WoundStyle.SLASH, false);
        n = WoundRecord.push(a, 0, n, fresh);
        assertEquals(8, n);
        // The oldest of the crowded pair went; the two that were newest are still there, the new one last.
        assertFalse(contains(a, at(0, -20, 20, -3, WoundStyle.SLASH, false)));
        assertTrue(contains(a, at(0, -16, 20, -3, WoundStyle.SLASH, false)));
        assertTrue(contains(a, at(0, -30, 20, -3, WoundStyle.SLASH, false)) && contains(a, at(0, 30, 20, -3, WoundStyle.SLASH, false)));
        assertEquals(fresh, a[7]);
    }

    @Test
    void keptDecalsKeepTheirLookWhileOthersComeAndGo() throws java.io.IOException {
        com.jams.relicforge.core.bake.BakedBody body = BakeMeshTest.refs().get(0).baked();
        CrowdBodies cb = new CrowdBodies();
        int s = cb.add(77, 0);
        com.jams.relicforge.core.crowd.WoundDecals d = new com.jams.relicforge.core.crowd.WoundDecals();
        java.util.Map<Integer, long[]> seen = new java.util.HashMap<>();
        java.util.Random r = new java.util.Random(5);
        WoundStyle[] styles = {WoundStyle.SLASH, WoundStyle.STAB, WoundStyle.BULLET, WoundStyle.ARROW, WoundStyle.CHOP};
        for (int i = 0; i < 40; i++) {
            int limb = new int[]{0, AgentEvents.LOST_ARM_L, AgentEvents.LOST_ARM_R, AgentEvents.LOST_LEG_L, AgentEvents.LOST_HEAD}[r.nextInt(5)];
            cb.hit(s, at(limb, r.nextInt(24) - 12, 4 + r.nextInt(26), r.nextInt(8) - 4, styles[r.nextInt(styles.length)], r.nextInt(6) == 0));
            d.place(cb, s, body);
            for (int k = 0; k < cb.decalN[s]; k++) {
                int arg = cb.hits[s * WoundRecord.KEEP + k];
                int pos = cb.decalPos[s * WoundRecord.KEEP + k], aux = cb.decalAux[s * WoundRecord.KEEP + k];
                long[] was = seen.get(WoundRecord.look(arg));
                // Its place and look stay bit for bit; only Broken and deepened (size) may come later.
                int mask = ~(8 | com.jams.relicforge.core.crowd.WoundDecals.DEEP_AUX);
                if (was != null) {
                    assertEquals(was[0], pos, "a kept decal moved after blow " + i);
                    assertEquals(was[1] & mask, aux & mask, "a kept decal changed its look after blow " + i);
                }
                seen.put(WoundRecord.look(arg), new long[]{pos, aux});
            }
        }
    }

    @Test
    void serverAndEveryViewerKeepTheSameBlows() {
        HordeCombatTest.Yard y = new HordeCombatTest.Yard(32, new HordeTuning());
        y.h.setSenses(0, new double[0], new float[0], new float[0]);
        int a = y.add(10.5, 10.5, 5L);
        y.h.setFace(a, 0f);
        int ia = y.h.index(a);
        float max = y.h.maxHealth(ia);
        var log = y.h.combat().log;
        int from = log.n;
        java.util.Random r = new java.util.Random(9);
        for (int i = 0; i < 30; i++) {
            y.h.blow((i % 3 == 0 ? WoundStyle.STAB : WoundStyle.SLASH).ordinal(), WoundFamily.CUT.ordinal());
            assertFalse(y.h.hurtAt(a, max * 0.004f, 10.5 + (r.nextDouble() - 0.5) * 0.3, 64.2 + r.nextDouble() * 1.5,
                    10.5 + (r.nextDouble() - 0.5) * 0.4, 1, 0, 0));
        }
        ia = y.h.index(a);
        // A viewer who saw every HIT keeps what the server keeps.
        CrowdBodies watched = new CrowdBodies();
        int sw = watched.add(a, 0);
        for (int k = from; k < log.n; k++) if (log.id[k] == a && log.type[k] == AgentEvents.HIT) watched.hit(sw, log.arg[k]);
        assertEquals(y.h.keptHits(ia), watched.nHits[sw]);
        for (int k = 0; k < y.h.keptHits(ia); k++) assertEquals(y.h.keptHit(ia, k), watched.hits[sw * WoundRecord.KEEP + k]);
        // A late one gets the same with the seed.
        HordeWire w = new HordeWire();
        w.write(10, 10, 5, y.h, new int[]{a}, 1, id -> false);
        HordeWire.Snapshot snap = HordeWire.read(w.bytes());
        assertEquals(y.h.keptHits(ia), snap.hits[0].length);
        for (int k = 0; k < snap.hits[0].length; k++) assertEquals(y.h.keptHit(ia, k), snap.hits[0][k]);
    }

    private static boolean contains(int[] a, int v) {
        for (int x : a) if (x == v) return true;
        return false;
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
