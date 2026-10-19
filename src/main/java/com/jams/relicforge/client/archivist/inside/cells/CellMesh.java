package com.jams.relicforge.client.archivist.inside.cells;

/**
 * A cell's mesh for one frame, in plain Java so the game ({@link CellRenderer}) and the offline preview
 * (tools/inside_preview/CellSheet) draw exactly the same thing. Quads only (a triangle repeats its last corner), in three
 * layers: {@link #TISSUE} lit by the world, {@link #MEMBRANE} lit and see-through, {@link #GLOW} at full brightness (the
 * Blight's lattice, or gold light). Each vertex is {@code x y z nx ny nz r g b a} in the cell's own frame (feet at y 0,
 * facing +z), passed through the current part frame ({@link #frame}).
 *
 * <p>The shapes are made by a few generators, each writing straight into the layer arrays with no allocation once
 * they've grown: lumpy ellipsoids ({@link #blob}) whose lumps move with time, tapered tubes along a path ({@link #tube}),
 * flat ribbons ({@link #ribbon}, {@link #lattice}) and small gems ({@link #gem}). One mesh is reused frame after frame:
 * {@link #clear} it, build, read the layers.
 */
public final class CellMesh {
    public static final int TISSUE = 0, MEMBRANE = 1, GLOW = 2, LAYERS = 3, STRIDE = 10;

    private final float[][] data = {new float[4096], new float[4096], new float[4096]};
    private final int[] used = new int[LAYERS];

    /** Scratch for paths: points (xyz), radii or widths, and per-point normals, filled by the caller before a generator. */
    public final float[] path = new float[3 * 64], rad = new float[64], nrm = new float[3 * 64];

    // the part frame: rotation rows and origin
    private float m00 = 1, m01, m02, m10, m11 = 1, m12, m20, m21, m22 = 1, ox, oy, oz;

    // a blob's grid, kept for the lattice laid over it
    private static final int MAX_GRID = 33 * 33;
    private final float[] gp = new float[MAX_GRID * 3], gl = new float[MAX_GRID];
    private float bcx, bcy, bcz, brx, bry, brz, blump, bt, bfloor;
    private int bseed;

    public void clear() {
        used[0] = used[1] = used[2] = 0;
        identity();
    }

    public int vertices(int layer) {
        return used[layer] / STRIDE;
    }

    /** The layer's vertices, {@link #STRIDE} floats each, {@link #vertices} of them. */
    public float[] data(int layer) {
        return data[layer];
    }

    // ---- the part frame -------------------------------------------------------------------------------------------

    public void identity() {
        frame(0, 0, 0, 0, 0, 0);
    }

    /**
     * Parts that follow are placed at (x, y, z), turned by {@code yaw} round y (+z toward +x), then pitched by
     * {@code pitch} (+z toward -y, leaning forward), then rolled by {@code roll} round their own forward axis.
     */
    public void frame(float x, float y, float z, float yaw, float pitch, float roll) {
        float cy = cos(yaw), sy = sin(yaw), cp = cos(pitch), sp = sin(pitch), cr = cos(roll), sr = sin(roll);
        // R = Yaw * Pitch * Roll, with pitch round x and roll round z
        float a00 = cr, a01 = -sr, a10 = sr, a11 = cr; // roll (z)
        // pitch round x: y' = y cp + z sp ... leaning forward: +z goes down
        float p11 = cp, p12 = -sp, p21 = sp, p22 = cp;
        // P * Roll
        float b00 = a00, b01 = a01, b02 = 0;
        float b10 = p11 * a10, b11 = p11 * a11, b12 = p12;
        float b20 = p21 * a10, b21 = p21 * a11, b22 = p22;
        // Yaw round y: x' = x cy + z sy, z' = -x sy + z cy
        m00 = cy * b00 + sy * b20;
        m01 = cy * b01 + sy * b21;
        m02 = cy * b02 + sy * b22;
        m10 = b10;
        m11 = b11;
        m12 = b12;
        m20 = -sy * b00 + cy * b20;
        m21 = -sy * b01 + cy * b21;
        m22 = -sy * b02 + cy * b22;
        ox = x;
        oy = y;
        oz = z;
    }

