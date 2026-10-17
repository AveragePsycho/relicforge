import com.jams.relicforge.client.archivist.DomeTear;
import com.jams.relicforge.client.archivist.SkyQuads;
import com.jams.relicforge.client.archivist.WitnessMesh;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Offline previews of the Archivist's sky (finale step 2), drawn from the game's own meshes ({@link WitnessMesh},
 * {@link DomeTear}) with a small software rasteriser, in the game's draw order: the dark outside, the body beyond the
 * screens, the screens themselves (per pixel, after {@code SkyScreens}: banded gradient, stepped sun, tiled clouds,
 * seams; with the hole cut and the web bowed), the wall and its fog, the ground, then everything torn and everything
 * that has come through, sorted farthest first. Run through render.sh.
 *
 *   body <out.png>                         the body alone: its own, half taken, wholly taken; eyes close up
 *   still <out.png> <tick> <wound> <hour> <cx> <cy> <cz> <yaw> <pitch> <fov>   one frame from anywhere
 *   smash <dir>                            frames of the three blows, the burst and the peel
 *   prelude <dir>                          frames of the glitches before it (glimpse, blink, Hive-blue repair, knock)
 *   sketch <out.png>                       the Under-Archivists' rough sketch of it as it was (pen and ink)
 */
public class ArchivistPreview {
    static int W = 960, H = 540, SS = 2;
    static int w, h;
    static float[] buf;
    static float[] cam = new float[3], fwd, right, up;
    static float focal;

    // ---- the frame's sky ------------------------------------------------------------------------------------------

    /** Hour as vanilla's celestial angle (0 noon, 0.25 dusk, 0.5 midnight). */
    static float hour = 0.08f;
    static float day;
    static float[] sunDir;
    static boolean screenSun = true;
    /** The prelude's tells, for the frame. */
    static float glimpse;
    static float blink;
    static int blueRepair = -1;
    static float blueRepairT;

    static final float S = 15000f / 3600, PANEL_STEP = 250 * S, CLOUD_TILE = 1400 * S;
    static final int SEGS = 96;

    static void setHour(float a) {
        hour = a;
        day = clamp((float) Math.cos(a * Math.PI * 2) * 2 + 0.5f);
        float x = (float) -Math.sin(a * Math.PI * 2), y = (float) Math.cos(a * Math.PI * 2), z = 0.12f;
        float n = (float) Math.sqrt(x * x + y * y + z * z);
        sunDir = new float[] {x / n, y / n, z / n};
    }

    static float channel(int c, int i) {
        return ((c >> (16 - 8 * i)) & 255) / 255f;
    }

    static float[] palette(float e) {
        int DAY_Z = 0x2F6FD6, DAY_H = 0xA8CDEE, DUSK_Z = 0x262A66, DUSK_H = 0xFF9A3C, NIGHT_Z = 0x02040C, NIGHT_H = 0x0B1124;
        float dusk = 4 * day * (1 - day);
        float t = (float) Math.pow(clamp(1 - e / (float) (Math.PI / 2)), 2.2);
        int b = dusk > 0.35f ? 9 : 40;
        t = (float) Math.floor(t * b) / b;
        float belt = (float) Math.exp(-Math.pow((t - 0.62f) / 0.12f, 2)) * 0.5f * dusk;
        float[] c = new float[3];
        for (int i = 0; i < 3; i++) {
            float z = channel(NIGHT_Z, i) + (channel(DAY_Z, i) - channel(NIGHT_Z, i)) * day;
            float hh = channel(NIGHT_H, i) + (channel(DAY_H, i) - channel(NIGHT_H, i)) * day;
            z += (channel(DUSK_Z, i) - z) * dusk * 0.85f;
            hh += (channel(DUSK_H, i) - hh) * dusk * 0.85f;
            c[i] = z + (hh - z) * t + channel(0xC2507A, i) * belt;
        }
        return c;
    }

    static float[] horizon() {
        float[] c = palette(0);
        float dusk = 4 * day * (1 - day);
        for (int i = 0; i < 3; i++) c[i] = clamp(c[i] + (channel(0xC2507A, i) - c[i]) * 0.25f * dusk);
        return c;
    }

    static float vaultY(float r) {
        return DomeTear.vaultY(r);
    }

