package com.jams.relicforge.entity;

import com.jams.relicforge.core.infected.BloomKind;

/**
 * "Is one of the Bloomed" (horde rework W4): a full Bloomed ({@link BloomedFacsimile}) or a crowd body's hit proxy
 * ({@link BloomedProxy}). What tests for the Bloom's own (its kin, growth it walks through, what can't rise again)
 * tests for this, not for one class.
 */
public interface BloomedLike {
    /** Its strain, stage and biome. */
    BloomKind kind();
}