    /** Where the frame puts local point (x, y, z): into {@code out} at {@code o}. */
    public void at(float x, float y, float z, float[] out, int o) {
        out[o] = ox + m00 * x + m01 * y + m02 * z;
        out[o + 1] = oy + m10 * x + m11 * y + m12 * z;
        out[o + 2] = oz + m20 * x + m21 * y + m22 * z;
    }

    // ---- raw output -----------------------------------------------------------------------------------------------

    private void put(int layer, float x, float y, float z, float nx, float ny, float nz, float r, float g, float b, float a) {
        float[] d = data[layer];
        int u = used[layer];
        if (u + STRIDE > d.length) {
            d = java.util.Arrays.copyOf(d, d.length * 2);
            data[layer] = d;
        }
        d[u] = ox + m00 * x + m01 * y + m02 * z;
        d[u + 1] = oy + m10 * x + m11 * y + m12 * z;
        d[u + 2] = oz + m20 * x + m21 * y + m22 * z;
        float tx = m00 * nx + m01 * ny + m02 * nz, ty = m10 * nx + m11 * ny + m12 * nz, tz = m20 * nx + m21 * ny + m22 * nz;
        float l = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (l < 1e-6f) {
            tx = 0;
            ty = 1;
            tz = 0;
            l = 1;
        }
        d[u + 3] = tx / l;
        d[u + 4] = ty / l;
        d[u + 5] = tz / l;
        d[u + 6] = r;
        d[u + 7] = g;
        d[u + 8] = b;
        d[u + 9] = a;
        used[layer] = u + STRIDE;
    }

    private void put(int layer, float[] p, int pi, float[] n, int ni, float[] c, int ci, float a) {
        put(layer, p[pi], p[pi + 1], p[pi + 2], n[ni], n[ni + 1], n[ni + 2], c[ci], c[ci + 1], c[ci + 2], a);
    }

    // ---- paints ---------------------------------------------------------------------------------------------------

    /**
     * How a part is painted: its colour, the deeper colour its creases go, how see-through (1 solid), and the light lit
     * through it along its lattice ({@code k} lines each way round, winding {@code m} a radian of latitude).
     */
    public static final class Skin {
        final float r, g, b, dr, dg, db, a, gr, gg, gb, glow, m;
        final int k;

        public Skin(int rgb, int deep, float alpha, int glowRgb, float glow, int k, float m) {
            r = (rgb >> 16 & 255) / 255f;
            g = (rgb >> 8 & 255) / 255f;
            b = (rgb & 255) / 255f;
            dr = (deep >> 16 & 255) / 255f;
            dg = (deep >> 8 & 255) / 255f;
            db = (deep & 255) / 255f;
            a = alpha;
            gr = (glowRgb >> 16 & 255) / 255f;
            gg = (glowRgb >> 8 & 255) / 255f;
            gb = (glowRgb & 255) / 255f;
            this.glow = glow;
            this.k = k;
            this.m = m;
        }

        public Skin(int rgb, int deep, float alpha) {
            this(rgb, deep, alpha, rgb, 0, 0, 0);
        }
    }

    private final float[] col = new float[3];

    /** A skin's colour where its lump is {@code lump} (-1 crease .. 1 swell) and its lattice light is {@code w}. */
    private void paint(Skin s, float lump, float w) {
        float d = clamp(0.25f - lump * 0.5f);
        float r = s.r + (s.dr - s.r) * d, g = s.g + (s.dg - s.g) * d, b = s.b + (s.db - s.b) * d;
        float k = w * s.glow;
        col[0] = r + (s.gr - r) * k;
        col[1] = g + (s.gg - g) * k;
        col[2] = b + (s.gb - b) * k;
    }

