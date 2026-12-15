package com.jams.relicforge.core.horde;

/** A box of blocks in memory, for the offline sim, tests and the benchmark. Outside the box is air. */
public final class VoxelTerrain implements HordeTerrain {
    public final int x0, z0, sx, sy, sz, y0;
    private final boolean[] solid;

    public VoxelTerrain(int x0, int y0, int z0, int sx, int sy, int sz) {
        this.x0 = x0; this.y0 = y0; this.z0 = z0; this.sx = sx; this.sy = sy; this.sz = sz;
        this.solid = new boolean[sx * sy * sz];
    }

    private int idx(int x, int y, int z) {
        int lx = x - x0, ly = y - y0, lz = z - z0;
        if (lx < 0 || ly < 0 || lz < 0 || lx >= sx || ly >= sy || lz >= sz) return -1;
        return (ly * sz + lz) * sx + lx;
    }

    @Override public boolean solid(int x, int y, int z) {
        int i = idx(x, y, z);
        return i >= 0 && solid[i];
    }

    public void set(int x, int y, int z, boolean s) {
        int i = idx(x, y, z);
        if (i >= 0) solid[i] = s;
    }

    /** Fills the box [x1,x2] x [y1,y2] x [z1,z2] (inclusive). */
    public void fill(int x1, int y1, int z1, int x2, int y2, int z2, boolean s) {
        for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) set(x, y, z, s);
    }

    @Override public int minY() { return y0; }

    @Override public int maxY() { return y0 + sy - 1; }

    /** Highest solid block in a column, or minY-1. */
    public int top(int x, int z) {
        for (int y = y0 + sy - 1; y >= y0; y--) if (solid(x, y, z)) return y;
        return y0 - 1;
    }
}
