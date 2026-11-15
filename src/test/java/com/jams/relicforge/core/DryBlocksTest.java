package com.jams.relicforge.core;

import com.jams.relicforge.core.workshop.DryBlocks;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plan 07 (block feel): every block that refuses water is a real block of the mod. */
class DryBlocksTest {
    @Test
    void everyDryBlockExists() {
        assertTrue(DryBlocks.IDS.size() >= 15);
        for (String id : DryBlocks.IDS) {
            assertNotNull(DryBlocksTest.class.getResource("/assets/relicforge/blockstates/" + id + ".json"), id + " has a blockstate");
        }
    }
}