    /** How near a point (by longitude and latitude) lies to a lattice line: 1 on it, falling to 0 between. */
    static float latticeW(int k, float m, float lon, float lat) {
        if (k == 0) return 0;
        float a = 0.5f + 0.5f * cos(k * lon + m * lat), b = 0.5f + 0.5f * cos(k * lon - m * lat);
        a *= a;
        a *= a;
        a *= a;
        b *= b;
        b *= b;
        b *= b;
        return Math.max(a, b);
    }

    // ---- generators -----------------------------------------------------------------------------------------------

    /** The lumps of a blob: about -1..1 over its surface, slowly moving with {@code t}. */
    static float lump(float x, float y, float z, float t, int seed) {
        float p = seed * 0.6180339f;
        return 0.45f * sin(2.1f * x + 1.3f * y + p * 6.1f + t * 0.9f)
                + 0.3f * sin(3.3f * y - 2.4f * z + p * 3.7f - t * 0.7f)
                + 0.25f * sin(4.6f * z + 3.1f * x + p * 9.3f + t * 1.1f)
                + 0.18f * sin(6.7f * (x - y) + 2.3f * z + p * 4.9f - t * 1.3f);
    }

    /**
     * A lumpy ellipsoid: centre, radii, how lumpy ({@code lump} of its radius), {@code t} moves the lumps, {@code seed}
     * makes it its own. Below {@code floor} (local y) it squashes flat, as a cell resting on the ground does; NaN for none.
     * {@code lat} rings by {@code lon} segments.
     */
    public void blob(int layer, Skin s, int lat, int lon, float cx, float cy, float cz, float rx, float ry, float rz,
                     float lump, float t, int seed, float floor) {
        if ((lat + 1) * lon > MAX_GRID) throw new IllegalArgumentException("blob too fine");
        bcx = cx;
        bcy = cy;
        bcz = cz;
        brx = rx;
        bry = ry;
        brz = rz;
        blump = lump;
        bt = t;
        bseed = seed;
        bfloor = floor;
        float[] p = gp, l = gl;
        for (int i = 0; i <= lat; i++) {
            float v = -HALF_PI + PI * i / lat, cv = cos(v), sv = sin(v);
            for (int j = 0; j < lon; j++) {
                float u = TAU * j / lon;
                int k = i * lon + j;
                surface(p, k * 3, cv * cos(u), sv, cv * sin(u), 0);
                l[k] = lastLump;
            }
        }
        float[] n = nrm2;
        for (int i = 0; i <= lat; i++) {
            float v = -HALF_PI + PI * i / lat, cv = cos(v), sv = sin(v);
            for (int j = 0; j < lon; j++) {
                int k = i * lon + j;
                float nx, ny, nz;
                if (i == 0 || i == lat) {
                    nx = 0;
                    ny = i == 0 ? -1 : 1;
                    nz = 0;
                } else {
                    int jp = i * lon + (j + 1) % lon, jm = i * lon + (j + lon - 1) % lon, ip = (i + 1) * lon + j, im = (i - 1) * lon + j;
                    float ux = p[jp * 3] - p[jm * 3], uy = p[jp * 3 + 1] - p[jm * 3 + 1], uz = p[jp * 3 + 2] - p[jm * 3 + 2];
                    float vx = p[ip * 3] - p[im * 3], vy = p[ip * 3 + 1] - p[im * 3 + 1], vz = p[ip * 3 + 2] - p[im * 3 + 2];
                    nx = vy * uz - vz * uy;
                    ny = vz * ux - vx * uz;
                    nz = vx * uy - vy * ux;
                    // the flattened underside faces down whatever its lumps say
                    float u = TAU * j / lon;
                    float ex = cv * cos(u) / rx, ey = sv / ry, ez = cv * sin(u) / rz;
                    if (nx * ex + ny * ey + nz * ez < 0) {
                        nx = -nx;
                        ny = -ny;
                        nz = -nz;
                    }
                }
                n[k * 3] = nx;
                n[k * 3 + 1] = ny;
                n[k * 3 + 2] = nz;
            }
        }
        for (int i = 0; i < lat; i++) {
            float v0 = -HALF_PI + PI * i / lat, v1 = -HALF_PI + PI * (i + 1) / lat;
            for (int j = 0; j < lon; j++) {
                int j1 = (j + 1) % lon;
                int a = i * lon + j, b = i * lon + j1, c = (i + 1) * lon + j1, d = (i + 1) * lon + j;
                float u0 = TAU * j / lon, u1 = TAU * (j + 1) / lon;
                vtx(layer, s, a, u0, v0);
                vtx(layer, s, d, u0, v1);
                vtx(layer, s, c, u1, v1);
                vtx(layer, s, b, u1, v0);
            }
        }
    }

