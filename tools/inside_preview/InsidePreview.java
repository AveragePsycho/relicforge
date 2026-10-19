import com.jams.relicforge.client.archivist.SkyQuads;
import com.jams.relicforge.client.archivist.SkySink;
import com.jams.relicforge.client.archivist.WitnessMesh;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Offline previews of the Return fought inside the Archivist (Jams 2026-10-19, I1-I14 all A): the body with its three
 * inner rings as ring worlds, standing on ring one, a district, and the cells. The body and every ring seen from inside
 * come from the game's own {@link WitnessMesh} (its ring-world look, {@code Look.worlds}), scaled to blocks by
 * {@link WitnessMesh#INSIDE} and painted as sky; the near ground is blocks with fog, as the game would draw them, so
 * where the flat ground meets the painted arch shows here as it would in game. Run through render.sh.
 *
 *   body <png>       the body now, and its inner rings as ring worlds (all held, then partly won back), close on ring one
 *   ring <png>       standing on ring one: along the band, and looking up at the sun-eye and the rings inside
 *   district <png>   a district round its sealed great eye: bulkhead and iris door, batteries, spawners, a Font well, cells
 *   cells <png>      the cell roster, blighted and won back (the first boxes)
 *   cells-ring2 <png> ring two's Echoes and Censors (CellRing2)
 *   cells2 <png>     the cell roster from the game's own cell meshes (CellSheet): blocks moved by IK, close on an Engulfer, motion frames
 */
public class InsidePreview {
    static final int W = ArchivistPreview.W, H = ArchivistPreview.H;

    // ---- the body, from outside -----------------------------------------------------------------------------------

    static void body(String out) throws Exception {
        BufferedImage sheet = new BufferedImage(W * 3, H * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        WitnessMesh.Look l = ArchivistPreview.look;
        ArchivistPreview.screenSun = false;
        ArchivistPreview.tear.t = -1;
        ArchivistPreview.core = new float[] {0, 12000, 0};
        l.blight = 0.7f;
        l.open = 1;
        l.eyes = 0.45f;
        l.reach = 0;
        l.reachTo = null;
        String[] names = {"now (rf425): six plain rings", "the inner three as ring worlds (whole body)",
                "inner three only (outer rings, hubs, arms left out): all the Blight's",
                "inner three only, won back: ring one's districts 1-3 gold, two great eyes open",
                "close on ring one's floor: districts, sockets, bulkheads, grafted ground",
                "close on ring one, won back: a cleansed district round its open great eye"};
        for (int i = 0; i < 6; i++) {
            l.worlds = i == 0 ? 0 : 1;
            l.cleansed = new int[3];
            l.eyesOpen = new int[3];
            l.grafts = grafts();
            l.detail = i >= 4 ? 6 : 1;
            if (i == 3 || i == 5) {
                l.cleansed[2] = 0b000111;
                l.eyesOpen[2] = 0b000011;
                l.cleansed[1] = 0b000001;
            }
            l.time = 400;
            boolean innerOnly = i == 2 || i == 3;
            if (i >= 4) {
                // just over ring one's floor, looking along it toward district 1's great eye
                float[] p = WitnessMesh.ringPoint(l, 2, i == 4 ? 0.40f : 0.33f), q = WitnessMesh.ringPoint(l, 2, i == 4 ? 0.25f : 0.24f);
                float fr = WitnessMesh.floorR(2);
                float[] pe = mul(n(p), fr - (i == 4 ? 1500 : 700)), qe = mul(n(q), fr - 100);
                float[] co = ArchivistPreview.core;
                ArchivistPreview.lookToward(co[0] + pe[0], co[1] + pe[1], co[2] + pe[2], co[0] + qe[0], co[1] + qe[1], co[2] + qe[2], 75);
            } else {
                float[] v = innerOnly ? VIEW_IN : VIEW;
                ArchivistPreview.lookToward(v[0], v[1], v[2], 0, 12000, 0, v[3]);
            }
            l.arms = !innerOnly;
            BufferedImage img = bodyFrame(400, innerOnly);
            g.drawImage(img, (i % 3) * W, (i / 3) * H, null);
            label(g, names[i], (i % 3) * W, (i / 3) * H);
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
    }

    /** The body alone on the dark, as from beyond the wall; {@code innerOnly} leaves out everything past ring one. */
    static BufferedImage bodyFrame(double tick, boolean innerOnly) {
        int w = ArchivistPreview.w, h = ArchivistPreview.h;
        float[] cam = ArchivistPreview.cam, core = ArchivistPreview.core;
        ArchivistPreview.buf = new float[w * h * 3];
        for (int py = 0; py < h; py++) for (int px = 0; px < w; px++) ArchivistPreview.put(px, py, ArchivistPreview.outside(ArchivistPreview.ray(px, py)));
        WitnessMesh.Look l = ArchivistPreview.look;
        SkyQuads q = new SkyQuads();
        l.time = tick;
        l.ex = cam[0] - core[0];
        l.ey = cam[1] - core[1];
        l.ez = cam[2] - core[2];
        l.dish = 0.6f;
        WitnessMesh.build(l, q.at(core[0], core[1], core[2]));
        float keep = WitnessMesh.floorR(2) + 380;
        q.drawSorted(cam[0], cam[1], cam[2], innerOnly ? (qs, i) -> {
            double dx = qs.cx(i) - core[0], dy = qs.cy(i) - core[1], dz = qs.cz(i) - core[2];
            return Math.sqrt(dx * dx + dy * dy + dz * dz) < keep;
        } : null, ArchivistPreview::raster);
        return ArchivistPreview.image();
    }

    static float[] VIEW = {f("VX", -9000), f("VY", 7000), f("VZ", 6000), f("VF", 62)},
            VIEW_IN = {f("IX", -8500), f("IY", 6500), f("IZ", 5500), f("IF", 50)};

    static float f(String k, float d) {
        String v = System.getenv(k);
        return v == null ? d : Float.parseFloat(v);
    }

    /** Act 1's cores grafted onto the rings, in the order they were taken: ring one gets most. */
    static float[][] grafts() {
        List<float[]> g = new ArrayList<>();
        for (int k = 0; k < 26; k++) {
            int ring = k < 16 ? 2 : k < 22 ? 1 : 0;
            float f = ArchivistPreview.hash(k, 3, 61);
            // keep them off the great eyes' sockets
            float d = f * WitnessMesh.DISTRICTS;
            if (Math.abs(d - Math.floor(d) - 0.5f) < 0.12f) f += 0.03f;
            g.add(new float[] {ring, f, ArchivistPreview.hash(k, 4, 62) * 1.4f - 0.7f, 14 + 14 * ArchivistPreview.hash(k, 5, 63)});
        }
        return g.toArray(new float[0][]);
    }

    // ---- standing inside: the frame of ring one under your feet ---------------------------------------------------

    /** Where on ring one you stand (0..1 round it): district 1's near edge, toward its great eye. */
    static float STAND = (1 + 0.5f) / WitnessMesh.DISTRICTS - 150 / 2048f;
    static float[] ex, et, ez;
    static final float K = WitnessMesh.INSIDE;

    /** Sets the frame: ring one's floor under you at {@link #STAND}, x along it, y up toward the core, z across. */
    static void stand(WitnessMesh.Look l) {
        float[] p0 = WitnessMesh.ringPoint(l, 2, STAND), p1 = WitnessMesh.ringPoint(l, 2, STAND + 0.25f);
        ex = n(p0);
        et = n(p1);
        ez = cross(ex, et);
    }

    /** Body units (round the core) to blocks round your feet. */
    static float[] toWorld(float x, float y, float z) {
        float fr = WitnessMesh.floorR(2);
        float rx = x - ex[0] * fr, ry = y - ex[1] * fr, rz = z - ex[2] * fr;
        return new float[] {K * (rx * et[0] + ry * et[1] + rz * et[2]), -K * (rx * ex[0] + ry * ex[1] + rz * ex[2]), K * (rx * ez[0] + ry * ez[1] + rz * ez[2])};
    }

    /** Where the core is, in blocks round your feet. */
    static float[] coreAt() {
        return toWorld(0, 0, 0);
    }

    /** What the game's sky would paint inside: the body seen from where you stand, near ring one cut out for the blocks. */
    static void insideSky(WitnessMesh.Look l, double tick, float cut) {
        int w = ArchivistPreview.w, h = ArchivistPreview.h;
        ArchivistPreview.buf = new float[w * h * 3];
        float[] cam = ArchivistPreview.cam;
        // the dark round it, lit warm by the core
        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                float[] d = ArchivistPreview.ray(px, py);
                float[] c = coreAt();
                float[] toC = n(new float[] {c[0] - cam[0], c[1] - cam[1], c[2] - cam[2]});
                float glow = (float) Math.pow(Math.max(0, d[0] * toC[0] + d[1] * toC[1] + d[2] * toC[2]), 6);
                ArchivistPreview.put(px, py, new float[] {0.07f + 0.25f * glow, 0.05f + 0.16f * glow, 0.05f + 0.06f * glow});
            }
        }
        l.time = tick;
        float[] fr = WitnessMesh.ringPoint(l, 2, STAND);
        float[] me = mul(n(fr), WitnessMesh.floorR(2));
        l.ex = me[0];
        l.ey = me[1];
        l.ez = me[2];
        l.dish = 0;
        l.arms = true;
        SkyQuads q = new SkyQuads();
        SkySink into = (x, y, z, r, g, b, a) -> {
            float[] p = bend(toWorld(x, y, z), cut);
            q.v(p[0], p[1], p[2], r, g, b, a);
        };
        WitnessMesh.build(l, into);
        q.drawSorted(cam[0], cam[1], cam[2], (qs, i) -> {
            float cx = qs.cx(i), cy = qs.cy(i), cz = qs.cz(i);
            // what the blocks draw instead: ring one's floor and walls round you, and anything under the floor
            if (Math.hypot(cx, cz) < cut && cy < WitnessMesh.BULKHEAD + 4) return false;
            return true;
        }, ArchivistPreview::raster);
        // the mist the body's light makes low over the floor, where the blocks' fog meets the painted arch
        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                float[] d = ArchivistPreview.ray(px, py);
                float el = (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, d[1]))));
                float m = 1 - smooth((el - HAZE_EL + 4) / 4);
                if (m > 0) ArchivistPreview.blend(px, py, HAZE, m);
            }
        }
    }

    /**
     * The game's ground inside is flat as far as it draws (the band loops in x; it can't curve), so the painted arch
     * would start in the air where the blocks stop. The sky bends ring one's floor down to meet the fog instead: near
     * the cut it sits on the horizon, and it rises into its true arch over the next few hundred blocks. Only what lies
     * near ring one's floor bends; the rings inside and the core stay where they are.
     */
    static float[] bend(float[] p, float cut) {
        float R = WitnessMesh.floorR(2) * K;
        float dy = R - p[1];
        float fromCentre = (float) Math.sqrt(p[0] * p[0] + dy * dy);
        float w = smooth((fromCentre - (R - 90)) / 50);
        if (w <= 0) return p;
        float s = R * (float) Math.abs(Math.atan2(p[0], dy));
        float yCut = R * (1 - (float) Math.cos(cut / R));
        float drop = yCut * (1 - smooth((s - cut) / 520));
        return new float[] {p[0], p[1] - drop * w, p[2]};
    }

    static final float[] HAZE = {0.93f, 0.85f, 0.7f};
    static float HAZE_EL = 7, FOG0 = 80, FOG1 = 200;

    // ---- the world pass: blocks with fog over the sky -------------------------------------------------------------

    static final class Blocks {
        final Map<Long, float[]> at = new HashMap<>();

        static long key(int x, int y, int z) {
            return ((long) (x + 1_000_000) << 40) | ((long) (z + 1_000_000) << 16) | ((y + 1024) & 0xFFFF);
        }

        void put(int x, int y, int z, float[] col) {
            at.put(key(x, y, z), col);
        }

        boolean has(int x, int y, int z) {
            return at.containsKey(key(x, y, z));
        }

        void draw() {
            int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
            float[] cam = ArchivistPreview.cam;
            for (Map.Entry<Long, float[]> e : at.entrySet()) {
                long k = e.getKey();
                int x = (int) (k >>> 40) - 1_000_000, z = (int) ((k >>> 16) & 0xFFFFFF) - 1_000_000, y = (int) (k & 0xFFFF) - 1024;
                for (int d = 0; d < 6; d++) {
                    int[] o = dirs[d];
                    // faces turned away from the camera never show
                    float toward = o[0] * (cam[0] - (x + 0.5f + o[0] * 0.5f)) + o[1] * (cam[1] - (y + 0.5f + o[1] * 0.5f)) + o[2] * (cam[2] - (z + 0.5f + o[2] * 0.5f));
                    if (toward <= 0) continue;
                    if (has(x + o[0], y + o[1], z + o[2])) continue;
                    face(x, y, z, d, e.getValue());
                }
            }
        }
    }

    /** The core's light comes from straight up: tops bright, sides less, undersides dark but for the floor's glow. */
    static float[] lit(float[] base, float[] n) {
        float k = n[1] > 0 ? 1f : n[1] < 0 ? 0.5f : 0.8f + 0.08f * n[0];
        return new float[] {base[0] * k, base[1] * k, base[2] * k};
    }

    static float[] fog(float[] c, float x, float y, float z) {
        float[] cam = ArchivistPreview.cam;
        float d = (float) Math.sqrt((x - cam[0]) * (x - cam[0]) + (y - cam[1]) * (y - cam[1]) + (z - cam[2]) * (z - cam[2]));
        float m = smooth((d - FOG0) / (FOG1 - FOG0));
        return new float[] {c[0] + (HAZE[0] - c[0]) * m, c[1] + (HAZE[1] - c[1]) * m, c[2] + (HAZE[2] - c[2]) * m};
    }

    static void face(float x, float y, float z, int d, float[] col) {
        float[][] q = ReturnPreview.faceQuad(x, y, z, d, 1);
        float[] nn = {0, 0, 0};
        nn[d / 2] = d % 2 == 0 ? 1 : -1;
        float[] c = col.length > 3 ? col : lit(col, nn);
        ReturnPreview.poly(q, fog(c, x + 0.5f, y + 0.5f, z + 0.5f), 1, ReturnPreview.OPAQUE);
    }

    /** A box (world corners), shaded or glowing, fogged. */
    static void box(float[] lo, float[] hi, float[] col, boolean glow) {
        float x = lo[0], y = lo[1], z = lo[2], X = hi[0], Y = hi[1], Z = hi[2];
        float[][][] f = {
                {{X, y, z}, {X, Y, z}, {X, Y, Z}, {X, y, Z}}, {{x, y, z}, {x, y, Z}, {x, Y, Z}, {x, Y, z}},
                {{x, Y, z}, {x, Y, Z}, {X, Y, Z}, {X, Y, z}}, {{x, y, z}, {X, y, z}, {X, y, Z}, {x, y, Z}},
                {{x, y, Z}, {X, y, Z}, {X, Y, Z}, {x, Y, Z}}, {{x, y, z}, {x, Y, z}, {X, Y, z}, {X, y, z}}};
        float[][] ns = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        float mx = (x + X) / 2, my = (y + Y) / 2, mz = (z + Z) / 2;
        for (int i = 0; i < 6; i++) ReturnPreview.poly(f[i], fog(glow ? col : lit(col, ns[i]), mx, my, mz), 1, ReturnPreview.OPAQUE);
    }

    /** A box turned by {@code yaw} round its own centre's vertical. */
    static void tbox(float cx, float cy, float cz, float hx, float hy, float hz, float yaw, float[] col, boolean glow) {
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        float[][] p = new float[8][];
        int n = 0;
        for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) for (int k = -1; k <= 1; k += 2) {
            float x = i * hx, z = k * hz;
            p[n++] = new float[] {cx + x * c - z * s, cy + j * hy, cz + x * s + z * c};
        }
        int[][] faces = {{4, 6, 7, 5}, {0, 1, 3, 2}, {2, 3, 7, 6}, {0, 4, 5, 1}, {1, 5, 7, 3}, {0, 2, 6, 4}};
        float[][] ns = {{c, 0, s}, {-c, 0, -s}, {0, 1, 0}, {0, -1, 0}, {-s, 0, c}, {s, 0, -c}};
        for (int i = 0; i < 6; i++) {
            float[][] q = {p[faces[i][0]], p[faces[i][1]], p[faces[i][2]], p[faces[i][3]]};
            ReturnPreview.poly(q, fog(glow ? col : lit(col, ns[i]), cx, cy, cz), 1, ReturnPreview.OPAQUE);
        }
    }

    /** Light added along a beam (Font poured, a light bridge). */
    static void beam(float[] a, float[] b, float r, float[] col, float alpha) {
        float[] cam = ArchivistPreview.cam;
        float[] d = n(sub(b, a));
        float[] toCam = n(sub(cam, mul(add(a, b), 0.5f)));
        float[] side = n(cross(d, toCam));
        for (float k : new float[] {1f, 0.45f}) {
            float rr = r * (k == 1 ? 1 : 2.2f);
            ReturnPreview.poly(new float[][] {add(a, mul(side, -rr)), add(a, mul(side, rr)), add(b, mul(side, rr)), add(b, mul(side, -rr))}, col, alpha * k, ReturnPreview.ADD);
        }
    }

    /** A flat glowing disc (a pool's surface, a socket's light), added. */
    static void disc(float cx, float y, float cz, float r, float[] col, float alpha) {
        int n = 28;
        for (int i = 0; i < n; i++) {
            double a0 = Math.PI * 2 * i / n, a1 = Math.PI * 2 * (i + 1) / n;
            ReturnPreview.poly(new float[][] {{cx, y, cz}, {cx + (float) Math.cos(a0) * r, y, cz + (float) Math.sin(a0) * r},
                    {cx + (float) Math.cos(a1) * r, y, cz + (float) Math.sin(a1) * r}}, col, alpha, ReturnPreview.ADD);
        }
    }

    // ---- palette --------------------------------------------------------------------------------------------------

    static final float[] TISSUE = rgb(0xD8C3A2), TISSUE_DEEP = rgb(0xA88B6A), TISSUE_DARK = rgb(0x7C6248), PLATE = rgb(0xB8964E),
            PLATE_DEEP = rgb(0x8E7444), CHITIN = rgb(0x1A1C23), CHITIN_EDGE = rgb(0x2A2D38), GRASS = rgb(0x4E7A2E),
            GRASS_DEEP = rgb(0x2E5A22), DIRT = rgb(0x6B4A2E), STONE = rgb(0x7A7770), LOG = rgb(0x5A4128), LEAVES = rgb(0x2F5E24),
            SEAM = glow(0x6FC0FF, 1.2f), LATTICE = glow(0x2E7FD8, 0.95f), GOLD_LIGHT = glow(0xFFD98A, 1.15f),
            FONT = glow(0xFFF6DF, 1.3f), MEMBRANE = rgb(0xE9E4DA), NUCLEUS = rgb(0x6E4A7A);

    static float[] tissue(int x, int z) {
        float n = ArchivistPreview.tileNoise(x / 14f, z / 14f, 8, 21) * 0.6f + ArchivistPreview.tileNoise(x / 4f, z / 4f, 8, 22) * 0.4f;
        return mix(TISSUE, TISSUE_DEEP, n * 0.8f);
    }

    // ---- scenes: the ground of ring one ---------------------------------------------------------------------------

    /** Ring one's floor round you: tissue, ridges, the Blight's veins, walls at both edges, a grafted core. */
    static Blocks ringGround(int x0, int x1, boolean district) {
        Blocks b = new Blocks();
        int half = 96;
        for (int x = x0; x <= x1; x++) {
            for (int z = -half; z <= half; z++) {
                // low folds in the tissue, running across
                float fold = (float) Math.sin(x * 0.11f + Math.sin(z * 0.05f) * 1.5f) * 0.5f + 0.5f;
                int top = fold > 0.82f ? 1 : 0;
                float[] c = tissue(x, z);
                // the Blight's veins: a warped grid of lit lines, crusts of chitin
                float u = x / 17f + 0.8f * (float) Math.sin(z * 0.07f), v = z / 17f + 0.8f * (float) Math.sin(x * 0.06f);
                float line = Math.min(Math.abs(u - Math.round(u)), Math.abs(v - Math.round(v)));
                if (line < 0.045f) c = LATTICE;
                else if (ArchivistPreview.tileNoise(x / 9f, z / 9f, 8, 24) > 0.74f) c = CHITIN_EDGE;
                for (int y = -2; y < top; y++) b.put(x, y, z, y == top - 1 ? c : TISSUE_DARK);
            }
            // the walls: gold plate on ribs, crusted, a lit band near the top
            for (int side = -1; side <= 1; side += 2) {
                for (int d = 0; d < 6; d++) {
                    int z = side * (half + 1 + d);
                    int hgt = (int) WitnessMesh.WALL - d * 2;
                    boolean rib = Math.floorMod(x, 16) < 2;
                    for (int y = 0; y < hgt; y++) {
                        if (d > 0 && !rib && y < hgt - 3) continue;
                        float[] c = rib ? PLATE_DEEP : PLATE;
                        if (ArchivistPreview.tileNoise(x / 7f, y / 7f, 8, 25 + side) > 0.66f) c = CHITIN_EDGE;
                        if (y == hgt - 5 && !rib) c = GOLD_LIGHT;
                        if (ArchivistPreview.tileNoise(x / 7f, y / 7f, 8, 25 + side) > 0.66f && y == hgt - 5) c = SEAM;
                        b.put(x, y, z + (side < 0 ? 0 : 0), c);
                    }
                }
            }
        }
        return b;
    }

    /** A core of the world grafted in: its grass and trees sunk level, a soil rim, tissue grown up round it, lattice over. */
    static void graft(Blocks b, int cx, int cz, int r, int seed) {
        for (int x = cx - r - 3; x <= cx + r + 3; x++) {
            for (int z = cz - r - 3; z <= cz + r + 3; z++) {
                float d = (float) Math.hypot(x - cx, z - cz) + ArchivistPreview.hash(x, z, seed) * 1.5f;
                if (d < r) {
                    int lift = (int) (2 * Math.max(0, 1 - d / r) * ArchivistPreview.tileNoise(x / 6f, z / 6f, 8, seed));
                    for (int y = -2; y < lift; y++) b.put(x, y, z, y == lift - 1 ? (ArchivistPreview.hash(x, z, seed + 1) < 0.3f ? GRASS_DEEP : GRASS) : DIRT);
                    // the lattice laid over it in threads
                    if (Math.abs((x - cx) * 0.7f + (z - cz) * 0.5f) % 9 < 0.6f && d > r * 0.4f) b.put(x, lift - 1, z, LATTICE);
                } else if (d < r + 1.5f) {
                    for (int y = -2; y < 1; y++) b.put(x, y, z, DIRT);
                } else if (d < r + 3.5f) {
                    // tissue grown up round the graft
                    int up = d < r + 2.5f ? 2 : 1;
                    for (int y = -2; y < up; y++) b.put(x, y, z, tissue(x, z));
                }
            }
        }
        // a few trees from home
        for (int t = 0; t < 4 + r / 6; t++) {
            int tx = cx + (int) ((ArchivistPreview.hash(t, seed, 7) - 0.5f) * r * 1.3f), tz = cz + (int) ((ArchivistPreview.hash(t, seed, 8) - 0.5f) * r * 1.3f);
            int h = 5 + (int) (ArchivistPreview.hash(t, seed, 9) * 3);
            for (int y = 0; y < h; y++) b.put(tx, y + 1, tz, LOG);
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = h - 2; y <= h + 1; y++) {
                if (Math.abs(x) + Math.abs(z) + Math.max(0, y - h) * 2 > 3) continue;
                if (!b.has(tx + x, y + 1, tz + z)) b.put(tx + x, y + 1, tz + z, LEAVES);
            }
        }
    }

    // ---- the district's furniture ---------------------------------------------------------------------------------

    /** The back of a great eye in the floor: gold lid rim, a chitin plate over it, its slit lit. */
    static void socket(Blocks b, int cx, int cz, int r, boolean open) {
        for (int x = cx - r - 2; x <= cx + r + 2; x++) {
            for (int z = cz - r - 2; z <= cz + r + 2; z++) {
                float d = (float) Math.hypot(x - cx, z - cz);
                if (d > r + 2) continue;
                for (int y = -3; y < 1; y++) b.at.remove(Blocks.key(x, y, z));
                if (d > r) {
                    for (int y = -3; y < 2; y++) b.put(x, y, z, y == 1 ? PLATE : PLATE_DEEP);
                } else if (!open) {
                    float[] c = d > r - 1.2f ? SEAM : Math.abs(z - cz) < 1 ? SEAM : CHITIN;
                    if (d < r - 1.2f && Math.abs(z - cz) >= 1 && ArchivistPreview.hash(x / 3, z / 3, 71) < 0.15f) c = CHITIN_EDGE;
                    b.put(x, 0, z, c);
                }
            }
        }
    }

    /** An iris door in a bulkhead across the band: lids of plate round a round way through, lit when powered. */
    static void bulkhead(Blocks b, int x, int halfW, int hgt, int doorR, float open, boolean powered) {
        for (int z = -halfW; z <= halfW; z++) {
            for (int y = 0; y < hgt; y++) {
                float d = (float) Math.hypot(z, y - doorR - 1);
                if (d < doorR * open) continue;
                float[] c;
                if (d < doorR) c = (int) ((Math.atan2(y - doorR - 1, z) + Math.PI) / (Math.PI / 4)) % 2 == 0 ? PLATE : PLATE_DEEP;
                else if (d < doorR + 1.5f) c = powered ? GOLD_LIGHT : SEAM;
                else c = ArchivistPreview.tileNoise(z / 6f, y / 6f, 8, 81) > 0.68f ? CHITIN_EDGE : (Math.floorMod(z, 12) < 2 ? PLATE_DEEP : PLATE);
                for (int t = 0; t < 3; t++) b.put(x + t, y, z, c);
            }
        }
    }

    /** A battery: a crystal of Font in a gold cradle, bright when charged, dark and crusted when not. */
    static void battery(float x, float z, float charge) {
        box(new float[] {x - 2.5f, 0, z - 2.5f}, new float[] {x + 2.5f, 1.5f, z + 2.5f}, PLATE_DEEP, false);
        for (int i = 0; i < 4; i++) {
            float a = (float) (Math.PI / 2 * i + Math.PI / 4);
            float px = x + (float) Math.cos(a) * 2, pz = z + (float) Math.sin(a) * 2;
            box(new float[] {px - 0.4f, 1.5f, pz - 0.4f}, new float[] {px + 0.4f, 7.5f, pz + 0.4f}, PLATE, false);
        }
        float[] c = charge > 0 ? mix(rgb(0x334050), new float[] {1f, 0.96f, 0.85f}, charge) : CHITIN_EDGE;
        float[] col = charge > 0 ? new float[] {c[0] * 1.3f, c[1] * 1.3f, c[2] * 1.3f, 1} : c;
        tbox(x, 5, z, 1.1f, 3.5f, 1.1f, 0.6f, col, charge > 0);
        tbox(x, 9, z, 0.6f, 0.8f, 0.6f, 0.6f, col, charge > 0);
        if (charge > 0) {
            disc(x, 1.6f, z, 7, new float[] {1f, 0.9f, 0.6f}, 0.18f * charge);
            beam(new float[] {x, 1.5f, z}, new float[] {x, 10, z}, 1.8f, new float[] {1f, 0.95f, 0.8f}, 0.12f * charge);
        } else {
            // the Blight's crust grown over it, its seams lit
            tbox(x + 0.3f, 3.5f, z - 0.2f, 1.25f, 1.2f, 1.25f, 0.2f, CHITIN, false);
            box(new float[] {x - 1.3f, 4.6f, z - 1.3f}, new float[] {x + 1.3f, 4.75f, z + 1.3f}, SEAM, true);
        }
    }

    /** A spawner (a marrow node): a pulsing mass that puts out cells; blighted, or gold once cleansed. */
    static void spawner(float x, float z, boolean gold, int seed) {
        float[] mass = gold ? rgb(0xE8D2A0) : CHITIN, edge = gold ? PLATE : CHITIN_EDGE, pore = gold ? GOLD_LIGHT : SEAM;
        for (int i = 0; i < 9; i++) {
            float a = (float) (Math.PI * 2 * i / 9), r = 2.2f + 1.3f * ArchivistPreview.hash(i, seed, 1);
            float px = x + (float) Math.cos(a) * r * 0.7f, pz = z + (float) Math.sin(a) * r * 0.7f;
            float hh = 1.6f + 2.2f * ArchivistPreview.hash(i, seed, 2);
            tbox(px, hh, pz, 1.4f, hh, 1.4f, a, i % 2 == 0 ? mass : edge, false);
        }
        tbox(x, 4, z, 2.4f, 4, 2.4f, 0.3f, mass, false);
        tbox(x, 8.6f, z, 1.5f, 1.2f, 1.5f, 0.9f, edge, false);
        // pores, lit
        for (int i = 0; i < 7; i++) {
            float a = (float) (Math.PI * 2 * i / 7 + 0.4f);
            float px = x + (float) Math.cos(a) * 2.45f, pz = z + (float) Math.sin(a) * 2.45f;
            float py = 2 + 5 * ArchivistPreview.hash(i, seed, 3);
            tbox(px, py, pz, 0.45f, 0.45f, 0.45f, a, pore, true);
        }
        disc(x, 0.05f, z, 6.5f, gold ? new float[] {1f, 0.85f, 0.45f} : new float[] {0.25f, 0.55f, 1f}, 0.2f);
    }

    /** A Font well: a basin in the tissue brimming with white light, motes rising. */
    static void well(Blocks b, int cx, int cz, int r, float fill) {
        for (int x = cx - r - 2; x <= cx + r + 2; x++) {
            for (int z = cz - r - 2; z <= cz + r + 2; z++) {
                float d = (float) Math.hypot(x - cx, z - cz);
                if (d <= r) {
                    for (int y = -3; y < 1; y++) b.at.remove(Blocks.key(x, y, z));
                    b.put(x, -3, z, TISSUE_DARK);
                } else if (d < r + 1.6f) {
                    b.put(x, 0, z, PLATE);
                    b.put(x, 1, z, PLATE_DEEP);
                }
            }
        }
    }

    /** The well's light: its brimming surface, motes rising off it. */
    static void wellLight(int cx, int cz, int r, float fill) {
        float y = -3 + 3.6f * fill;
        disc(cx + 0.5f, y, cz + 0.5f, r + 0.4f, new float[] {1f, 0.97f, 0.88f}, 0.95f);
        disc(cx + 0.5f, y + 0.02f, cz + 0.5f, r * 0.55f, new float[] {1f, 1f, 1f}, 0.6f);
        for (int i = 0; i < 14; i++) {
            float a = (float) (Math.PI * 2 * ArchivistPreview.hash(i, cx, 91)), rr = r * ArchivistPreview.hash(i, cz, 92);
            float mx = cx + 0.5f + (float) Math.cos(a) * rr, mz = cz + 0.5f + (float) Math.sin(a) * rr, my = y + 1 + 7 * ArchivistPreview.hash(i, 3, 93);
            box(new float[] {mx - 0.15f, my - 0.15f, mz - 0.15f}, new float[] {mx + 0.15f, my + 0.15f, mz + 0.15f}, FONT, true);
        }
        beam(new float[] {cx + 0.5f, y, cz + 0.5f}, new float[] {cx + 0.5f, y + 14, cz + 0.5f}, r * 0.6f, new float[] {1f, 0.95f, 0.85f}, 0.1f);
    }

    // ---- the cells ------------------------------------------------------------------------------------------------

    /** What's the Blight's on a cell, or gold once its spawner is cleansed. */
    static float[] trim(boolean gold) {
        return gold ? GOLD_LIGHT : SEAM;
    }

    static float[] skin(boolean gold, float[] own) {
        return gold ? mix(own, rgb(0xF2DFA8), 0.45f) : own;
    }

    /** An Engulfer (a macrophage): a great pale mass reaching out arms, its nucleus dark inside. Feet at y. */
    static void engulfer(float x, float y, float z, float yaw, boolean gold) {
        float[] m = skin(gold, MEMBRANE), d = skin(gold, rgb(0xC9C2B4));
        tbox(x, y + 2.6f, z, 2.6f, 2.2f, 2.6f, yaw, m, false);
        tbox(x, y + 2.6f, z, 2.9f, 1.6f, 2.0f, yaw + 0.5f, d, false);
        tbox(x, y + 4.7f, z, 1.8f, 0.8f, 1.8f, yaw + 0.2f, m, false);
        // pseudopods reaching
        for (int i = 0; i < 4; i++) {
            float a = yaw + (float) (Math.PI / 2 * i + 0.3f);
            float px = x + (float) Math.cos(a) * 3.6f, pz = z + (float) Math.sin(a) * 3.6f;
            tbox(px, y + 1.2f + 0.6f * (i % 2), pz, 1.3f, 0.6f, 0.6f, a, d, false);
        }
        // the nucleus showing through a thin patch
        tbox(x + (float) Math.cos(yaw - 1.2f) * 2.0f, y + 3.1f, z + (float) Math.sin(yaw - 1.2f) * 2.0f, 1.0f, 0.9f, 1.0f, yaw, skin(gold, NUCLEUS), false);
        // the Blight's lattice across it, or gold veins
        for (int i = 0; i < 3; i++) tbox(x, y + 1.4f + i * 1.2f, z, 2.65f, 0.1f, 2.65f, yaw, trim(gold), true);
        if (!gold) tbox(x + 1.4f, y + 3.6f, z - 1.0f, 1.2f, 1.0f, 1.3f, yaw + 0.3f, CHITIN, false);
    }

    /** A Swarmer (a neutrophil): small, quick, many; bursts into a sticky net. */
    static void swarmer(float x, float y, float z, float yaw, boolean gold) {
        float[] m = skin(gold, rgb(0xEDE6D8));
        tbox(x, y + 0.55f, z, 0.5f, 0.45f, 0.5f, yaw, m, false);
        for (int i = 0; i < 4; i++) {
            float a = yaw + (float) (Math.PI / 2 * i);
            tbox(x + (float) Math.cos(a) * 0.6f, y + 0.55f, z + (float) Math.sin(a) * 0.6f, 0.15f, 0.15f, 0.15f, a, trim(gold), true);
        }
        tbox(x, y + 1.05f, z, 0.2f, 0.12f, 0.2f, yaw, gold ? GOLD_LIGHT : CHITIN, !gold ? false : true);
    }

    /** A Swarmer's net where one burst: strands of sticky light over the ground. */
    static void net(float x, float z, float r) {
        for (int i = 0; i < 7; i++) {
            float a = (float) (Math.PI * 2 * i / 7);
            beam(new float[] {x, 0.15f, z}, new float[] {x + (float) Math.cos(a) * r, 0.1f, z + (float) Math.sin(a) * r}, 0.08f, new float[] {0.5f, 0.75f, 1f}, 0.7f);
            float b = a + (float) (Math.PI * 2 / 7);
            beam(new float[] {x + (float) Math.cos(a) * r * 0.6f, 0.12f, z + (float) Math.sin(a) * r * 0.6f},
                    new float[] {x + (float) Math.cos(b) * r * 0.6f, 0.12f, z + (float) Math.sin(b) * r * 0.6f}, 0.06f, new float[] {0.5f, 0.75f, 1f}, 0.6f);
        }
    }

    /** A Marker (an antibody): a Y of three limbs, drifting, its tips lit to tag who it touches. y is its middle. */
    static void marker(float x, float y, float z, float yaw, boolean gold) {
        float[] m = skin(gold, rgb(0xE6DCCB));
        tbox(x, y - 0.6f, z, 0.18f, 0.6f, 0.18f, yaw, m, false);
        for (int s = -1; s <= 1; s += 2) {
            float c = (float) Math.cos(yaw), sn = (float) Math.sin(yaw);
            float ox = c * s * 0.45f, oz = sn * s * 0.45f;
            tbox(x + ox, y + 0.45f, z + oz, 0.16f, 0.5f, 0.16f, yaw, m, false);
            tbox(x + ox * 1.9f, y + 1.05f, z + oz * 1.9f, 0.22f, 0.22f, 0.22f, yaw, trim(gold), true);
        }
    }

    /** A Lancer (a killer T cell): tall and lean, a lance of chitin forward to lunge through anything soft. */
    static void lancer(float x, float y, float z, float yaw, boolean gold) {
        float[] m = skin(gold, rgb(0xDCD3C3)), h = gold ? PLATE : CHITIN;
        tbox(x, y + 1.6f, z, 0.6f, 1.6f, 0.6f, yaw, m, false);
        tbox(x, y + 3.5f, z, 0.75f, 0.45f, 0.75f, yaw, h, false);
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        for (int i = 1; i <= 3; i++) tbox(x + c * (0.6f + i * 0.7f), y + 2.4f, z + s * (0.6f + i * 0.7f), 0.4f - i * 0.08f, 0.15f, 0.15f, yaw, h, false);
        tbox(x + c * 3.2f, y + 2.4f, z + s * 3.2f, 0.25f, 0.1f, 0.1f, yaw, trim(gold), true);
        tbox(x + c * 0.62f, y + 3.5f, z + s * 0.62f, 0.05f, 0.12f, 0.4f, yaw, trim(gold), true);
    }

    /** A Mender (platelets): a string of flat discs that seal doors, drain batteries and patch walls. y is its middle. */
    static void mender(float x, float y, float z, float yaw, boolean gold) {
        float[] m = skin(gold, rgb(0xD9B8A0));
        for (int i = 0; i < 4; i++) {
            float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
            float px = x + c * i * 0.9f, pz = z + s * i * 0.9f, py = y + (float) Math.sin(i * 1.3f) * 0.35f;
            tbox(px, py, pz, 0.55f, 0.12f, 0.55f, yaw + i * 0.4f, m, false);
            tbox(px, py + 0.13f, pz, 0.25f, 0.02f, 0.25f, yaw + i * 0.4f, trim(gold), true);
        }
    }

    /** A Scribe (a B cell): a round cell in plates, writing what's hurt the cells in lit glyphs in the air. */
    static void scribe(float x, float y, float z, float yaw, boolean gold) {
        float[] m = skin(gold, rgb(0xE4DACB)), p = gold ? PLATE : CHITIN_EDGE;
        tbox(x, y + 1.3f, z, 1.0f, 1.0f, 1.0f, yaw, m, false);
        tbox(x, y + 2.4f, z, 0.7f, 0.25f, 0.7f, yaw + 0.4f, p, false);
        tbox(x, y + 0.35f, z, 0.7f, 0.25f, 0.7f, yaw + 0.4f, p, false);
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        // a tendril up and the glyphs it writes
        beam(new float[] {x + c, y + 1.6f, z + s}, new float[] {x + c * 1.6f, y + 3.2f, z + s * 1.6f}, 0.08f, gold ? new float[] {1, 0.85f, 0.45f} : new float[] {0.4f, 0.75f, 1f}, 0.9f);
        for (int i = 0; i < 4; i++) {
            float gx = x + c * 1.8f - s * (i - 1.5f) * 0.55f, gz = z + s * 1.8f + c * (i - 1.5f) * 0.55f;
            tbox(gx, y + 3.5f + (i % 2) * 0.25f, gz, 0.04f, 0.2f, 0.18f, yaw, trim(gold), true);
        }
    }

    /** A person at their own size: feet at (x, y, z). */
    static void person(float x, float y, float z, int shirt) {
        box(new float[] {x - 0.3f, y, z - 0.3f}, new float[] {x + 0.3f, y + 0.75f, z + 0.3f}, rgb(0x3A3F8F), false);
        box(new float[] {x - 0.3f, y + 0.75f, z - 0.3f}, new float[] {x + 0.3f, y + 1.45f, z + 0.3f}, rgb(shirt), false);
        box(new float[] {x - 0.25f, y + 1.45f, z - 0.25f}, new float[] {x + 0.25f, y + 1.95f, z + 0.25f}, rgb(0xC69C7A), false);
    }

    /** Font poured from a hand into a socket: a beam of white light. */
    static void pour(float[] from, float[] to) {
        beam(from, to, 0.18f, new float[] {1f, 0.97f, 0.88f}, 0.95f);
    }

    // ---- scenes ---------------------------------------------------------------------------------------------------

    static WitnessMesh.Look insideLook() {
        WitnessMesh.Look l = new WitnessMesh.Look();
        l.worlds = 1;
        l.blight = 0.7f;
        l.open = 1;
        l.eyes = 0.5f;
        l.glare = true;
        l.detail = 4;
        l.grafts = grafts();
        l.cleansed = new int[] {0, 0, 0};
        l.eyesOpen = new int[] {0, 0, 0};
        return l;
    }

    static void ring(String out) throws Exception {
        BufferedImage sheet = new BufferedImage(W, H * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        WitnessMesh.Look l = insideLook();
        double tick = f("TICK", 1200);
        l.time = tick;
        stand(l);
        Blocks ground = ringGround(-180, 180, false);
        graft(ground, 34, -30, 22, 5);
        graft(ground, 120, 40, 18, 6);
        graft(ground, -60, 52, 16, 7);
        String[] names = {"standing on ring one, looking along it: the band rises out of the mist ahead and behind",
                "looking up: the sun-eye overhead, rings two and three crossing in front of it, ring one arching over"};
        float[][] cams = {{-40, 7, 0, 60, 30, 0, 82}, {-20, 4, 6, 40, 120, -10, 95}};
        for (int i = 0; i < 2; i++) {
            float[] c = cams[i];
            if (i == 1) {
                // straight at the sun-eye
                float[] co = coreAt();
                c = new float[] {c[0], c[1], c[2], co[0] * 0.9f, co[1], co[2] * 0.9f, 100};
            }
            ArchivistPreview.lookToward(c[0], c[1], c[2], c[3], c[4], c[5], c[6]);
            insideSky(l, tick, FOG1);
            ReturnPreview.worldBegin();
            ground.draw();
            person(-28, 0, -3, 0x8F3A3A);
            person(-26, 0, 2, 0x3A8F5A);
            g.drawImage(ArchivistPreview.image(), 0, i * H, null);
            label(g, names[i], 0, i * H);
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
    }

    static void district(String out) throws Exception {
        BufferedImage sheet = new BufferedImage(W, H * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        WitnessMesh.Look l = insideLook();
        double tick = 1500;
        l.time = tick;
        // stand nearer the district's heart for this one
        float keep = STAND;
        STAND = (1 + 0.5f) / WitnessMesh.DISTRICTS - 40 / 2048f;
        stand(l);
        Blocks b = ringGround(-120, 140, true);
        socket(b, 40, 0, 12, false);
        bulkhead(b, -60, 96, (int) WitnessMesh.BULKHEAD, 6, 0.85f, true);
        well(b, -6, 18, 4, 0.8f);
        graft(b, 80, 52, 16, 9);
        String[] names = {"a district: through the iris door, the sealed great eye ahead; batteries, spawners, a Font well",
                "the fight: Engulfers, Swarmers and their nets, Markers, a Lancer, Menders draining a battery, gold cells helping"};
        float[][] cams = {{-75, 8, -2, 40, -2, 0, 74}, {-26, 10, -12, 40, 1, 6, 80}};
        for (int i = 0; i < 2; i++) {
            float[] c = cams[i];
            ArchivistPreview.lookToward(c[0], c[1], c[2], c[3], c[4], c[5], c[6]);
            insideSky(l, tick, FOG1);
            ReturnPreview.worldBegin();
            b.draw();
            wellLight(-6, 18, 4, 0.8f);
            battery(14, 30, 1);
            battery(-30, 40, 0);
            battery(70, -30, 0.6f);
            spawner(58, 38, false, 1);
            spawner(-16, -50, true, 2);
            // the fight round the well and the socket
            person(-6, 0, -20, 0x8F3A3A);
            person(-2, 0, -14, 0x3A8F5A);
            person(10, 0, 24, 0x3A5A8F);
            pour(new float[] {10.3f, 1.3f, 24.2f}, new float[] {14, 6, 30});
            person(4, 0, -31, 0xB08A3A);
            engulfer(14, 0, -8, 0.4f, false);
            engulfer(46, 0, 18, 2.1f, false);
            for (int k = 0; k < 9; k++) swarmer(2 + k * 1.7f, 0, -18 + (k % 3) * 1.5f, k, false);
            net(-1, -17, 3.2f);
            marker(-3, 4.2f, -16, 0.6f, false);
            marker(1, 5.0f, -12, 2.1f, false);
            marker(24, 6.0f, 10, 1.1f, false);
            lancer(18, 0, -22, 2.7f, false);
            mender(-29, 3.5f, 38, 0.4f, false);
            mender(-33, 5f, 41, 1.9f, false);
            scribe(62, 0, 30, 3.4f, false);
            for (int k = 0; k < 5; k++) swarmer(-10 + k * 1.6f, 0, -42 + (k % 2) * 1.4f, k, true);
            engulfer(-2, 0, -44, 1.0f, true);
            BufferedImage img = ArchivistPreview.image();
            tags(img, new String[] {"great eye (sealed)", "battery: charged", "battery: drained", "battery: Menders draining it", "spawner (blighted)",
                    "spawner (cleansed)", "Font well", "Engulfer", "Lancer", "pouring Font"},
                    new float[][] {{40, 2, 0}, {14, 12, 30}, {-30, 10, 40}, {70, 11, -30}, {58, 11, 38}, {-16, 11, -50}, {-6, 3, 18}, {14, 6, -8}, {18, 5, -22}, {10, 3, 24}});
            g.drawImage(img, 0, i * H, null);
            label(g, names[i], 0, i * H);
        }
        STAND = keep;
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
    }

    static void cells(String out) throws Exception {
        WitnessMesh.Look l = insideLook();
        double tick = 900;
        l.time = tick;
        stand(l);
        Blocks b = new Blocks();
        for (int x = -30; x <= 30; x++) for (int z = -16; z <= 16; z++) b.put(x, -1, z, tissue(x, z));
        ArchivistPreview.lookToward(0, 11f, -36, 0, 2.2f, 2, 64);
        insideSky(l, tick, 400);
        ReturnPreview.worldBegin();
        b.draw();
        String[] names = {"Engulfer", "Swarmers", "Marker", "Lancer", "Menders", "Scribe"};
        float[] xs = {15, 6.5f, 1, -4.5f, -10, -16};
        for (int row = 0; row < 2; row++) {
            boolean gold = row == 1;
            float z = row == 0 ? -2 : 7;
            engulfer(xs[0], 0, z, 0.5f, gold);
            for (int k = 0; k < 4; k++) swarmer(xs[1] - 1 + (k % 2) * 1.6f, 0, z - 0.8f + (k / 2) * 1.6f, k, gold);
            marker(xs[2], 2.2f, z, 0.3f, gold);
            lancer(xs[3] + 1.2f, 0, z, (float) Math.PI, gold);
            mender(xs[4] + 1.3f, 1.6f, z, (float) Math.PI, gold);
            scribe(xs[5], 0, z, -0.6f, gold);
        }
        net(6.5f, -6, 2.4f);
        person(9.6f, 0, -6, 0x8F3A3A);
        BufferedImage img = ArchivistPreview.image();
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 14));
        for (int i = 0; i < names.length; i++) {
            int[] sp = screen(new float[] {xs[i], -0.2f, -4.5f});
            if (sp == null) continue;
            g.setColor(new Color(0, 0, 0, 150));
            int tw = g.getFontMetrics().stringWidth(names[i]);
            g.fillRect(sp[0] - tw / 2 - 4, sp[1] - 2, tw + 8, 20);
            g.setColor(Color.WHITE);
            g.drawString(names[i], sp[0] - tw / 2, sp[1] + 13);
        }
        g.dispose();
        label(img, "front: hijacked by the Blight (blue). back: spawner cleansed, gold again. a person for scale");
        ImageIO.write(img, "png", new File(out));
    }

    /** Names over things in the picture, where they show. */
    static void tags(BufferedImage img, String[] names, float[][] at) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 12));
        for (int i = 0; i < names.length; i++) {
            int[] sp = screen(at[i]);
            if (sp == null || sp[0] < 0 || sp[0] >= W || sp[1] < 30 || sp[1] >= H) continue;
            // hidden behind something nearer
            float depth = ReturnPreview.cs(at[i])[2];
            int ss = ArchivistPreview.SS;
            if (ReturnPreview.zb[(sp[1] * ss) * ArchivistPreview.w + sp[0] * ss] < depth - 4) continue;
            int tw = g.getFontMetrics().stringWidth(names[i]);
            g.setColor(new Color(0, 0, 0, 150));
            g.fillRect(sp[0] - tw / 2 - 3, sp[1] - 14, tw + 6, 17);
            g.setColor(Color.WHITE);
            g.drawString(names[i], sp[0] - tw / 2, sp[1]);
        }
        g.dispose();
    }

    static int[] screen(float[] p) {
        float[] c = ReturnPreview.cs(p);
        if (c[2] < 0.3f) return null;
        float f = ArchivistPreview.focal / ArchivistPreview.SS;
        return new int[] {(int) (W / 2f + f * c[0] / c[2]), (int) (H / 2f - f * c[1] / c[2])};
    }

    // ---- bits -----------------------------------------------------------------------------------------------------

    static void label(Graphics2D g, String s, int x, int y) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 15));
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(x, y, g.getFontMetrics().stringWidth(s) + 24, 30);
        g.setColor(Color.WHITE);
        g.drawString(s, x + 12, y + 20);
    }

    static void label(BufferedImage img, String s) {
        Graphics2D g = img.createGraphics();
        label(g, s, 0, 0);
        g.dispose();
    }

    static float smooth(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    static float[] rgb(int c) {
        return new float[] {(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f};
    }

    static float[] glow(int c, float k) {
        float[] f = rgb(c);
        return new float[] {f[0] * k, f[1] * k, f[2] * k, 1};
    }

    static float[] mix(float[] a, float[] b, float t) {
        return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    static float[] n(float[] a) {
        float l = (float) Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return new float[] {a[0] / l, a[1] / l, a[2] / l};
    }

    static float[] cross(float[] a, float[] b) {
        return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static float[] add(float[] a, float[] b) {
        return new float[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    static float[] sub(float[] a, float[] b) {
        return new float[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    static float[] mul(float[] a, float k) {
        return new float[] {a[0] * k, a[1] * k, a[2] * k};
    }

    public static void main(String[] args) throws Exception {
        ArchivistPreview.setHour(0.08f);
        switch (args[0]) {
            case "body" -> body(args[1]);
            case "ring" -> ring(args[1]);
            case "district" -> district(args[1]);
            case "cells" -> cells(args[1]);
            case "cells2" -> CellSheet.render(args[1]);
            case "cells-ring2" -> CellRing2.render(args[1]);
            default -> throw new IllegalArgumentException(args[0]);
        }
    }
}
