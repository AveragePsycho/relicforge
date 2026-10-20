package com.jams.relicforge.client.archivist.inside.cells;

/**
 * A cell's mesh for one frame, in plain Java so the game ({@link CellRenderer}) and the offline preview
 * (tools/inside_preview/CellSheet) draw exactly the same thing. Blocky, like the rest of the mod's mobs: every part is a
 * box (a cuboid, turned however its bone is), and the lattice is inlaid on box faces as lit strips and pixels. Quads
 * only, in three layers: {@link #TISSUE} lit by the world, {@link #MEMBRANE} lit and see-through (a box shell you see
 * into), {@link #GLOW} at full brightness. Each vertex is {@code x y z nx ny nz r g b a} in the cell's own frame (feet
 * at y 0, facing +z), passed through the current part frame ({@link #frame}).
 *
 * <p>One mesh is reused frame after frame: {@link #clear} it, build, read the layers. Nothing is allocated once its
 * arrays have grown.
 */
public final class CellMesh {
    public static final int TISSUE = 0, MEMBRANE = 1, GLOW = 2, LAYERS = 3, STRIDE = 10;

    private final float[][] data = {new float[4096], new float[4096], new float[4096]};
    private final int[] used = new int[LAYERS];

    /** Scratch for chains: joints (xyz) and segment lengths, filled by the builders. */
    public final float[] joints = new float[3 * 32], lens = new float[32], tmp = new float[3 * 8];

    // the part frame: rotation rows and origin
    private float m00 = 1, m01, m02, m10, m11 = 1, m12, m20, m21, m22 = 1, ox, oy, oz;
    // the paint
    private float pr = 1, pg = 1, pb = 1, pa = 1;
    // the last box, for inlays: centre, axes and half sizes
    private float bcx, bcy, bcz, bxx, bxy, bxz, byx, byy, byz, bzx, bzy, bzz, bhx, bhy, bhz;

    public void clear() {
        used[0] = used[1] = used[2] = 0;
        boxes = 0;
        extra = 0;
        identity();
    }