    private final float[] nrm2 = new float[MAX_GRID * 3];

    private void vtx(int layer, Skin s, int k, float u, float v) {
        paint(s, gl[k], latticeW(s.k, s.m, u, v));
        put(layer, gp, k * 3, nrm2, k * 3, col, 0, s.a);
    }

    private float lastLump;

    /** The last blob's surface along unit direction (dx, dy, dz), lifted off it by {@code lift}: into {@code out}. */
    private void surface(float[] out, int o, float dx, float dy, float dz, float lift) {
        float L = lump(dx, dy, dz, bt, bseed);
        lastLump = L;
        float k = 1 + blump * L;
        float x = dx * brx * k, y = dy * bry * k, z = dz * brz * k;
        if (lift != 0) {
            float ex = dx / brx, ey = dy / bry, ez = dz / brz, l = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
            x += ex / l * lift;
            y += ey / l * lift;
            z += ez / l * lift;
        }
        y += bcy;
        if (bfloor == bfloor && y < bfloor) y = bfloor - (bfloor - y) * 0.22f;
        out[o] = bcx + x;
        out[o + 1] = y;
        out[o + 2] = bcz + z;
    }

    /**
     * The lattice over the last blob as lit strips: {@code k} lines each way, winding {@code m} (as its {@link Skin}),
     * from latitude {@code lat0} to {@code lat1}, {@code segs} pieces each, {@code width} wide, {@code lift} off it,
     * turned {@code spin} round. {@code node} > 0 puts a gem of that size where lines cross.
     */
    public void lattice(int layer, int rgb, int k, float m, float lat0, float lat1, int segs, float width, float lift, float spin, float node) {
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        for (int dir = -1; dir <= 1; dir += 2) {
            for (int j = 0; j < k; j++) {
                for (int i = 0; i <= segs; i++) {
                    float lat = lat0 + (lat1 - lat0) * i / segs, lon = (TAU * j - dir * m * lat) / k + spin;
                    float cv = cos(lat), dx = cv * cos(lon), dy = sin(lat), dz = cv * sin(lon);
                    surface(path, i * 3, dx, dy, dz, lift);
                    nrm[i * 3] = dx / brx;
                    nrm[i * 3 + 1] = dy / bry;
                    nrm[i * 3 + 2] = dz / brz;
                    rad[i] = width;
                }
                ribbonRaw(layer, r, g, b, 1, segs + 1, 0, 0, 0);
            }
        }
        if (node <= 0 || m == 0) return;
        float step = PI / m;
        for (float lat = (float) Math.ceil(lat0 / step) * step; lat <= lat1; lat += step) {
            // the two ways' lines cross at every multiple of pi/m of latitude
            for (int j = 0; j < k; j++) {
                float lon = (TAU * j - m * lat) / k + spin;
                float cv = cos(lat);
                surface(scratch, 0, cv * cos(lon), sin(lat), cv * sin(lon), lift);
                gemRaw(layer, r, g, b, scratch[0], scratch[1], scratch[2], node, node, node);
            }
        }
    }

    private final float[] scratch = new float[6];