    /** The screens' picture at dome point (x, z), as seen from the camera. */
    static float[] screen(float x, float z) {
        float r = (float) Math.hypot(x, z);
        float th = (float) Math.atan2(z, x);
        // the picture is a 1024 x 160 texture over angle and radius, nearest filtered: snap to its texel
        float tu = (float) Math.floor((th / (Math.PI * 2) + 1) % 1 * 1024 + 0) + 0.5f, tv = (float) Math.floor(r / 15000 * 160) + 0.5f;
        float sr = tv / 160 * 15000, st = (float) (tu / 1024 * Math.PI * 2);
        float sx = sr * (float) Math.cos(st), sz = sr * (float) Math.sin(st), sy = vaultY(sr);
        float[] d = norm3(sx - cam[0], sy - cam[1], sz - cam[2]);
        float e = (float) Math.asin(d[1]);
        float[] c = palette(e);
        float dusk = 4 * day * (1 - day);
        if (screenSun) {
            float dot = d[0] * sunDir[0] + d[1] * sunDir[1] + d[2] * sunDir[2];
            float ang = (float) Math.acos(Math.min(1, dot));
            float glowW = (float) Math.toRadians(9 + 5 * dusk);
            float sunUp = clamp(sunDir[1] * 8 + 0.3f);
            float glowK = 0.6f + 0.2f * dusk;
            float g = (float) Math.exp(-ang / glowW) * glowK * sunUp;
            float[] glowC = mix(rgb(0xFFF3C8), rgb(0xFF8A40), dusk);
            for (int i = 0; i < 3; i++) c[i] += glowC[i] * g;
            float sunR = (float) Math.toRadians(2.6f + 1.4f * dusk);
            if (ang < sunR && sunUp > 0) {
                c = mix(rgb(0xFFFBE8), rgb(0xFFD27A), dusk);
                if (blink > 0) {
                    // a lid comes down over the stepped sun, in steps
                    float[] east = norm3(-sunDir[2], 0, sunDir[0]);
                    float[] upS = cross3(east, sunDir);
                    float yy = (d[0] * upS[0] + d[1] * upS[1] + d[2] * upS[2]) / sunR;
                    float lid = 1 - 2 * blink;
                    if (yy > lid) c = mix(rgb(0xC08A50), rgb(0x8A5A2C), clamp((yy - lid) * 2));
                    if (Math.abs(yy - lid) < 0.12f) c = rgb(0x3A1C08);
                }
            }
        }
        // clouds on a tile
        float cloudA = 1 - (1 - day) * 0.9f;
        if (cloudA > 0.02f) {
            float u = (float) (((x / CLOUD_TILE) % 1 + 1) % 1) * 256, v = (float) (((z / CLOUD_TILE) % 1 + 1) % 1) * 256;
            float n = 0.55f * tileNoise(u, v, 8, 50) + 0.3f * tileNoise(u, v, 20, 51) + 0.15f * tileNoise(u, v, 52, 52);
            float a = clamp((n - 0.5f) / 0.22f) * 0.9f * cloudA;
            float lit = clamp(0.7f + 0.6f * tileNoise(u + 9, v + 9, 20, 53));
            float[] tint = mix(rgb(0xFFFFFF), rgb(0xFFB48A), dusk);
            for (int i = 0; i < 3; i++) c[i] = c[i] * (1 - a) + tint[i] * lit * a;
        }
        int ring = (int) Math.floor(r / PANEL_STEP), seg = (int) Math.floor((th / (Math.PI * 2) + 1) % 1 * SEGS);
        float k = 0.92f + 0.06f * hash(ring, seg, 44);
        c = new float[] {c[0] * (1 + 0.04f * (hash(ring, seg, 41) - 0.5f)) * k, c[1] * (1 + 0.03f * (hash(ring, seg, 42) - 0.5f)) * k, c[2] * (1 + 0.05f * (hash(ring, seg, 43) - 0.5f)) * k};
        // seams
        float segF = (float) ((th / (Math.PI * 2) + 1) % 1 * SEGS);
        float rib = Math.abs(((segF / 2 + 0.5f) % 1) - 0.5f) * 2 * (float) (r * Math.PI * 2 / SEGS);
        float joint = Math.abs(((r + PANEL_STEP / 2) % PANEL_STEP) - PANEL_STEP / 2);
        if (rib < 3.5f * S || (joint < 2 * S && ring > 0)) c = new float[] {c[0] * 0.8f, c[1] * 0.8f, c[2] * 0.8f};
        // the Hive-blue repair: a screen that wiped back to sky, then un-repaired, wrongly, in lattice
        if (blueRepair >= 0 && ring == blueRepair / SEGS && seg == blueRepair % SEGS) c = blueScreen(x, z, r, th, c);
        return c;
    }

    static float[] blueScreen(float x, float z, float r, float th, float[] c) {
        float t = blueRepairT;
        float[] blue = rgb(WitnessMesh.HIVE);
        float f = (float) ((th / (Math.PI * 2) + 1) % 1 * SEGS) % 1;
        if (t < 40) {
            // colour bars wiping back to sky
            int[] bars = {0xC0C0C0, 0xC0C000, 0x00C0C0, 0x00C000, 0xC000C0, 0xC00000, 0x0000C0};
            float wipe = clamp(t / 30);
            if (f > wipe) return rgb(bars[Math.min(6, (int) (f * 7))]);
            return c;
        }
        if (t < 60) return c;
        // the un-repair: a hex lattice spreads over it in the Annex's blue, sky dimming in the cells
        float spread = clamp((t - 60) / 50);
        float hx = x / 120, hz = z / 120;
        float q = hexEdge(hx, hz);
        float[] cell = mix(c, rgb(0x0B1A2E), 0.75f * spread);
        float g = (f < spread) ? 1 : 0;
        if (q < 0.22f && g > 0) return mix(cell, blue, 0.95f);
        return g > 0 ? cell : c;
    }

    /** Distance to the nearest edge of a unit hex grid, 0 on an edge, ~0.5 at a centre. */
    static float hexEdge(float x, float y) {
        float qx = x, qy = y * 1.1547f;
        float rx = qx - 0.5f * qy;
        float[][] cs = {{(float) Math.floor(rx), (float) Math.floor(qy)}};
        // nearest centre by brute force over a 3x3 of axial cells
        float best = 1e9f, second = 1e9f;
        int ax = (int) Math.floor(rx), ay = (int) Math.floor(qy);
        for (int i = -1; i <= 2; i++) {
            for (int j = -1; j <= 2; j++) {
                float cx = (ax + i) + 0.5f * (ay + j), cy = (ay + j) / 1.1547f;
                float d = (float) Math.hypot(x - cx, y - cy);
                if (d < best) {
                    second = best;
                    best = d;
                } else if (d < second) second = d;
            }
        }
        return (second - best);
    }

