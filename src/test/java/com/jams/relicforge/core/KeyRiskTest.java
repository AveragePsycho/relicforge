package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.annex.AnnexRecords;
import com.jams.relicforge.core.blight.annex.KeyRisk;
import com.jams.relicforge.core.blight.ledger.LedgerView;
import com.jams.relicforge.core.random.SeededRandom;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Annex's key risks, rolls, imprints and records (part 5, step 5). */
class KeyRiskTest {
    @Test
    void risksRaisePayAndStrain() {
        assertEquals(1, KeyRisk.pay(Set.of()), 1e-9);
        assertEquals(0, KeyRisk.strain(Set.of()));
        for (KeyRisk r : KeyRisk.values()) {
            assertTrue(r.pay > 1, r.name());
            assertTrue(r.strain() >= 15 && r.strain() <= 30, r.name());
        }
        assertEquals(1.4 * 1.6, KeyRisk.pay(EnumSet.of(KeyRisk.SWIFT, KeyRisk.SECOND_MIND)), 1e-9);
    }

    @Test
    void bitsRoundTrip() {
        Set<KeyRisk> s = EnumSet.of(KeyRisk.NO_HEALING, KeyRisk.CHOIR, KeyRisk.SECOND_MIND);
        assertEquals(s, KeyRisk.of(KeyRisk.bits(s)));
        assertTrue(KeyRisk.has(KeyRisk.bits(s), KeyRisk.CHOIR));
        assertFalse(KeyRisk.has(KeyRisk.bits(s), KeyRisk.SWIFT));
    }

    @Test
    void rollsAreFixedByTheirSeedAndGrowWithTier() {
        assertEquals(KeyRisk.roll(42, 3), KeyRisk.roll(42, 3));
        double low = 0, high = 0;
        for (long seed = 0; seed < 2000; seed++) {
            low += KeyRisk.roll(seed, 1).size();
            high += KeyRisk.roll(seed, 10).size();
            assertTrue(KeyRisk.roll(seed, 10000).size() <= 3);
        }
        assertTrue(low / 2000 < 0.5, "tier 1 keys mostly bare: " + low / 2000);
        assertTrue(high / 2000 > 1.3, "tier 10 keys carry more: " + high / 2000);
    }

    @Test
    void imprintsAddUpToTheMostAndRerollKeepsTheCount() {
        SeededRandom rng = new SeededRandom(7);
        Set<KeyRisk> s = EnumSet.noneOf(KeyRisk.class);
        for (int i = 0; i < KeyRisk.MAX; i++) assertTrue(KeyRisk.add(s, rng));
        assertEquals(KeyRisk.MAX, s.size());
        assertFalse(KeyRisk.add(s, rng));
        assertEquals(KeyRisk.MAX, KeyRisk.reroll(s, rng).size());
        assertEquals(1, KeyRisk.reroll(EnumSet.noneOf(KeyRisk.class), rng).size(), "a bare key rerolled takes one");
    }

    @Test
    void recordsKeepTheHardestFirst() {
        List<LedgerView.AnnexRecord> rs = new ArrayList<>();
        for (int i = 0; i < 20; i++) rs = AnnexRecords.keep(rs, new LedgerView.AnnexRecord(1 + i % 7, 0, "p" + i, i));
        assertEquals(AnnexRecords.KEPT, rs.size());
        assertEquals(7, rs.get(0).tier());
        for (int i = 1; i < rs.size(); i++) assertTrue(rs.get(i - 1).tier() >= rs.get(i).tier());
        // Same tier: the riskier key first.
        rs = AnnexRecords.keep(rs, new LedgerView.AnnexRecord(7, KeyRisk.bits(EnumSet.of(KeyRisk.ONE_LIFE)), "bold", 99));
        assertEquals("bold", rs.get(0).party());
    }
}