    /** A tapered tube along {@link #path} (radii in {@link #rad}): {@code count} points, {@code sides} round. */
    public void tube(int layer, Skin s, int count, int sides, float stripe) {
        float[] p = path;
        // first normal: anything square to the first leg
        float tx = p[3] - p[0], ty = p[4] - p[1], tz = p[5] - p[2];
        float nx, ny, nz;
        if (Math.abs(ty) < 0.9f * (float) Math.sqrt(tx * tx + ty * ty + tz * tz)) {
            nx = -tz;
            ny = 0;
            nz = tx;
        } else {
            nx = 1;
            ny = 0;
            nz = 0;
        }
        float[] ring = tubeRing;
        if (ring.length < count * sides * 6) ring = tubeRing = new float[count * sides * 6];
        for (int i = 0; i < count; i++) {
            int a = Math.max(0, i - 1) * 3, b = Math.min(count - 1, i + 1) * 3;
            tx = p[b] - p[a];
            ty = p[b + 1] - p[a + 1];
            tz = p[b + 2] - p[a + 2];
            float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (tl < 1e-6f) tl = 1;
            tx /= tl;
            ty /= tl;
            tz /= tl;
            float d = nx * tx + ny * ty + nz * tz;
            nx -= tx * d;
            ny -= ty * d;
            nz -= tz * d;
            float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (nl < 1e-6f) nl = 1;
            nx /= nl;
            ny /= nl;
            nz /= nl;
            float bx = ty * nz - tz * ny, by = tz * nx - tx * nz, bz = tx * ny - ty * nx;
            for (int j = 0; j < sides; j++) {
                float ang = TAU * j / sides, c = cos(ang), sn = sin(ang);
                float rx = nx * c + bx * sn, ry = ny * c + by * sn, rz = nz * c + bz * sn;
                int o = (i * sides + j) * 6;
                ring[o] = p[i * 3] + rx * rad[i];
                ring[o + 1] = p[i * 3 + 1] + ry * rad[i];
                ring[o + 2] = p[i * 3 + 2] + rz * rad[i];
                ring[o + 3] = rx;
                ring[o + 4] = ry;
                ring[o + 5] = rz;
            }
        }
        for (int i = 0; i + 1 < count; i++) {
            for (int j = 0; j < sides; j++) {
                int j1 = (j + 1) % sides;
                tubeV(layer, s, ring, i, j, sides, count, stripe);
                tubeV(layer, s, ring, i + 1, j, sides, count, stripe);
                tubeV(layer, s, ring, i + 1, j1, sides, count, stripe);
                tubeV(layer, s, ring, i, j1, sides, count, stripe);
            }
        }
    }

    private float[] tubeRing = new float[64 * 8 * 6];

    private void tubeV(int layer, Skin s, float[] ring, int i, int j, int sides, int count, float stripe) {
        int o = (i * sides + j) * 6;
        // creased a little along it, and lit along its back where it carries the lattice
        float lump = 0.2f * sin(i * 1.9f + j * 2.3f);
        float cj = Math.max(0, cos(TAU * j / sides));
        float w = stripe > 0 ? stripe * cj * cj * cj : 0;
        paint(s, lump, w);
        if (stripe > 0) {
            float k = w * s.glow;
            col[0] += (s.gr - col[0]) * k;
            col[1] += (s.gg - col[1]) * k;
            col[2] += (s.gb - col[2]) * k;
        }
        put(layer, ring, o, ring, o + 3, col, 0, s.a);
    }

    /**
     * A flat strip along {@link #path}, {@link #rad} wide at each point, facing (fx, fy, fz); all zero faces it along
     * {@link #nrm} at each point instead (a strip laid over a surface).
     */
    public void ribbon(int layer, int rgb, float alpha, int count, float fx, float fy, float fz) {
        ribbonRaw(layer, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha, count, fx, fy, fz);
    }