    static float tileNoise(float px, float py, int cells, int seed) {
        float x = px / 256 * cells, y = py / 256 * cells;
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        float fx = smooth(x - ix), fy = smooth(y - iy);
        float a = hash(Math.floorMod(ix, cells), Math.floorMod(iy, cells), seed);
        float b = hash(Math.floorMod(ix + 1, cells), Math.floorMod(iy, cells), seed);
        float c = hash(Math.floorMod(ix, cells), Math.floorMod(iy + 1, cells), seed);
        float d = hash(Math.floorMod(ix + 1, cells), Math.floorMod(iy + 1, cells), seed);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy;
    }

    // ---- the frame ------------------------------------------------------------------------------------------------

    static DomeTear.State tear = new DomeTear.State();
    static WitnessMesh.Look look = new WitnessMesh.Look();
    static float[] core = {0, 8600, 0};
    static boolean body = true;
    /** Whether the dome is struck at all (not in the prelude). */
    static boolean torn = true;
    /** A black backdrop with no stars (for the sketch). */
    static boolean plainBack;

    static void lookAt(float x, float y, float z, float yaw, float pitch, float fovDeg) {
        cam = new float[] {x, y, z};
        float cy = (float) Math.cos(Math.toRadians(yaw)), sy = (float) Math.sin(Math.toRadians(yaw));
        float cp = (float) Math.cos(Math.toRadians(pitch)), sp = (float) Math.sin(Math.toRadians(pitch));
        fwd = new float[] {cy * cp, sp, sy * cp};
        right = norm3(-sy, 0, cy);
        up = cross3(right, fwd);
        w = W * SS;
        h = H * SS;
        focal = (float) ((w / 2.0) / Math.tan(Math.toRadians(fovDeg) / 2));
    }