    /**
     * Keeping faces out of each other's plane (the renderers draw both faces of every quad, so two quads sharing a plane
     * flicker against each other): each box grows by its own small step, by turns of five ({@link #GROW} apart, 0.002
     * at most), so where two boxes' faces would meet in one plane one stands a hair proud; and each further rectangle
     * put on a box (an inlay, a face) lifts a step more than the last, by turns of three, so crossing inlays never share
     * one either. The steps stay under the 0.003 or so the models stack their labels, rims and plates by, so nothing
     * meant to lie on top sinks under. MeshZFightTest checks every mesh for what's left.
     */
    static final float GROW = 0.0005f, LIFT_STEP = 0.0005f;
    /** Boxes so far this frame, and rectangles put on the last box after its own faces. */
    private int boxes, extra;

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
        rot(yaw, pitch, roll);
        m00 = r00;
        m01 = r01;
        m02 = r02;
        m10 = r10;
        m11 = r11;
        m12 = r12;
        m20 = r20;
        m21 = r21;
        m22 = r22;
        ox = x;
        oy = y;
        oz = z;
    }

    private float r00, r01, r02, r10, r11, r12, r20, r21, r22;

    /** Yaw * pitch * roll into r (rows). */
    private void rot(float yaw, float pitch, float roll) {
        float cy = cos(yaw), sy = sin(yaw), cp = cos(pitch), sp = sin(pitch), cr = cos(roll), sr = sin(roll);
        float b00 = cr, b01 = -sr, b02 = 0;
        float b10 = cp * sr, b11 = cp * cr, b12 = -sp;
        float b20 = sp * sr, b21 = sp * cr, b22 = cp;
        r00 = cy * b00 + sy * b20;
        r01 = cy * b01 + sy * b21;
        r02 = cy * b02 + sy * b22;
        r10 = b10;
        r11 = b11;
        r12 = b12;
        r20 = -sy * b00 + cy * b20;
        r21 = -sy * b01 + cy * b21;
        r22 = -sy * b02 + cy * b22;
    }

    /** Where the frame puts local point (x, y, z): into {@code out} at {@code o}. */
    public void at(float x, float y, float z, float[] out, int o) {
        out[o] = ox + m00 * x + m01 * y + m02 * z;
        out[o + 1] = oy + m10 * x + m11 * y + m12 * z;
        out[o + 2] = oz + m20 * x + m21 * y + m22 * z;
    }

    // ---- paint ----------------------------------------------------------------------------------------------------

    /** What the parts that follow are coloured. */
    public CellMesh paint(int rgb) {
        return paint(rgb, 1);
    }

    public CellMesh paint(int rgb, float alpha) {
        pr = (rgb >> 16 & 255) / 255f;
        pg = (rgb >> 8 & 255) / 255f;
        pb = (rgb & 255) / 255f;
        pa = alpha;
        return this;
    }

    // ---- raw output -----------------------------------------------------------------------------------------------

    private void put(int layer, float x, float y, float z, float nx, float ny, float nz) {
        float[] d = data[layer];
        int u = used[layer];
        if (u + STRIDE > d.length) {
            d = java.util.Arrays.copyOf(d, d.length * 2);
            data[layer] = d;
        }
        d[u] = ox + m00 * x + m01 * y + m02 * z;
        d[u + 1] = oy + m10 * x + m11 * y + m12 * z;
        d[u + 2] = oz + m20 * x + m21 * y + m22 * z;
        d[u + 3] = m00 * nx + m01 * ny + m02 * nz;
        d[u + 4] = m10 * nx + m11 * ny + m12 * nz;
        d[u + 5] = m20 * nx + m21 * ny + m22 * nz;
        d[u + 6] = pr;
        d[u + 7] = pg;
        d[u + 8] = pb;
        d[u + 9] = pa;
        used[layer] = u + STRIDE;
    }

    // ---- boxes ----------------------------------------------------------------------------------------------------

    /** A box square to the frame: centre and half sizes. */
    public void box(int layer, float cx, float cy, float cz, float hx, float hy, float hz) {
        box(layer, cx, cy, cz, 1, 0, 0, 0, 1, 0, 0, 0, 1, hx, hy, hz);
    }

    /** A box turned on its own centre: by {@code yaw}, then {@code pitch}, then {@code roll}, as {@link #frame} turns. */
    public void box(int layer, float cx, float cy, float cz, float hx, float hy, float hz, float yaw, float pitch, float roll) {
        rot(yaw, pitch, roll);
        box(layer, cx, cy, cz, r00, r10, r20, r01, r11, r21, r02, r12, r22, hx, hy, hz);
    }

    /**
     * A bone: a box from joint a to joint b, {@code hw} half wide and {@code hh} half high across it, run on past each
     * joint by {@code pad} so a chain of them shows no gaps. Its width lies level (square to up) where it can.
     */
    public void bone(int layer, float ax, float ay, float az, float bx, float by, float bz, float hw, float hh, float pad) {
        float dy = by - ay, l = (float) Math.sqrt((bx - ax) * (bx - ax) + dy * dy + (bz - az) * (bz - az));
        // level where it can; a near-upright bone takes +z for its "up" instead (square bones don't show the switch)
        if (l > 1e-6f && Math.abs(dy) > 0.9f * l) bone(layer, ax, ay, az, bx, by, bz, hw, hh, pad, 0, 0, 1);
        else bone(layer, ax, ay, az, bx, by, bz, hw, hh, pad, 0, 1, 0);
    }

    /** A bone whose width lies square to (ux, uy, uz) and to its own length; its height lies along what's left. */
    public void bone(int layer, float ax, float ay, float az, float bx, float by, float bz, float hw, float hh, float pad,
                     float ux, float uy, float uz) {
        float zx = bx - ax, zy = by - ay, zz = bz - az, l = (float) Math.sqrt(zx * zx + zy * zy + zz * zz);
        if (l < 1e-6f) {
            zx = 0;
            zy = 0;
            zz = 1;
            l = 1e-6f;
        } else {
            zx /= l;
            zy /= l;
            zz /= l;
        }
        // x = up cross z
        float xx = uy * zz - uz * zy, xy = uz * zx - ux * zz, xz = ux * zy - uy * zx;
        float xl = (float) Math.sqrt(xx * xx + xy * xy + xz * xz);
        if (xl < 1e-5f) {
            xx = zz;
            xy = 0;
            xz = -zx;
            xl = (float) Math.sqrt(xx * xx + xz * xz);
            if (xl < 1e-5f) {
                xx = 1;
                xz = 0;
                xl = 1;
            }
        }
        xx /= xl;
        xy /= xl;
        xz /= xl;
        float yx = zy * xz - zz * xy, yy = zz * xx - zx * xz, yz = zx * xy - zy * xx;
        box(layer, (ax + bx) / 2, (ay + by) / 2, (az + bz) / 2, xx, xy, xz, yx, yy, yz, zx, zy, zz, hw, hh, l / 2 + pad);
    }

    /** The bones of a chain: joints {@code from} to {@code to} in {@link #joints}, tapering from w0 to w1 (half sizes). */
    public void chain(int layer, int from, int to, float w0, float w1, float pad) {
        float[] p = joints;
        for (int i = from; i < to; i++) {
            float u = to - from <= 1 ? 0 : (i - from) / (float) (to - from - 1);
            float w = w0 + (w1 - w0) * u;
            bone(layer, p[i * 3], p[i * 3 + 1], p[i * 3 + 2], p[i * 3 + 3], p[i * 3 + 4], p[i * 3 + 5], w, w, pad);
        }
    }

    /** A box on axes x, y, z (unit, square to each other) with half sizes along them. */
    public void box(int layer, float cx, float cy, float cz, float xx, float xy, float xz, float yx, float yy, float yz,
                    float zx, float zy, float zz, float hx, float hy, float hz) {
        bcx = cx;
        bcy = cy;
        bcz = cz;
        bxx = xx;
        bxy = xy;
        bxz = xz;
        byx = yx;
        byy = yy;
        byz = yz;
        bzx = zx;
        bzy = zy;
        bzz = zz;
        float grow = GROW * (boxes++ * 3 % 5);
        bhx = hx + grow;
        bhy = hy + grow;
        bhz = hz + grow;
        extra = 0;
        for (int f = 0; f < 6; f++) rect(layer, f, -1, -1, 1, 1, 0);
    }

    /**
     * A rectangle on a face of the last box (faces 0..5: +x, -x, +y, -y, +z, -z), from (u0, v0) to (u1, v1) in that
     * face's own -1..1 (u along z on the x faces and along x on the others; v along y, or along z on the y faces), lifted
     * {@code lift} off it. With the GLOW layer, an inlay: a lit strip or pixel set into the box.
     */
    public void face(int layer, int f, float u0, float v0, float u1, float v1, float lift) {
        rect(layer, f, u0, v0, u1, v1, lift + LIFT_STEP * (1 + extra++ % 3));
    }

    private void rect(int layer, int f, float u0, float v0, float u1, float v1, float lift) {
        int axis = f >> 1;
        float s = (f & 1) == 0 ? 1 : -1;
        float nx, ny, nz, h, ux, uy, uz, uh, vx, vy, vz, vh;
        if (axis == 0) {
            nx = bxx; ny = bxy; nz = bxz; h = bhx;
            ux = bzx; uy = bzy; uz = bzz; uh = bhz;
            vx = byx; vy = byy; vz = byz; vh = bhy;
        } else if (axis == 1) {
            nx = byx; ny = byy; nz = byz; h = bhy;
            ux = bxx; uy = bxy; uz = bxz; uh = bhx;
            vx = bzx; vy = bzy; vz = bzz; vh = bhz;
        } else {
            nx = bzx; ny = bzy; nz = bzz; h = bhz;
            ux = bxx; uy = bxy; uz = bxz; uh = bhx;
            vx = byx; vy = byy; vz = byz; vh = bhy;
        }
        nx *= s;
        ny *= s;
        nz *= s;
        float c = h + lift;
        float cx = bcx + nx * c, cy = bcy + ny * c, cz = bcz + nz * c;
        corner(layer, cx, cy, cz, ux, uy, uz, u0 * uh, vx, vy, vz, v0 * vh, nx, ny, nz);
        corner(layer, cx, cy, cz, ux, uy, uz, u1 * uh, vx, vy, vz, v0 * vh, nx, ny, nz);
        corner(layer, cx, cy, cz, ux, uy, uz, u1 * uh, vx, vy, vz, v1 * vh, nx, ny, nz);
        corner(layer, cx, cy, cz, ux, uy, uz, u0 * uh, vx, vy, vz, v1 * vh, nx, ny, nz);
    }

    private void corner(int layer, float cx, float cy, float cz, float ux, float uy, float uz, float u, float vx, float vy, float vz,
                        float v, float nx, float ny, float nz) {
        put(layer, cx + ux * u + vx * v, cy + uy * u + vy * v, cz + uz * u + vz * v, nx, ny, nz);
    }

    /** A lit inlay on the last box's face {@code f}: (u0, v0) to (u1, v1) as {@link #face}. */
    public void inlay(int f, float u0, float v0, float u1, float v1) {
        face(GLOW, f, u0, v0, u1, v1, 0.012f);
    }

    /** A lit band round the last box, square to its y, at {@code v} (-1..1 up it), {@code half} thick (of its half height). */
    public void bandY(float v, float half) {
        for (int f : SIDES_Y) inlay(f, -1, v - half, 1, v + half);
    }

    /** A lit band round the last box, square to its z (along a bone), at {@code u} (-1..1 along it), {@code half} thick. */
    public void bandZ(float u, float half) {
        inlay(0, u - half, -1, u + half, 1);
        inlay(1, u - half, -1, u + half, 1);
        inlay(2, -1, u - half, 1, u + half);
        inlay(3, -1, u - half, 1, u + half);
    }

    private static final int[] SIDES_Y = {0, 1, 4, 5};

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
}
