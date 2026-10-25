package com.jams.relicforge.rune;

import com.jams.relicforge.config.ServerConfig;

import java.util.UUID;

/**
 * One budget per player for every chunk their things keep loaded with nobody near (audit 2026-10-25, P3, Q5 A):
 * Anchors, open Gatehouses' twins, Lodestar tears' bearings and landings, and Mythic Warband holds. Each holds a 3x3
 * of chunks. Config chunkHolds.maxHeldChunksPerPlayer; Anchors keep their own count cap on top.
 */
public final class ChunkHolds {
    /** Chunks one hold keeps loaded: its own and the eight round it. */
    public static final int SITE = 9;

    private ChunkHolds() {}

    /** Chunks {@code owner}'s things keep loaded now, across every dimension. */
    public static int used(UUID owner) {
        return WorksRuntime.anchoredChunks(owner) + Gatehouses.heldChunks(owner) + com.jams.relicforge.warband.WarbandHolds.heldChunks(owner);
    }

    /** Whether {@code owner} may hold {@code more} chunks on top of what they hold now. */
    public static boolean fits(UUID owner, int more) {
        int max = ServerConfig.maxHeldChunksPerPlayer();
        return max <= 0 || used(owner) + more <= max;
    }
}
