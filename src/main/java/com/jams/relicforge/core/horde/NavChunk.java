package com.jams.relicforge.core.horde;

/**
 * The walkable surface of one chunk column (16x16 block columns, the nav band of heights): every spot a two-block
 * body can stand, and per spot its link to each of the 8 neighbouring columns. Built once from the terrain and again
 * when a block in it (or on its border) changes. Per-node horde state (crowd count, pile height) lives beside it so
 * the hot loop touches flat arrays only.
 */
final class NavChunk {
    final int cx, cz;
    int slot;
    /** Node index range of each column ({@code lz * 16 + lx}): colStart[c] .. colStart[c+1], ascending y. */
    final int[] colStart = new int[257];
    int[] y;
    /** Column of each node ({@code lz * 16 + lx}). */
    short[] col;
    /** The 8 neighbouring built chunks (NavWorld.DX/DZ order), null where none. */
    final NavChunk[] nb = new NavChunk[8];
    /** Per node and direction: height step to the linked node (NO_LINK when none). */
    short[] linkDy;
    /** Per node and direction: the linked node's handle, or -1 while the neighbour chunk isn't built. */
    int[] linkNode;
    /** Crowd: agents counted on the node this tick, and the pile they've heaped there (blocks). */
    int[] count;
    /** 1 when the node is beside a wall or ledge (a missing or climb-only side link): paths shy away from walls. */
    byte[] edge;
    float[] pile;
    /**
     * How far below its block's floor each node's footing is, in sixteenths (16 minus the top of the block stood on):
     * 8 on a bottom slab, 0 on a full block. Links stay on whole blocks; bodies stand at {@code y - drop/16}.
     */
    byte[] drop;
    /** Bumped on every rebuild; anything caching handles into this chunk compares it. */
    int version;

    NavChunk(int cx, int cz) {
        this.cx = cx;
        this.cz = cz;
    }

    int nodes() { return y.length; }

    static final short NO_LINK = Short.MIN_VALUE;
}