    static void lookToward(float x, float y, float z, float tx, float ty, float tz, float fov) {
        float dx = tx - x, dy = ty - y, dz = tz - z;
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx));
        float pitch = (float) Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        lookAt(x, y, z, yaw, pitch, fov);
    }

    /** Draws the whole sky for the frame as set. */
    static BufferedImage frame(double tick) {
        buf = new float[w * h * 3];
        tear.ex = cam[0];
        tear.ey = cam[1];
        tear.ez = cam[2];
        tear.picture = (x, z) -> screen(x, z);
        tear.t = torn ? tick : -1;
        // A: the dark outside
        java.util.stream.IntStream.range(0, h).parallel().forEach(py -> {
            for (int px = 0; px < w; px++) put(px, py, outside(ray(px, py)));
        });
        // B: the body, where it is beyond the screens
        SkyQuads bodyQ = new SkyQuads();
        SkyQuads tornQ = new SkyQuads();
        SkyQuads armsQ = new SkyQuads();
        DomeTear.build(tear, tornQ);
        // torn pieces peeled back over the outside are beyond the screens too
        tornQ.drawSorted(0, 0, 0, (q, i) -> !inside(q.cx(i), q.cy(i), q.cz(i)), bodyQ);
        if (body) {
            look.time = tick;
            look.ex = cam[0] - core[0];
            look.ey = cam[1] - core[1];
            look.ez = cam[2] - core[2];
            look.dish = day * 0.8f + 0.2f;
            // the core and rings press into the hole: only what is under the hole has come through; the arms come
            // all the way into the dish
            look.body = true;
            look.arms = false;
            WitnessMesh.build(look, bodyQ.at(core[0], core[1], core[2]));
            look.body = false;
            look.arms = true;
            WitnessMesh.build(look, armsQ.at(core[0], core[1], core[2]));
            look.body = true;
        }
        bodyQ.at(0, 0, 0);
        armsQ.drawSorted(0, 0, 0, (q, i) -> !inside(q.cx(i), q.cy(i), q.cz(i)), bodyQ);
        bodyQ.drawSorted(cam[0], cam[1], cam[2], (q, i) -> !through(q.cx(i), q.cy(i), q.cz(i)), ArchivistPreview::raster);
        long tB = System.nanoTime();
        // C: the screens (and the wall, its fog, the ground) wherever there is no hole
        float[] hor = horizon();
        java.util.stream.IntStream.range(0, h).parallel().forEach(py -> {
            for (int px = 0; px < w; px++) {
                float[] d = ray(px, py);
                float[] c = env(d, hor);
                if (c == null) continue;
                if (c.length == 4) blend(px, py, c, c[3]);
                else put(px, py, c);
            }
        });
        long tC = System.nanoTime();
        // D: everything torn and everything come through, farthest first
        SkyQuads near = new SkyQuads();
        tornQ.drawSorted(0, 0, 0, (q, i) -> inside(q.cx(i), q.cy(i), q.cz(i)), near);
        bodyQ.drawSorted(0, 0, 0, (q, i) -> through(q.cx(i), q.cy(i), q.cz(i)), near);
        armsQ.drawSorted(0, 0, 0, (q, i) -> inside(q.cx(i), q.cy(i), q.cz(i)), near);
        near.drawSorted(cam[0], cam[1], cam[2], ArchivistPreview::raster);
        if (System.getenv("TIMES") != null) System.out.printf("env %.1fs, after %.1fs, quads %d%n", (tC - tB) / 1e9, (System.nanoTime() - tC) / 1e9, bodyQ.quads());
        return image();
    }

    /** Whether part of the body has come in through the hole (under the screens, beneath the hole). */
    static boolean through(float x, float y, float z) {
        return inside(x, y, z) && DomeTear.hole(tear, x, z) > 0;
    }

    /** Whether a point is under the screens (inside the dish). */
    static boolean inside(float x, float y, float z) {
        float r = (float) Math.hypot(x, z);
        return r < 15000 && y < vaultY(r) - DomeTear.bow(tear, x, z);
    }

    static float[] ray(int px, int py) {
        float sx = (px + 0.5f - w / 2f) / focal, sy = -(py + 0.5f - h / 2f) / focal;
        return norm3(fwd[0] + right[0] * sx + up[0] * sy, fwd[1] + right[1] * sx + up[1] * sy, fwd[2] + right[2] * sx + up[2] * sy);
    }

    /** The dark between: near black, a cold haze, a few far stars. */
    static float[] outside(float[] d) {
        if (plainBack) return new float[3];
        float n = 0.5f + 0.5f * (float) Math.sin(d[0] * 3.1f + d[1] * 1.7f) * (float) Math.cos(d[2] * 2.3f - d[1]);
        float[] c = mix(rgb(0x030308), rgb(0x0B0A18), n * 0.8f);
        int ix = (int) Math.floor(d[0] * 700), iy = (int) Math.floor(d[1] * 700), iz = (int) Math.floor(d[2] * 700);
        float st = hash(ix * 7 + iz, iy, 9);
        if (st < 0.0009f) c = mix(c, rgb(0xE8E4FF), 0.4f + 0.6f * hash(ix, iz, 10));
        return c;
    }

    /** What the camera sees in this direction short of the outside, or null for the hole. */
    static float[] env(float[] d, float[] hor) {
        float ox = cam[0], oy = cam[1], oz = cam[2];
        float C = 15000f * 15000 / (2 * (5200 - 2400));
        // the ground first: a plain with a little roll, hazed toward the horizon colour
        if (d[1] < 0) {
            float t = -oy / d[1];
            float gx = ox + d[0] * t, gz = oz + d[2] * t;
            if (Math.hypot(gx, gz) < 15000 * 0.97f) {
                float n = tileNoise(gx / 40, gz / 40, 8, 5) * 0.6f + tileNoise(gx / 9, gz / 9, 8, 6) * 0.4f;
                float[] grass = mix(rgb(0x4E7A2E), rgb(0x2E5A22), n);
                if (tileNoise(gx / 25, gz / 25, 8, 7) > 0.62f) grass = rgb(0x24461C);
                float lit = 0.35f + 0.65f * day;
                grass = new float[] {grass[0] * lit, grass[1] * lit, grass[2] * lit};
                float f = 1 - (float) Math.exp(-t / (15000 / (1.6f - 0.35f * day)));
                return mix(grass, hor, f);
            }
        }
        // the screens' paraboloid, bowed where the web sags
        float a = (d[0] * d[0] + d[2] * d[2]) / (2 * C);
        float sag = 0;
        float x = 0, z = 0, r = 0, t = -1;
        for (int it = 0; it < 3; it++) {
            float crown = 5200 - sag;
            float b = d[1] + (ox * d[0] + oz * d[2]) / C;
            float c = oy - crown + (ox * ox + oz * oz) / (2 * C);
            if (a < 1e-9f) t = -c / b;
            else {
                float disc = b * b - 4 * a * c;
                if (disc < 0) return null;
                t = (-b + (float) Math.sqrt(disc)) / (2 * a);
            }
            x = ox + d[0] * t;
            z = oz + d[2] * t;
            sag = DomeTear.bow(tear, x, z);
            if (sag == 0) break;
        }
        r = (float) Math.hypot(x, z);
        if (r < 15000 && t > 0) {
            if (DomeTear.hole(tear, x, z) > 0) return null;
            float[] c = screen(x, z);
            if (glimpse > 0) {
                // the screens thin to nothing for a frame: something vast behind them
                return new float[] {c[0], c[1], c[2], 1 - glimpse};
            }
            return c;
        }
        // the wall and its fog bank
        float qa = d[0] * d[0] + d[2] * d[2], qb = 2 * (ox * d[0] + oz * d[2]), qc = ox * ox + oz * oz - 15000f * 15000;
        float disc = qb * qb - 4 * qa * qc;
        if (disc < 0) return null;
        float tw = (-qb + (float) Math.sqrt(disc)) / (2 * qa);
        float y = oy + d[1] * tw;
        float bank = 1600;
        float[] concrete = mix(rgb(0x7A7A74), hor, 0.55f);
        if (y < bank * 0.5f) return hor;
        if (y < bank) return mix(hor, concrete, smooth((y - bank * 0.5f) / (bank * 0.5f)));
        return concrete;
    }

    // ---- the rasteriser -------------------------------------------------------------------------------------------

    static final float[][] tri = new float[3][];
    static final float[][] quadV = new float[4][];
    static int quadN;

    /** Takes quads four vertices at a time, as the game's buffer does. */
    static void raster(float x, float y, float z, float r, float g, float b, float a) {
        quadV[quadN++] = new float[] {x, y, z, r, g, b, a};
        if (quadN < 4) return;
        quadN = 0;
        polygon(new float[][] {quadV[0], quadV[1], quadV[2]});
        polygon(new float[][] {quadV[0], quadV[2], quadV[3]});
    }

    static void polygon(float[][] vs) {
        // to camera space, clipped to a near plane
        java.util.List<float[]> in = new java.util.ArrayList<>();
        for (float[] v : vs) {
            float dx = v[0] - cam[0], dy = v[1] - cam[1], dz = v[2] - cam[2];
            in.add(new float[] {dx * right[0] + dy * right[1] + dz * right[2], dx * up[0] + dy * up[1] + dz * up[2], dx * fwd[0] + dy * fwd[1] + dz * fwd[2], v[3], v[4], v[5], v[6]});
        }
        java.util.List<float[]> out = new java.util.ArrayList<>();
        float near = 1;
        for (int i = 0; i < in.size(); i++) {
            float[] p = in.get(i), q = in.get((i + 1) % in.size());
            boolean pi = p[2] > near, qi = q[2] > near;
            if (pi) out.add(p);
            if (pi != qi) {
                float t = (near - p[2]) / (q[2] - p[2]);
                float[] m = new float[7];
                for (int k = 0; k < 7; k++) m[k] = p[k] + (q[k] - p[k]) * t;
                out.add(m);
            }
        }
        if (out.size() < 3) return;
        float[][] sp = new float[out.size()][];
        for (int i = 0; i < out.size(); i++) {
            float[] p = out.get(i);
            sp[i] = new float[] {w / 2f + focal * p[0] / p[2], h / 2f - focal * p[1] / p[2], p[3], p[4], p[5], p[6]};
        }
        for (int i = 1; i + 1 < sp.length; i++) fill(sp[0], sp[i], sp[i + 1]);
    }

    static void fill(float[] a, float[] b, float[] c) {
        float area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        if (Math.abs(area) < 1e-6f) return;
        int x0 = Math.max(0, (int) Math.floor(Math.min(a[0], Math.min(b[0], c[0])))), x1 = Math.min(w - 1, (int) Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
        int y0 = Math.max(0, (int) Math.floor(Math.min(a[1], Math.min(b[1], c[1])))), y1 = Math.min(h - 1, (int) Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        float[][] v = {a, b, c};
        for (int py = y0; py <= y1; py++) {
            float y = py + 0.5f;
            // the row's span: where all three edge functions agree in sign with the area
            float lo = x0, hi = x1 + 1;
            for (int e = 0; e < 3; e++) {
                float[] p = v[(e + 1) % 3], q = v[(e + 2) % 3];
                // weight of v[e] at (x, y) is ((q0 - x)(p1... written as A x + B
                // its weight along the row: w(x) = ((p0 - x)(q1 - y) - (p1 - y)(q0 - x)) / area, linear in x
                float slope = (-(q[1] - y) + (p[1] - y)) / area;
                float at0 = ((p[0]) * (q[1] - y) - (p[1] - y) * (q[0])) / area;
                if (Math.abs(slope) < 1e-12f) {
                    if (at0 < 0) { lo = 1; hi = 0; }
                } else {
                    float root = -at0 / slope;
                    if (slope > 0) lo = Math.max(lo, root);
                    else hi = Math.min(hi, root);
                }
            }
            int sx = Math.max(x0, (int) Math.floor(lo - 0.5f)), ex = Math.min(x1, (int) Math.ceil(hi));
            for (int px = sx; px <= ex; px++) {
                float x = px + 0.5f;
                float wa = ((b[0] - x) * (c[1] - y) - (b[1] - y) * (c[0] - x)) / area;
                float wb = ((c[0] - x) * (a[1] - y) - (c[1] - y) * (a[0] - x)) / area;
                float wc = 1 - wa - wb;
                if (wa < 0 || wb < 0 || wc < 0) continue;
                float al = clamp(wa * a[5] + wb * b[5] + wc * c[5]);
                if (al <= 0) continue;
                int i = (py * w + px) * 3;
                buf[i] = buf[i] * (1 - al) + clamp(wa * a[2] + wb * b[2] + wc * c[2]) * al;
                buf[i + 1] = buf[i + 1] * (1 - al) + clamp(wa * a[3] + wb * b[3] + wc * c[3]) * al;
                buf[i + 2] = buf[i + 2] * (1 - al) + clamp(wa * a[4] + wb * b[4] + wc * c[4]) * al;
            }
        }
    }

    static void put(int px, int py, float[] c) {
        int i = (py * w + px) * 3;
        buf[i] = c[0];
        buf[i + 1] = c[1];
        buf[i + 2] = c[2];
    }

    static void blend(int px, int py, float[] c, float a) {
        int i = (py * w + px) * 3;
        buf[i] = buf[i] * (1 - a) + clamp(c[0]) * a;
        buf[i + 1] = buf[i + 1] * (1 - a) + clamp(c[1]) * a;
        buf[i + 2] = buf[i + 2] * (1 - a) + clamp(c[2]) * a;
    }

    static BufferedImage image() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                float r = 0, g = 0, b = 0;
                for (int j = 0; j < SS; j++) {
                    for (int i = 0; i < SS; i++) {
                        int k = ((y * SS + j) * w + x * SS + i) * 3;
                        r += buf[k];
                        g += buf[k + 1];
                        b += buf[k + 2];
                    }
                }
                float n = SS * SS;
                img.setRGB(x, y, (to8(r / n) << 16) | (to8(g / n) << 8) | to8(b / n));
            }
        }
        return img;
    }

    static int to8(float v) {
        return Math.round(clamp(v) * 255);
    }

    // ---- scenes ---------------------------------------------------------------------------------------------------

    public static void main(String[] args) throws Exception {
        if (System.getenv("PW") != null) {
            W = Integer.parseInt(System.getenv("PW"));
            H = W * 9 / 16;
        }
        setHour(0.08f);
        switch (args[0]) {
            case "body" -> bodySheet(args[1]);
            case "still" -> {
                setHour(Float.parseFloat(args[4]));
                tear.wound = Float.parseFloat(args[3]);
                double tick = Double.parseDouble(args[2]);
                act1(tick);
                lookAt(Float.parseFloat(args[5]), Float.parseFloat(args[6]), Float.parseFloat(args[7]), Float.parseFloat(args[8]), Float.parseFloat(args[9]), Float.parseFloat(args[10]));
                ImageIO.write(System.getenv("NODOME") != null ? frameNoDome(tick) : frame(tick), "png", new File(args[1]));
            }
            case "smash" -> smash(args[1]);
            case "prelude" -> prelude(args[1]);
            case "sketch" -> Sketch.draw(args[1]);
            default -> throw new IllegalArgumentException(args[0]);
        }
    }

    /** The body's state through Act 1 at {@code tick} from the first blow: hidden, then forcing in, then reaching. */
    static void act1(double tick) {
        tear.t = tick;
        core = new float[] {tear.cx, coreY(tick), tear.cz};
        look.blight = 0.5f;
        look.eyes = 0.35f;
        look.grip = 0.6f;
        screenSun = tick < DomeTear.BURST;
        body = tick >= DomeTear.BURST - 1;
        float since = (float) (tick - DomeTear.BURST);
        look.open = clamp((since - 260) / 220);
        // hands come down to the rim as the hole bursts, each over the place its rip will tear; as the rip lands it
        // closes on the flap it tore and peels it back, and holds it
        look.reach = clamp(since / 30);
        float[][] to = new float[WitnessMesh.ARMS][];
        boolean holding = false;
        for (int j = 0; j < WitnessMesh.ARMS; j++) {
            float[] g = DomeTear.grip(tear, j);
            float[] p;
            if (g != null) {
                p = new float[] {g[0] + g[3] * 140, g[1] + g[4] * 140, g[2] + g[5] * 140};
                holding = true;
            } else {
                float a = DomeTear.ripAngle(tear, j);
                float e = Math.max(DomeTear.edge(tear, a), DomeTear.HOLE * 0.4f) + 500;
                float x = tear.cx + e * (float) Math.cos(a), z = tear.cz + e * (float) Math.sin(a);
                p = new float[] {x, vaultY((float) Math.hypot(x, z)) + 700, z};
            }
            to[j] = new float[] {p[0] - core[0], p[1] - core[1], p[2] - core[2]};
        }
        look.grip = holding ? 0.85f : 0.45f;
        look.reachTo = to;
        core = new float[] {tear.cx, coreY(tick), tear.cz};
    }

    /**
     * How high the core hangs: far off while it breaks in (its hands come all the way down to the screens), and only
     * once the hole is open does it come down to it, a lurch on each beat.
     */
    static float coreY(double tick) {
        float far = 30000, near = 13500 - 4000 * clamp(tear.wound);
        double since = tick - DomeTear.OPENED;
        if (since <= 0) return far;
        float beats = (float) (since / WitnessMesh.BEAT);
        int whole = (int) Math.floor(beats);
        float step = whole + smooth((beats - whole) / 0.25f);
        return far + (near - far) * smooth(clamp(step / 8));
    }

    static void smash(String dir) throws Exception {
        new File(dir).mkdirs();
        tear.cx = 0;
        tear.cz = 0;
        // ticks to show: each blow and each rip at full rate, so they land as they would; the quiet between faster
        java.util.TreeSet<Double> ticks = new java.util.TreeSet<>();
        for (double t = -20; t < 0; t += 10) ticks.add(t);
        for (double b : new double[] {0, DomeTear.KNOCK_2, DomeTear.BURST}) for (double t = b - 1; t < b + 24; t += 2) ticks.add(t);
        for (double t = 30; t < 1100; t += 16) ticks.add(t);
        for (float r : new float[] {26, 58, 84, 128, 170, 222, 296}) for (double t = DomeTear.BURST + r - 1; t < DomeTear.BURST + r + 14; t += 2) ticks.add(t);
        java.util.List<Double> list = new java.util.ArrayList<>(ticks);
        StringBuilder durations = new StringBuilder();
        int i = 0;
        for (int n = 0; n < list.size(); n++) {
            double t = list.get(n);
            act1(t);
            float jolt = jolt(t);
            lookToward(2200, 30, 1600, jolt * (hash(n, 1, 7) - 0.5f) * 500, 7600 + jolt * (hash(n, 2, 7) - 0.5f) * 500, jolt * (hash(n, 3, 7) - 0.5f) * 500, 92);
            BufferedImage img = frame(t);
            caption(img, t);
            ImageIO.write(img, "png", new File(dir, String.format("f%03d.png", i++)));
            double next = n + 1 < list.size() ? list.get(n + 1) : t + 40;
            durations.append(Math.max(70, Math.min(140, Math.round((next - t) * 50)))).append('\n');
            System.out.println("frame " + i + "/" + list.size() + " t=" + t);
        }
        java.nio.file.Files.writeString(new File(dir, "durations.txt").toPath(), durations);
    }

    /** How hard the view shakes at {@code tick}: each blow, and each rip a little. */
    static float jolt(double tick) {
        float j = 0;
        for (int i = 0; i < 3; i++) {
            double b = tear.blow(i);
            if (tick >= b) j = Math.max(j, (float) Math.exp(-(tick - b) / 3) * (!tear.knock && i == 2 ? 1.6f : 1));
        }
        if (!tear.knock) for (float r : new float[] {26, 58, 84, 128, 170, 222, 296}) {
            double b = DomeTear.BURST + r;
            if (tick >= b) j = Math.max(j, (float) Math.exp(-(tick - b) / 3) * 0.5f);
        }
        return j;
    }

    static void caption(BufferedImage img, double t) {
        String s = t < 0 ? "the screens, as they were" : t < DomeTear.KNOCK_2 ? "first blow: the screens crack, panels drop out"
                : t < DomeTear.BURST ? "second blow: it caves in, and leans on it on the beat" : t < DomeTear.BURST + 300 ? "third blow: it bursts; claws rip it open, one rip at a time"
                : t < DomeTear.OPENED ? "opened; it is still far off" : t < DomeTear.OPENED + 330 ? "now it comes down to the hole, a lurch on each beat"
                : "torn: strips hang, spark and try to repair";
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 15));
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(0, H - 30, W, 30);
        g.setColor(Color.WHITE);
        g.drawString(s, 12, H - 10);
        g.dispose();
    }

    static void bodySheet(String out) throws Exception {
        int cw = W, ch = H;
        BufferedImage sheet = new BufferedImage(cw * 3, ch * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        float[] blights = {0, 0.5f, 1};
        String[] names = {"its own (cured, or glimpsed in the prelude)", "half taken (Act 1)", "wholly the Blight's"};
        screenSun = false;
        tear.t = -1;
        core = new float[] {0, 12000, 0};
        for (int i = 0; i < 3; i++) {
            look.blight = blights[i];
            look.open = i == 0 ? 0.55f : 1;
            look.eyes = i == 0 ? 0.6f : 0.4f;
            look.reach = 0;
            look.reachTo = null;
            look.grip = 0.35f;
            // from the dark beyond the wall, three-quarters on, the eyes on you
            lookToward(-21000, 5000, 12500, 0, 10500, 0, 54);
            body = true;
            BufferedImage img = frameNoDome(400 + i * 37);
            g.drawImage(img, i * cw, 0, null);
            label(g, names[i], i * cw, 0);
        }
        // close up: open eyes, closed ones, sealed ones
        float[] bl = {0, 0.5f, 1};
        String[] names2 = {"close: its own eyes, awake and asleep", "close: arcs re-printed in comb, eyes sealed", "close: an arm forcing in, the core opened"};
        for (int i = 0; i < 3; i++) {
            look.blight = bl[i];
            look.eyes = 0.7f;
            look.open = 1;
            if (i == 2) {
                look.reach = 1;
                look.reachTo = new float[WitnessMesh.ARMS][];
                for (int j = 0; j < WitnessMesh.ARMS; j++) look.reachTo[j] = new float[] {(float) Math.cos(j) * 6000, -9000, (float) Math.sin(j) * 6000};
                lookToward(-9000, 1500, 15000, 0, 8000, 0, 80);
            } else {
                look.reach = 0;
                look.reachTo = null;
                lookToward(-3400, 12500, 5800, 0, 12000, 0, 46);
            }
            BufferedImage img = frameNoDome(800 + i * 91);
            g.drawImage(img, i * cw, ch, null);
            label(g, names2[i], i * cw, ch);
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
    }

    static void label(Graphics2D g, String s, int x, int y) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 16));
        g.setColor(Color.WHITE);
        g.drawString(s, x + 12, y + 24);
    }

    /** The body alone on the dark (as from beyond the wall). */
    static BufferedImage frameNoDome(double tick) {
        buf = new float[w * h * 3];
        for (int py = 0; py < h; py++) for (int px = 0; px < w; px++) put(px, py, outside(ray(px, py)));
        SkyQuads q = new SkyQuads();
        look.time = tick;
        look.ex = cam[0] - core[0];
        look.ey = cam[1] - core[1];
        look.ez = cam[2] - core[2];
        look.dish = 0.6f;
        look.arms = System.getenv("NOARMS") == null;
        if (System.getenv("ONEARM") != null) {
            int only = Integer.parseInt(System.getenv("ONEARM"));
            for (int j = 0; j < WitnessMesh.ARMS; j++) if (j != only && look.reachTo != null) look.reachTo[j] = new float[] {0, 1e7f, 0};
        }
        WitnessMesh.build(look, q.at(core[0], core[1], core[2]));
        q.drawSorted(cam[0], cam[1], cam[2], ArchivistPreview::raster);
        return image();
    }

    static void prelude(String dir) throws Exception {
        new File(dir).mkdirs();
        torn = false;
        tear.t = -1;
        look.blight = 0.3f;
        look.eyes = 0.5f;
        look.open = 0;
        look.reach = 0;
        look.reachTo = null;
        core = new float[] {0, 30000, 0};
        int i = 0;
        // 1: a glimpse: the screens thin for a frame or two; far behind them, a dark shape and a few eyes
        setHour(0.06f);
        lookToward(2600, 30, 1800, 0, 8000, 0, 85);
        look.dim = 0.94f;
        look.eyes = 0.12f;
        float[] gl = {0, 0, 0, 0.22f, 0.4f, 0.12f, 0, 0, 0, 0, 0, 0.3f, 0, 0, 0};
        for (int k = 0; k < gl.length; k++) {
            glimpse = gl[k];
            body = gl[k] > 0;
            screenSun = true;
            BufferedImage img = frame(1000 + k * 2);
            label(img, "prelude: for a frame the screens thin; far behind them, a dark shape and a few eyes");
            ImageIO.write(img, "png", new File(dir, String.format("f%03d.png", i++)));
        }
        glimpse = 0;
        body = false;
        look.dim = 0;
        // 2: the stepped sun blinks
        setHour(0.1f);
        float[] sd = sunDir;
        lookAt(0, 30, 0, (float) Math.toDegrees(Math.atan2(sd[2], sd[0])), (float) Math.toDegrees(Math.asin(sd[1])), 40);
        float[] bl = {0, 0, 0.25f, 0.5f, 0.75f, 1, 1, 0.75f, 0.5f, 0.25f, 0, 0, 0};
        for (float b : bl) {
            blink = b;
            BufferedImage img = frame(0);
            label(img, "prelude: the stepped sun blinks");
            ImageIO.write(img, "png", new File(dir, String.format("f%03d.png", i++)));
        }
        blink = 0;
        // 3: a screen repairs itself, then un-repairs, wrongly, in the Annex's blue
        setHour(0.05f);
        lookToward(0, 30, 0, 3200, 5040, 1400, 32);
        float th = (float) Math.atan2(1400, 3200);
        int seg = (int) Math.floor((th / (Math.PI * 2) + 1) % 1 * SEGS);
        int ring = (int) Math.floor(Math.hypot(3200, 1400) / PANEL_STEP);
        blueRepair = ring * SEGS + seg;
        for (float t = 0; t <= 120; t += 8) {
            blueRepairT = t;
            BufferedImage img = frame(0);
            label(img, "prelude: a screen repairs itself, then un-repairs in Hive blue");
            ImageIO.write(img, "png", new File(dir, String.format("f%03d.png", i++)));
        }
        blueRepair = -1;
        // 4: something knocks from outside, three times on the beat: each knock cracks the screens at once and knocks a
        // few out; then the screens mend it
        setHour(0.07f);
        torn = true;
        tear.knock = true;
        tear.scale = 0.3f;
        tear.gap = WitnessMesh.BEAT;
        tear.cx = -2400;
        tear.cz = 900;
        java.util.TreeSet<Double> kt = new java.util.TreeSet<>();
        for (double t = -6; t < 0; t += 3) kt.add(t);
        for (double b = 0; b <= 80; b += 40) for (double t = b; t < b + 14; t += 2) kt.add(t);
        for (double t = 14; t < 140; t += 8) kt.add(t);
        for (double t = 140; t <= 320; t += 20) kt.add(t);
        int n = 0;
        for (double t : kt) {
            tear.heal = clamp((float) (t - 130) / 180);
            float jolt = jolt(t) * 0.5f;
            lookToward(0, 30, 0, -2400 + jolt * (hash(n, 1, 8) - 0.5f) * 400, 5000 + jolt * (hash(n, 2, 8) - 0.5f) * 400, 900, 50);
            n++;
            BufferedImage img = frame(t);
            label(img, t < 120 ? "prelude: something knocks on the dome from outside, on the beat" : "prelude: the screens mend it");
            ImageIO.write(img, "png", new File(dir, String.format("f%03d.png", i++)));
        }
        torn = false;
        tear.knock = false;
        tear.scale = 1;
        tear.heal = 0;
    }

    static void label(BufferedImage img, String s) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 15));
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(0, H - 30, W, 30);
        g.setColor(Color.WHITE);
        g.drawString(s, 12, H - 10);
        g.dispose();
    }

    // ---- small maths ----------------------------------------------------------------------------------------------

    static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    static float smooth(float x) {
        x = clamp(x);
        return x * x * (3 - 2 * x);
    }

    static float hash(int x, int z, int seed) {
        long hh = (x * 374761393L + z * 668265263L + seed * 2147483647L) & 0xFFFFFFFFL;
        hh = ((hh ^ (hh >> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((hh ^ (hh >> 16)) & 0xFFFF) / 65535f;
    }

    static float[] rgb(int c) {
        return new float[] {((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
    }

    static float[] mix(float[] a, float[] b, float t) {
        return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    static float[] norm3(float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[] {x / l, y / l, z / l};
    }

    static float[] cross3(float[] a, float[] b) {
        return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
}
