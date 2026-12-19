package com.jams.relicforge.core.bake;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The mid and far meshes of a part, worked out from the full body itself (horde rework R3): "one body, three
 * densities". Per rigid part:
 *
 * <ol>
 * <li>Every cube the full mesh is made of (body, wear, growths) is sampled into an occupancy grid in part space, two
 * samples a pixel.</li>
 * <li>The full mesh's visible quads are sampled texel by texel and their colour (atlas texel times the quad's tint or
 * dye) is gathered per coarse cell and per facing.</li>
 * <li>A coarse grid ({@code cell} pixels: 2 for mid, 4 for far) is laid where it fits the body best; a cell is filled
 * when at least half of it is body, plus the cells that keep a growth on and attached.</li>
 * <li>Filled cells are merged into boxes (mid: cells of like colour; far: the largest boxes, at most a few a part, the
 * part's largest growth always kept), the sides with nothing next to them pulled in to where the body really ends,
 * and faces wholly inside another box dropped.</li>
 * <li>Each face gets one flat colour: the area-weighted average of the surface texels under it, drawn on the atlas's
 * white texel like the far tier always was.</li>
 * </ol>
 * Pure and allocation-heavy: bake time only.
 */
final class BodyGrid {
    /** Sample size, pixels. */
    static final double H = 0.5;

    // Directions: 0 -X, 1 +X, 2 -Y, 3 +Y, 4 -Z, 5 +Z. Their FaceUv face index.
    private static final int[] FACE_OF_DIR = {2, 3, 5, 4, 0, 1};

    // ------------------------------------------------------------------------------------------------ samples

    /** A part's occupancy at {@link #H}. */
    static final class Samples {
        final double ox, oy, oz;
        final int sx, sy, sz;
        final boolean[] occ;
        /** Per sample, the growth id covering it (index into growth counts), or -1. */
        final short[] growth;
        final int[] growthCount;
        /** Summed-volume table, (sx+1)(sy+1)(sz+1). */
        final int[] sat;

        Samples(double ox, double oy, double oz, int sx, int sy, int sz, int growths) {
            this.ox = ox;
            this.oy = oy;
            this.oz = oz;
            this.sx = sx;
            this.sy = sy;
            this.sz = sz;
            occ = new boolean[sx * sy * sz];
            growth = new short[sx * sy * sz];
            Arrays.fill(growth, (short) -1);
            growthCount = new int[growths];
            sat = new int[(sx + 1) * (sy + 1) * (sz + 1)];
        }

        int idx(int x, int y, int z) {
            return (z * sy + y) * sx + x;
        }

        boolean empty() {
            return sx == 0;
        }

        void buildSat() {
            int ax = sx + 1, ay = sy + 1;
            for (int z = 1; z <= sz; z++)
                for (int y = 1; y <= sy; y++)
                    for (int x = 1; x <= sx; x++) {
                        int v = occ[idx(x - 1, y - 1, z - 1)] ? 1 : 0;
                        int i = (z * ay + y) * ax + x;
                        sat[i] = v + sat[i - 1] + sat[i - ax] + sat[i - ax * ay] - sat[i - 1 - ax] - sat[i - 1 - ax * ay]
                                - sat[i - ax - ax * ay] + sat[i - 1 - ax - ax * ay];
                    }
        }

        /** Occupied samples in [x0,x1) x [y0,y1) x [z0,z1), clamped to the grid. */
        int count(int x0, int y0, int z0, int x1, int y1, int z1) {
            x0 = Math.max(0, x0);
            y0 = Math.max(0, y0);
            z0 = Math.max(0, z0);
            x1 = Math.min(sx, x1);
            y1 = Math.min(sy, y1);
            z1 = Math.min(sz, z1);
            if (x0 >= x1 || y0 >= y1 || z0 >= z1) return 0;
            int ax = sx + 1, ay = sy + 1;
            return sat(x1, y1, z1, ax, ay) - sat(x0, y1, z1, ax, ay) - sat(x1, y0, z1, ax, ay) - sat(x1, y1, z0, ax, ay)
                    + sat(x0, y0, z1, ax, ay) + sat(x0, y1, z0, ax, ay) + sat(x1, y0, z0, ax, ay) - sat(x0, y0, z0, ax, ay);
        }

        private int sat(int x, int y, int z, int ax, int ay) {
            return this.sat[(z * ay + y) * ax + x];
        }
    }

    /**
     * Samples the cubes of one part. {@code growthOf[i]}: entry i's growth id (0..growths-1) or -1. Specials are left
     * out; flat cubes count half a pixel thick.
     */
    static Samples sample(List<BodyBaker.Entry> es, int[] growthOf, int growths) {
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        boolean any = false;
        for (BodyBaker.Entry e : es) {
            if (e.special) continue;
            any = true;
            for (int a = 0; a < 3; a++) {
                lo[a] = Math.min(lo[a], e.lo()[a] - H);
                hi[a] = Math.max(hi[a], e.hi()[a] + H);
            }
        }
        if (!any) return new Samples(0, 0, 0, 0, 0, 0, growths);
        double ox = Math.floor(lo[0] / H) * H, oy = Math.floor(lo[1] / H) * H, oz = Math.floor(lo[2] / H) * H;
        int sx = (int) Math.ceil((hi[0] - ox) / H), sy = (int) Math.ceil((hi[1] - oy) / H), sz = (int) Math.ceil((hi[2] - oz) / H);
        Samples s = new Samples(ox, oy, oz, sx, sy, sz, growths);
        double[] p = new double[3], c = new double[3];
        for (int i = 0; i < es.size(); i++) {
            BodyBaker.Entry e = es.get(i);
            if (e.special) continue;
            double[] elo = e.lo(), ehi = e.hi();
            int x0 = Math.max(0, (int) Math.floor((elo[0] - ox) / H - 0.5)), x1 = Math.min(sx - 1, (int) Math.ceil((ehi[0] - ox) / H));
            int y0 = Math.max(0, (int) Math.floor((elo[1] - oy) / H - 0.5)), y1 = Math.min(sy - 1, (int) Math.ceil((ehi[1] - oy) / H));
            int z0 = Math.max(0, (int) Math.floor((elo[2] - oz) / H - 0.5)), z1 = Math.min(sz - 1, (int) Math.ceil((ehi[2] - oz) / H));
            double[] inv = e.inverse();
            double[] from = e.cube.from(), to = e.cube.to();
            double[] fl = new double[3], tl = new double[3];
            for (int a = 0; a < 3; a++) {
                double f = Math.min(from[a], to[a]), t = Math.max(from[a], to[a]);
                // Thickness along this axis in part space is about (t - f) times the stretch (Y); a flat or very thin
                // cube is widened to half a pixel so it lands on samples.
                double scale = a == 1 ? Math.abs(e.stretch) : 1;
                double th = (t - f) * scale;
                double grow = th < H ? (H - th) / 2 / Math.max(1e-6, scale) : 1e-4;
                fl[a] = f - grow;
                tl[a] = t + grow;
            }
            int g = growthOf[i];
            for (int z = z0; z <= z1; z++) {
                p[2] = oz + (z + 0.5) * H;
                for (int y = y0; y <= y1; y++) {
                    p[1] = oy + (y + 0.5) * H;
                    for (int x = x0; x <= x1; x++) {
                        p[0] = ox + (x + 0.5) * H;
                        BodyBaker.M.apply(inv, p[0], p[1], p[2], c);
                        if (c[0] < fl[0] || c[0] > tl[0] || c[1] < fl[1] || c[1] > tl[1] || c[2] < fl[2] || c[2] > tl[2]) continue;
                        int k = s.idx(x, y, z);
                        s.occ[k] = true;
                        if (g >= 0 && s.growth[k] < 0) {
                            s.growth[k] = (short) g;
                            s.growthCount[g]++;
                        }
                    }
                }
            }
        }
        s.buildSat();
        return s;
    }

    // ------------------------------------------------------------------------------------------------ the coarse grid

    /** One coarse level of a part: cells, what's filled, and the colours gathered per cell and facing. */
    static final class Level {
        final Samples s;
        final int k;            // samples a cell side
        final int offX, offY, offZ;   // sample index where cell 0 starts (<= 0)
        final int nx, ny, nz;
        final int[] cnt;
        final boolean[] filled;
        /** Per cell and direction: r, g, b, weight of the face colour; mould the same, separately. */
        final float[] acc, mould;
        /** Per cell and direction: how far out (along the direction) the outermost surface gathered there lies. */
        final float[] depth;

        Level(Samples s, int k, int offX, int offY, int offZ) {
            this.s = s;
            this.k = k;
            this.offX = offX;
            this.offY = offY;
            this.offZ = offZ;
            nx = (s.sx - offX + k - 1) / k;
            ny = (s.sy - offY + k - 1) / k;
            nz = (s.sz - offZ + k - 1) / k;
            int n = nx * ny * nz;
            cnt = new int[n];
            filled = new boolean[n];
            acc = new float[n * 24];
            mould = new float[n * 24];
            depth = new float[n * 6];
            Arrays.fill(depth, Float.NEGATIVE_INFINITY);
            for (int z = 0; z < nz; z++)
                for (int y = 0; y < ny; y++)
                    for (int x = 0; x < nx; x++)
                        cnt[cell(x, y, z)] = s.count(offX + x * k, offY + y * k, offZ + z * k,
                                offX + (x + 1) * k, offY + (y + 1) * k, offZ + (z + 1) * k);
        }

        int cell(int x, int y, int z) {
            return (z * ny + y) * nx + x;
        }

        boolean in(int x, int y, int z) {
            return x >= 0 && y >= 0 && z >= 0 && x < nx && y < ny && z < nz;
        }

        boolean filledAt(int x, int y, int z) {
            return in(x, y, z) && filled[cell(x, y, z)];
        }

        /** Part-space coordinate of cell boundary {@code i} along axis {@code a}. */
        double coord(int a, int i) {
            int off = a == 0 ? offX : a == 1 ? offY : offZ;
            double o = a == 0 ? s.ox : a == 1 ? s.oy : s.oz;
            return o + (off + (double) i * k) * H;
        }

        int cellOf(int a, double v) {
            int off = a == 0 ? offX : a == 1 ? offY : offZ;
            double o = a == 0 ? s.ox : a == 1 ? s.oy : s.oz;
            return (int) Math.floor(((v - o) / H - off) / k);
        }

        /** The colour seen from direction d in cell c (mould laid over the base), or -1 when nothing was seen. */
        int colour(int c, int d) {
            int i = (c * 6 + d) * 4;
            float wb = acc[i + 3], wm = mould[i + 3];
            if (wb <= 0 && wm <= 0) return -1;
            float keep = wb <= 0 ? 0 : Math.max(0, wb - wm) / wb;
            float r = acc[i] * keep + mould[i], g = acc[i + 1] * keep + mould[i + 1], b = acc[i + 2] * keep + mould[i + 2];
            float w = wb * keep + wm;
            return rgb(r / w, g / w, b / w);
        }

        /** Sums of what direction d saw in cell c into out (r, g, b, w), mould laid over. */
        void addSeen(int c, int d, double[] out) {
            int i = (c * 6 + d) * 4;
            float wb = acc[i + 3], wm = mould[i + 3];
            float keep = wb <= 0 ? 0 : Math.max(0, wb - wm) / wb;
            out[0] += acc[i] * keep + mould[i];
            out[1] += acc[i + 1] * keep + mould[i + 1];
            out[2] += acc[i + 2] * keep + mould[i + 2];
            out[3] += wb * keep + wm;
        }
    }

    /**
     * The coarse grid at {@code cellPx} pixels, laid at the offset (whole pixels) that misplaces the fewest samples,
     * filled at half, growths kept on and attached.
     */
    static Level level(Samples s, int cellPx, double minGrowthShare) {
        int k = (int) Math.round(cellPx / H);
        int step = (int) Math.round(1 / H);
        int best = Integer.MAX_VALUE, bx = 0, by = 0, bz = 0;
        int full = k * k * k;
        for (int oz = 0; oz < k; oz += step)
            for (int oy = 0; oy < k; oy += step)
                for (int ox = 0; ox < k; ox += step) {
                    int err = 0;
                    for (int z = -oz; z < s.sz && err < best; z += k)
                        for (int y = -oy; y < s.sy && err < best; y += k)
                            for (int x = -ox; x < s.sx; x += k) {
                                int c = s.count(x, y, z, x + k, y + k, z + k);
                                err += Math.min(c, full - c);
                            }
                    if (err < best) {
                        best = err;
                        bx = ox;
                        by = oy;
                        bz = oz;
                    }
                }
        Level l = new Level(s, k, -bx, -by, -bz);
        int n = l.cnt.length;
        for (int c = 0; c < n; c++) l.filled[c] = l.cnt[c] * 2 >= full;
        keepGrowths(l, minGrowthShare);
        attach(l);
        // A part with any body keeps at least its fullest cell.
        boolean anyFilled = false;
        int most = -1;
        for (int c = 0; c < n; c++) {
            anyFilled |= l.filled[c];
            if (l.cnt[c] > 0 && (most < 0 || l.cnt[c] > l.cnt[most])) most = c;
        }
        if (!anyFilled && most >= 0) l.filled[most] = true;
        return l;
    }

    /** A growth with no filled cell gets the cell holding most of it (if it's at least that share of a cell). */
    private static void keepGrowths(Level l, double minShare) {
        Samples s = l.s;
        int g = s.growthCount.length;
        if (g == 0) return;
        int k = l.k, n = l.cnt.length;
        int[][] per = new int[g][];
        for (int z = 0; z < s.sz; z++)
            for (int y = 0; y < s.sy; y++)
                for (int x = 0; x < s.sx; x++) {
                    int id = s.growth[s.idx(x, y, z)];
                    if (id < 0) continue;
                    if (per[id] == null) per[id] = new int[n];
                    per[id][l.cell(Math.floorDiv(x - l.offX, k), Math.floorDiv(y - l.offY, k), Math.floorDiv(z - l.offZ, k))]++;
                }
        double need = minShare * k * k * k;
        for (int id = 0; id < g; id++) {
            if (per[id] == null || s.growthCount[id] < need) continue;
            int bestCell = -1;
            boolean shown = false;
            for (int c = 0; c < n && !shown; c++) {
                if (per[id][c] == 0) continue;
                if (l.filled[c] && per[id][c] >= need) shown = true;
                if (bestCell < 0 || per[id][c] > per[id][bestCell]) bestCell = c;
            }
            if (!shown && bestCell >= 0) l.filled[bestCell] = true;
        }
    }

    /** Joins every filled piece to the largest through the cells with some body in them (the shortest way). */
    private static void attach(Level l) {
        int n = l.cnt.length;
        int[] comp = new int[n];
        Arrays.fill(comp, -1);
        int[] queue = new int[n];
        List<Integer> sizes = new ArrayList<>();
        for (int c = 0; c < n; c++) {
            if (!l.filled[c] || comp[c] >= 0) continue;
            int id = sizes.size(), h = 0, t = 0;
            queue[t++] = c;
            comp[c] = id;
            while (h < t) {
                int q = queue[h++];
                for (int d = 0; d < 6; d++) {
                    int o = step(l, q, d);
                    if (o >= 0 && l.filled[o] && comp[o] < 0) {
                        comp[o] = id;
                        queue[t++] = o;
                    }
                }
            }
            sizes.add(t);
        }
        if (sizes.size() <= 1) return;
        int main = 0;
        for (int i = 1; i < sizes.size(); i++) if (sizes.get(i) > sizes.get(main)) main = i;
        int[] from = new int[n];
        for (int piece = 0; piece < sizes.size(); piece++) {
            if (piece == main) continue;
            // Breadth-first from the piece over cells with some body until a cell of the main piece.
            Arrays.fill(from, -2);
            int h = 0, t = 0;
            for (int c = 0; c < n; c++) {
                if (comp[c] == piece) {
                    queue[t++] = c;
                    from[c] = -1;
                }
            }
            int hit = -1;
            while (h < t && hit < 0) {
                int q = queue[h++];
                for (int d = 0; d < 6 && hit < 0; d++) {
                    int o = step(l, q, d);
                    if (o < 0 || from[o] != -2) continue;
                    if (comp[o] == main) {
                        from[o] = q;
                        hit = o;
                    } else if (l.cnt[o] > 0) {
                        from[o] = q;
                        queue[t++] = o;
                    }
                }
            }
            if (hit < 0) continue;
            for (int c = from[hit]; c >= 0 && comp[c] != piece; c = from[c]) {
                l.filled[c] = true;
                comp[c] = main;
            }
            for (int c = 0; c < n; c++) if (comp[c] == piece) comp[c] = main;
        }
    }

    private static int step(Level l, int c, int d) {
        int x = c % l.nx, y = (c / l.nx) % l.ny, z = c / (l.nx * l.ny);
        switch (d) {
            case 0 -> x--;
            case 1 -> x++;
            case 2 -> y--;
            case 3 -> y++;
            case 4 -> z--;
            default -> z++;
        }
        return l.in(x, y, z) ? l.cell(x, y, z) : -1;
    }

    // ------------------------------------------------------------------------------------------------ colours

    /**
     * Gathers the colours of a part's full mesh quads into the level, texel by texel: each sample's atlas texel times
     * the quad's colour, weighted by the area it stands for, into the cell just inside the surface, under the facing
     * nearest the quad's normal. Clear texels (cut-out holes) are skipped. Mould quads ({@link #MOULD}) go to their own
     * sums: they are laid over what is under them.
     */
    static void gather(Level l, BakedMesh m) {
        gather(new Level[]{l}, m);
    }

    /** {@link #gather} into several levels of the same part at once (each sample read once). */
    static void gather(Level[] ls, BakedMesh m) {
        if (m == null) return;
        double[] p = new double[3];
        for (int i = 0; i < m.quads; i++) {
            int o = i * BakedMesh.STRIDE;
            float nx = m.q[o], ny = m.q[o + 1], nz = m.q[o + 2];
            int d = dirOf(nx, ny, nz);
            int c0 = o + 3, c1 = o + 8, c2 = o + 13, c3 = o + 18;
            double ux = m.q[c3] - m.q[c0], uy = m.q[c3 + 1] - m.q[c0 + 1], uz = m.q[c3 + 2] - m.q[c0 + 2];
            double vx = m.q[c1] - m.q[c0], vy = m.q[c1 + 1] - m.q[c0 + 1], vz = m.q[c1 + 2] - m.q[c0 + 2];
            double su = Math.sqrt(ux * ux + uy * uy + uz * uz), sv = Math.sqrt(vx * vx + vy * vy + vz * vz);
            double area = su * sv;
            if (area < 1e-6) continue;
            float u0 = m.q[c0 + 3], v0 = m.q[c0 + 4], u1 = m.q[c2 + 3], v1 = m.q[c2 + 4];
            int texU = Math.round(Math.abs(u1 - u0) * com.jams.relicforge.core.facsimile.FacsimileAtlas.SIZE);
            int texV = Math.round(Math.abs(v1 - v0) * com.jams.relicforge.core.facsimile.FacsimileAtlas.SIZE);
            // One sample a texel, and at least one a pixel across (a stretched picture).
            int ns = clamp(Math.max(texU, (int) Math.ceil(su)), 1, 64), nt = clamp(Math.max(texV, (int) Math.ceil(sv)), 1, 64);
            int tint = m.rgb(i);
            float tr = ((tint >> 16) & 255) / 255f, tg = ((tint >> 8) & 255) / 255f, tb = (tint & 255) / 255f;
            float w = (float) (area / (ns * nt));
            boolean isMould = (m.flags[i] & BakedMesh.MOULD) != 0;
            for (int a = 0; a < ns; a++) {
                double s = (a + 0.5) / ns;
                for (int b = 0; b < nt; b++) {
                    double t = (b + 0.5) / nt;
                    int argb = AtlasTexels.at((float) (u0 + s * (u1 - u0)), (float) (v0 + t * (v1 - v0)));
                    if ((argb >>> 24) < 128) continue;
                    p[0] = m.q[c0] + s * ux + t * vx - nx * 0.05;
                    p[1] = m.q[c0 + 1] + s * uy + t * vy - ny * 0.05;
                    p[2] = m.q[c0 + 2] + s * uz + t * vz - nz * 0.05;
                    float out = (float) ((d & 1) == 1 ? p[d >> 1] : -p[d >> 1]);
                    float r = ((argb >> 16) & 255) * tr * w, g = ((argb >> 8) & 255) * tg * w, bl = (argb & 255) * tb * w;
                    for (Level l : ls) {
                        int cx = l.cellOf(0, p[0]), cy = l.cellOf(1, p[1]), cz = l.cellOf(2, p[2]);
                        if (!l.in(cx, cy, cz)) continue;
                        int cd = l.cell(cx, cy, cz) * 6 + d;
                        // Only the outermost surface in the cell counts (a ledge deeper in the same cell, a mouth's
                        // inside, is mostly hidden behind it): within LAYER of the outermost, anything deeper dropped.
                        if (out > l.depth[cd] + LAYER) {
                            if (l.depth[cd] != Float.NEGATIVE_INFINITY) {
                                Arrays.fill(l.acc, cd * 4, cd * 4 + 4, 0);
                                Arrays.fill(l.mould, cd * 4, cd * 4 + 4, 0);
                            }
                            l.depth[cd] = out;
                        } else if (out < l.depth[cd] - LAYER) {
                            continue;
                        } else if (out > l.depth[cd]) {
                            l.depth[cd] = out;
                        }
                        float[] into = isMould ? l.mould : l.acc;
                        int k = cd * 4;
                        into[k] += r;
                        into[k + 1] += g;
                        into[k + 2] += bl;
                        into[k + 3] += w;
                    }
                }
            }
        }
    }

    /** How deep below a cell's outermost surface a surface still counts toward its colour, pixels. */
    static final double LAYER = 0.75;

    static int dirOf(float nx, float ny, float nz) {
        float ax = Math.abs(nx), ay = Math.abs(ny), az = Math.abs(nz);
        if (ax >= ay && ax >= az) return nx < 0 ? 0 : 1;
        if (ay >= az) return ny < 0 ? 2 : 3;
        return nz < 0 ? 4 : 5;
    }

    /** A cell's colour over every facing, or -1. */
    static int cellColour(Level l, int c) {
        double[] sum = new double[4];
        for (int d = 0; d < 6; d++) l.addSeen(c, d, sum);
        return sum[3] <= 0 ? -1 : rgb(sum[0] / sum[3], sum[1] / sum[3], sum[2] / sum[3]);
    }

    // ------------------------------------------------------------------------------------------------ boxes

    /** A box of cells [x0, x1) x [y0, y1) x [z0, z1). */
    record Box(int x0, int y0, int z0, int x1, int y1, int z1) {
        int volume() {
            return (x1 - x0) * (y1 - y0) * (z1 - z0);
        }

        boolean holds(int x, int y, int z) {
            return x >= x0 && x < x1 && y >= y0 && y < y1 && z >= z0 && z < z1;
        }
    }

    /**
     * Filled cells in boxes, scanning in order: each box grows along X, then Y, then Z over unclaimed filled cells
     * whose colour is within {@code tol} of the box's first seen colour (cells that saw nothing match anything).
     */
    static List<Box> scanBoxes(Level l, int[] colours, double tol) {
        boolean[] taken = new boolean[l.cnt.length];
        List<Box> out = new ArrayList<>();
        for (int z = 0; z < l.nz; z++)
            for (int y = 0; y < l.ny; y++)
                for (int x = 0; x < l.nx; x++) {
                    int c = l.cell(x, y, z);
                    if (!l.filled[c] || taken[c]) continue;
                    Box b = grow(l, colours, tol, taken, x, y, z);
                    claim(l, taken, b);
                    out.add(b);
                }
        return out;
    }

    /** Filled cells in boxes, largest first (colour ignored). */
    static List<Box> largestBoxes(Level l) {
        boolean[] taken = new boolean[l.cnt.length];
        List<Box> out = new ArrayList<>();
        while (true) {
            Box best = null;
            for (int z = 0; z < l.nz; z++)
                for (int y = 0; y < l.ny; y++)
                    for (int x = 0; x < l.nx; x++) {
                        int c = l.cell(x, y, z);
                        if (!l.filled[c] || taken[c]) continue;
                        Box b = grow(l, null, 0, taken, x, y, z);
                        if (best == null || b.volume() > best.volume()) best = b;
                    }
            if (best == null) return out;
            claim(l, taken, best);
            out.add(best);
        }
    }

    private static void claim(Level l, boolean[] taken, Box b) {
        for (int z = b.z0; z < b.z1; z++)
            for (int y = b.y0; y < b.y1; y++)
                for (int x = b.x0; x < b.x1; x++) taken[l.cell(x, y, z)] = true;
    }

    private static Box grow(Level l, int[] colours, double tol, boolean[] taken, int x0, int y0, int z0) {
        int[] ref = {colours == null ? -1 : colours[l.cell(x0, y0, z0)]};
        int x1 = x0 + 1;
        while (x1 < l.nx && ok(l, colours, tol, taken, ref, x1, y0, z0)) x1++;
        int y1 = y0 + 1;
        outer:
        while (y1 < l.ny) {
            for (int x = x0; x < x1; x++) if (!ok(l, colours, tol, taken, ref, x, y1, z0)) break outer;
            y1++;
        }
        int z1 = z0 + 1;
        outer:
        while (z1 < l.nz) {
            for (int y = y0; y < y1; y++)
                for (int x = x0; x < x1; x++) if (!ok(l, colours, tol, taken, ref, x, y, z1)) break outer;
            z1++;
        }
        return new Box(x0, y0, z0, x1, y1, z1);
    }

    private static boolean ok(Level l, int[] colours, double tol, boolean[] taken, int[] ref, int x, int y, int z) {
        int c = l.cell(x, y, z);
        if (!l.filled[c] || taken[c]) return false;
        if (colours == null) return true;
        int col = colours[c];
        if (col < 0) return true;
        if (ref[0] < 0) {
            ref[0] = col;
            return true;
        }
        return distance(col, ref[0]) <= tol;
    }

    /** How far apart two colours are: the largest difference in any channel (0..255). */
    static double distance(int a, int b) {
        int dr = Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)), dg = Math.abs(((a >> 8) & 255) - ((b >> 8) & 255));
        int db = Math.abs((a & 255) - (b & 255));
        return Math.max(dr, Math.max(dg, db));
    }

    // ------------------------------------------------------------------------------------------------ mesh

    /**
     * The quads of a part's boxes: each box's open sides pulled in to the samples it holds, faces wholly inside
     * another box dropped, one flat colour a face. {@code fallback}: the colour of a face that saw nothing and whose
     * box saw nothing either.
     */
    static BakedMesh mesh(Level l, List<Box> boxes, int fallback) {
        int nb = boxes.size();
        double[][] lo = new double[nb][3], hi = new double[nb][3];
        for (int i = 0; i < nb; i++) tighten(l, boxes.get(i), lo[i], hi[i]);
        BakedMesh.Builder mb = new BakedMesh.Builder();
        double[][] cs = new double[4][3];
        float[] em = new float[12];
        int[] order = {0, 3, 2, 1};
        double[] sum = new double[4];
        for (int i = 0; i < nb; i++) {
            Box b = boxes.get(i);
            int boxColour = -1;
            for (int d = 0; d < 6; d++) {
                if (inside(lo, hi, i, d)) continue;
                Arrays.fill(sum, 0);
                faceSeen(l, b, d, sum);
                int rgb;
                if (sum[3] > 0) rgb = rgb(sum[0] / sum[3], sum[1] / sum[3], sum[2] / sum[3]);
                else {
                    if (boxColour == -1) boxColour = boxColour(l, b, fallback);
                    rgb = boxColour;
                }
                int f = FACE_OF_DIR[d];
                com.jams.relicforge.core.facsimile.BodyPart.Cube cube = new com.jams.relicforge.core.facsimile.BodyPart.Cube(
                        lo[i].clone(), hi[i].clone(), "skin", java.util.Map.of());
                BodyBaker.corners(cube, f, cs);
                for (int q = 0; q < 4; q++) for (int a = 0; a < 3; a++) em[q * 3 + a] = (float) cs[order[q]][a];
                double[] n = BodyBaker.NORMALS[f];
                mb.add((float) n[0], (float) n[1], (float) n[2], em, BodyBaker.WHITE_U, BodyBaker.WHITE_V, BodyBaker.WHITE_U,
                        BodyBaker.WHITE_V, rgb, f, false, 0xFFFF << 16 | (i & 0x1FFF) << 3 | f);
            }
        }
        return mb.build();
    }

    /**
     * A box's corners in part space: cell bounds, then each side with no filled cell beyond it moved to where the body
     * under the box's cross-section really ends, up to a cell further out (a knee or a foot short of half a cell is
     * still drawn) or in (the cell's empty part isn't).
     */
    private static void tighten(Level l, Box b, double[] lo, double[] hi) {
        int[] c0 = {b.x0, b.y0, b.z0}, c1 = {b.x1, b.y1, b.z1};
        for (int a = 0; a < 3; a++) {
            lo[a] = l.coord(a, c0[a]);
            hi[a] = l.coord(a, c1[a]);
        }
        Samples s = l.s;
        int[] off = {l.offX, l.offY, l.offZ}, size = {s.sx, s.sy, s.sz};
        double[] o = {s.ox, s.oy, s.oz};
        int[] r0 = new int[3], r1 = new int[3], p = new int[3];
        for (int d = 0; d < 6; d++) {
            if (!openSide(l, b, d)) continue;
            int a = d >> 1;
            boolean pos = (d & 1) == 1;
            for (int x = 0; x < 3; x++) {
                r0[x] = Math.max(0, off[x] + c0[x] * l.k);
                r1[x] = Math.min(size[x], off[x] + c1[x] * l.k);
            }
            if (pos) r1[a] = Math.min(size[a], off[a] + (c1[a] + 1) * l.k);
            else r0[a] = Math.max(0, off[a] + (c0[a] - 1) * l.k);
            int u = (a + 1) % 3, v = (a + 2) % 3;
            int found = -1;
            // From the outside in along the axis: the first layer with any body in the cross-section.
            for (int w = pos ? r1[a] - 1 : r0[a]; pos ? w >= r0[a] : w < r1[a]; w += pos ? -1 : 1) {
                p[a] = w;
                boolean any = false;
                for (int i = r0[u]; i < r1[u] && !any; i++) {
                    p[u] = i;
                    for (int j = r0[v]; j < r1[v] && !any; j++) {
                        p[v] = j;
                        any = s.occ[s.idx(p[0], p[1], p[2])];
                    }
                }
                if (any) {
                    found = w;
                    break;
                }
            }
            if (found < 0) continue;
            if (pos) hi[a] = o[a] + (found + 1) * H;
            else lo[a] = o[a] + found * H;
        }
        for (int a = 0; a < 3; a++) if (hi[a] - lo[a] < H) hi[a] = lo[a] + H;
    }

    /** Whether no filled cell touches the box's side in direction d. */
    private static boolean openSide(Level l, Box b, int d) {
        int a = d >> 1;
        int at = (d & 1) == 0 ? (a == 0 ? b.x0 : a == 1 ? b.y0 : b.z0) - 1 : (a == 0 ? b.x1 : a == 1 ? b.y1 : b.z1);
        int[] r0 = {b.x0, b.y0, b.z0}, r1 = {b.x1, b.y1, b.z1};
        r0[a] = at;
        r1[a] = at + 1;
        for (int z = r0[2]; z < r1[2]; z++)
            for (int y = r0[1]; y < r1[1]; y++)
                for (int x = r0[0]; x < r1[0]; x++) if (l.filledAt(x, y, z)) return false;
        return true;
    }

    /** Whether box i's face d (pushed a hair out) lies wholly inside the other boxes (points every half pixel). */
    private static boolean inside(double[][] lo, double[][] hi, int i, int d) {
        int a = d >> 1, u = (a + 1) % 3, v = (a + 2) % 3;
        double plane = (d & 1) == 0 ? lo[i][a] - 0.01 : hi[i][a] + 0.01;
        int nu = Math.max(1, (int) Math.ceil((hi[i][u] - lo[i][u]) / H)), nv = Math.max(1, (int) Math.ceil((hi[i][v] - lo[i][v]) / H));
        // Only boxes the face's plane passes through and whose sides overlap the face can cover it.
        int[] near = new int[lo.length];
        int nn = 0;
        for (int j = 0; j < lo.length; j++) {
            if (j == i || plane < lo[j][a] - 1e-6 || plane > hi[j][a] + 1e-6) continue;
            if (hi[j][u] < lo[i][u] || lo[j][u] > hi[i][u] || hi[j][v] < lo[i][v] || lo[j][v] > hi[i][v]) continue;
            near[nn++] = j;
        }
        if (nn == 0) return false;
        double[] p = new double[3];
        p[a] = plane;
        for (int s = 0; s <= nu; s++) {
            p[u] = Math.min(hi[i][u] - 1e-3, Math.max(lo[i][u] + 1e-3, lo[i][u] + (hi[i][u] - lo[i][u]) * s / nu));
            for (int t = 0; t <= nv; t++) {
                p[v] = Math.min(hi[i][v] - 1e-3, Math.max(lo[i][v] + 1e-3, lo[i][v] + (hi[i][v] - lo[i][v]) * t / nv));
                boolean in = false;
                for (int q = 0; q < nn && !in; q++) {
                    int j = near[q];
                    in = p[0] >= lo[j][0] - 1e-6 && p[0] <= hi[j][0] + 1e-6 && p[1] >= lo[j][1] - 1e-6 && p[1] <= hi[j][1] + 1e-6
                            && p[2] >= lo[j][2] - 1e-6 && p[2] <= hi[j][2] + 1e-6;
                }
                if (!in) return false;
            }
        }
        return true;
    }

    /** What the face in direction d of a box saw: per column across the face, the first cell from outside in that saw it. */
    private static void faceSeen(Level l, Box b, int d, double[] sum) {
        int a = d >> 1, u = (a + 1) % 3, v = (a + 2) % 3;
        int[] lo = {b.x0, b.y0, b.z0}, hi = {b.x1, b.y1, b.z1};
        boolean pos = (d & 1) == 1;
        int[] p = new int[3];
        for (int i = lo[u]; i < hi[u]; i++) {
            for (int j = lo[v]; j < hi[v]; j++) {
                p[u] = i;
                p[v] = j;
                // From one cell outside (thin surface layers just proud of the box) inwards through the box.
                int start = pos ? hi[a] : lo[a] - 1, end = pos ? lo[a] - 1 : hi[a], step = pos ? -1 : 1;
                for (int w = start; w != end; w += step) {
                    p[a] = w;
                    if (!l.in(p[0], p[1], p[2])) continue;
                    if (w == start && l.filled[l.cell(p[0], p[1], p[2])]) continue;   // another box's cell
                    int c = l.cell(p[0], p[1], p[2]);
                    int k = (c * 6 + d) * 4;
                    if (l.acc[k + 3] <= 0 && l.mould[k + 3] <= 0) continue;
                    l.addSeen(c, d, sum);
                    break;
                }
            }
        }
    }

    private static int boxColour(Level l, Box b, int fallback) {
        double[] sum = new double[4];
        for (int z = b.z0; z < b.z1; z++)
            for (int y = b.y0; y < b.y1; y++)
                for (int x = b.x0; x < b.x1; x++) for (int d = 0; d < 6; d++) l.addSeen(l.cell(x, y, z), d, sum);
        return sum[3] > 0 ? rgb(sum[0] / sum[3], sum[1] / sum[3], sum[2] / sum[3]) : fallback;
    }

    /** The part's colour over everything it saw, or {@code fallback}. */
    static int partColour(Level l, int fallback) {
        double[] sum = new double[4];
        for (int c = 0; c < l.cnt.length; c++) for (int d = 0; d < 6; d++) l.addSeen(c, d, sum);
        return sum[3] > 0 ? rgb(sum[0] / sum[3], sum[1] / sum[3], sum[2] / sum[3]) : fallback;
    }

    static int rgb(double r, double g, double b) {
        return clamp((int) Math.round(r), 0, 255) << 16 | clamp((int) Math.round(g), 0, 255) << 8 | clamp((int) Math.round(b), 0, 255);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }
}