    private void ribbonRaw(int layer, float r, float g, float b, float alpha, int count, float fx, float fy, float fz) {
        float[] p = path;
        float pax = 0, pay = 0, paz = 0, pbx = 0, pby = 0, pbz = 0, pnx = 0, pny = 0, pnz = 0;
        for (int i = 0; i < count; i++) {
            int a = Math.max(0, i - 1) * 3, c = Math.min(count - 1, i + 1) * 3;
            float tx = p[c] - p[a], ty = p[c + 1] - p[a + 1], tz = p[c + 2] - p[a + 2];
            float nx = fx, ny = fy, nz = fz;
            if (nx == 0 && ny == 0 && nz == 0) {
                nx = nrm[i * 3];
                ny = nrm[i * 3 + 1];
                nz = nrm[i * 3 + 2];
            }
            float sx = ty * nz - tz * ny, sy = tz * nx - tx * nz, sz = tx * ny - ty * nx;
            float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sl < 1e-6f) sl = 1;
            float h = rad[i] * 0.5f / sl;
            float ax = p[i * 3] - sx * h, ay = p[i * 3 + 1] - sy * h, az = p[i * 3 + 2] - sz * h;
            float bx = p[i * 3] + sx * h, by = p[i * 3 + 1] + sy * h, bz = p[i * 3 + 2] + sz * h;
            if (i > 0) {
                put(layer, pax, pay, paz, pnx, pny, pnz, r, g, b, alpha);
                put(layer, ax, ay, az, nx, ny, nz, r, g, b, alpha);
                put(layer, bx, by, bz, nx, ny, nz, r, g, b, alpha);
                put(layer, pbx, pby, pbz, pnx, pny, pnz, r, g, b, alpha);
            }
            pax = ax;
            pay = ay;
            paz = az;
            pbx = bx;
            pby = by;
            pbz = bz;
            pnx = nx;
            pny = ny;
            pnz = nz;
        }
    }

    /** A small double pyramid (a glowing granule, a lit tip, a shard), radii along x, y, z. */
    public void gem(int layer, int rgb, float cx, float cy, float cz, float rx, float ry, float rz) {
        gemRaw(layer, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, cx, cy, cz, rx, ry, rz);
    }

    private void gemRaw(int layer, float r, float g, float b, float cx, float cy, float cz, float rx, float ry, float rz) {
        for (int q = 0; q < 8; q++) {
            float sx = (q & 1) == 0 ? 1 : -1, sy = (q & 2) == 0 ? 1 : -1, sz = (q & 4) == 0 ? 1 : -1;
            float nx = sx / rx, ny = sy / ry, nz = sz / rz;
            put(layer, cx + sx * rx, cy, cz, nx, ny, nz, r, g, b, 1);
            put(layer, cx, cy + sy * ry, cz, nx, ny, nz, r, g, b, 1);
            put(layer, cx, cy, cz + sz * rz, nx, ny, nz, r, g, b, 1);
            put(layer, cx, cy, cz + sz * rz, nx, ny, nz, r, g, b, 1);
        }
    }

    /** A shard: a long gem from (x0, y0, z0) to (x1, y1, z1), {@code r} thick at its widest. */
    public void shard(int layer, Skin s, float x0, float y0, float z0, float x1, float y1, float z1, float r) {
        path[0] = x0;
        path[1] = y0;
        path[2] = z0;
        path[3] = x0 + (x1 - x0) * 0.3f;
        path[4] = y0 + (y1 - y0) * 0.3f;
        path[5] = z0 + (z1 - z0) * 0.3f;
        path[6] = x1;
        path[7] = y1;
        path[8] = z1;
        rad[0] = r * 0.6f;
        rad[1] = r;
        rad[2] = 0;
        tube(layer, s, 3, 5, 0);
    }

    // ---- maths ----------------------------------------------------------------------------------------------------

    public static final float PI = (float) Math.PI, TAU = PI * 2, HALF_PI = PI / 2;
    private static final float[] SIN = new float[4096];

    static {
        for (int i = 0; i < SIN.length; i++) SIN[i] = (float) Math.sin(i * Math.PI * 2 / SIN.length);
    }

    public static float sin(float a) {
        return SIN[(int) (a * (4096 / TAU) + (a < 0 ? -0.5f : 0.5f)) & 4095];
    }

    public static float cos(float a) {
        return sin(a + HALF_PI);
    }

    static float clamp(float x) {
        return x < 0 ? 0 : x > 1 ? 1 : x;
    }
}
