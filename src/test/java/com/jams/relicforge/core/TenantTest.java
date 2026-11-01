package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.HouseRule;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Strange side SB9: about half the Redacted floors have a Tenant, living in one of their pieces. */
class TenantTest {
    @Test
    void halfTheFloorsHaveOne() {
        int with = 0;
        for (long seed = 1; seed <= 400; seed++) {
            if (HouseRule.tenant(seed)) with++;
            int piece = HouseRule.tenantPiece(seed, 9);
            assertTrue(piece >= 0 && piece < 9);
            assertEquals(piece, HouseRule.tenantPiece(seed, 9));
        }
        assertTrue(with > 150 && with < 250, "about half: " + with);
        assertEquals(5, HouseRule.FURNITURE);
    }
}
