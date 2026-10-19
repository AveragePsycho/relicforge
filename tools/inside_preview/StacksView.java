import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan;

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
import java.util.Random;

/**
 * Standing in ring two (the Stacks), ray cast through the blocks {@link StacksPlan} lays down: the Archivist's own block
 * textures where ring one already has them, and drawn looks for the Stacks' new blocks (vellum, ink, shelves, books,
 * specimens, rails, index stone, desk) as the preview proposes them. Lit by the wall lamps in the margins and the
 * organs; the sky is left a plain dark vault. Run: tools/inside_preview/map.sh hall.
 */
public class StacksView {
    static final int W = 960, H = 540;
    static final String TEX = "src/main/resources/assets/relicforge/textures/block/";
    static int x0, y0, z0, nx, ny, nz;
    static Fill[] fill;
    static byte[] tag;
    static final List<float[]> lights = new ArrayList<>();

    public static void main(String[] a) throws Exception {
        int d = 1, s = StacksPlan.start(d);
        x0 = s - 12; nx = StacksPlan.DLEN + 24;
        y0 = RingPlan.FLOOR - 1; ny = RingPlan.WALL + 3;
        z0 = Bands.TWO_Z - Bands.TWO_HALF - RingPlan.WALL_THICK; nz = (Bands.TWO_HALF + RingPlan.WALL_THICK) * 2;
        fill = new Fill[nx * ny * nz];
        tag = new byte[nx * ny * nz];
        InsidePlan.fill(x0, z0, nx, nz, y0, y0 + ny, InsidePlan.FRESH, (x, y, z, f, t) -> {
            int i = idx(x - x0, y - y0, z - z0);
            if (i < 0 || f == Fill.BARRIER || f == Fill.HOLLOW) return;
            fill[i] = f;
            tag[i] = (byte) t;
            float[] c = glow(f, t);
            if (c != null && c[3] > 0) lights.add(new float[] {x + 0.5f, y + 0.5f, z + 0.5f, c[0], c[1], c[2], c[3]});
        });
        int F = RingPlan.FLOOR, zm = Bands.TWO_Z;
        if (a.length > 1 && a[1].equals("page")) { page(a[0], s, F, zm); return; }
        // {x, y, z, yaw (deg, 0 = +x), pitch, fov}
        float[][] cams = {
                {s + 8, F + 2.62f, zm + 3.5f, 4, 6, 78},
                {s + 30, StacksPlan.G1 + 2.62f, zm - 21.5f, 10, 2, 78},
                {s + 139, F + 2.62f, zm - 13.5f, -90, 16, 78},
        };
        String[] names = {
                "in the nave of district 1, by its door: the ruled vellum floor, the shelf rows either side under the first gallery, the great eye ahead",
                "up on the first gallery: the upper shelf rows on your left under the second gallery, the rail and the nave on your right",
                "from the nave's edge down an aisle between two shelf rows, under the first gallery, to the shelving wall",
        };
        BufferedImage sheet = new BufferedImage(W, H * cams.length, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        for (int i = 0; i < cams.length; i++) {
            g.drawImage(render(cams[i]), 0, i * H, null);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
            g.setColor(new Color(0, 0, 0, 160));
            g.fillRect(0, i * H, W, 24);
            g.setColor(new Color(0xEBE1CD));
            g.drawString(names[i], 8, i * H + 17);
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(a[0]));
    }

    /** The Page-turn coming down the hall: one player caught in the open, one sheltering in a margin. */
    static void page(String out, int s, int F, int zm) throws Exception {
        person(s + 76, F + 1, zm - 6, 0x3A8F5A, true);
        // in a margin (l 82..85), back to the wall
        person(s + 83.5, F + 1, zm - 46, 0x8F3A5A, false);
        person(s + 106.5, F + 1, zm - 45.2, 0x3A5A8F, false);
        float[][] cams = {
                {s + 50, F + 2.62f, zm - 4.5f, -8, 8, 80},
                {s + 109.3f, F + 2.62f, zm - 46.6f, 108, 4, 95},
        };
        double[] pages = {s + 128, s + 101};
        String[] names = {
                "the Page-turn coming round: a white leaf sweeping the hall, wiping what it passes; one player caught in the open, one in a margin",
                "sheltering in a margin as the leaf goes by: the hall behind it wiped white, the alcove untouched",
        };
        BufferedImage sheet = new BufferedImage(W, H * cams.length, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        for (int i = 0; i < cams.length; i++) {
            pageX = pages[i];
            g.drawImage(render(cams[i]), 0, i * H, null);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
            g.setColor(new Color(0, 0, 0, 160));
            g.fillRect(0, i * H, W, 24);
            g.setColor(new Color(0xEBE1CD));
            g.drawString(names[i], 8, i * H + 17);
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
    }

    /** A blocky player: legs, body, arms, head (running: a stride and arms out). */
    static void person(double x, double y, double z, int shirt, boolean running) {
        int skin = 0xC69C78, legs = 0x2E3550;
        double st = running ? 0.25 : 0;
        boxes.add(new double[] {x - 0.12 - st, y, z - 0.25, x + 0.12 - st, y + 0.75, z, legs});
        boxes.add(new double[] {x - 0.12 + st, y, z, x + 0.12 + st, y + 0.75, z + 0.25, legs});
        boxes.add(new double[] {x - 0.13, y + 0.75, z - 0.25, x + 0.13, y + 1.5, z + 0.25, shirt});
        boxes.add(new double[] {x - 0.12 + st, y + 0.8, z - 0.5, x + 0.12 + st, y + 1.5, z - 0.25, skin});
        boxes.add(new double[] {x - 0.12 - st, y + 0.8, z + 0.25, x + 0.12 - st, y + 1.5, z + 0.5, skin});
        boxes.add(new double[] {x - 0.25, y + 1.5, z - 0.25, x + 0.25, y + 2.0, z + 0.25, skin});
    }

    static int idx(int x, int y, int z) {
        if (x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz) return -1;
        return (x * ny + y) * nz + z;
    }

    static BufferedImage render(float[] c) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        double yaw = Math.toRadians(c[3]), pitch = Math.toRadians(c[4]), t = Math.tan(Math.toRadians(c[5]) / 2);
        double[] fw = {Math.cos(pitch) * Math.cos(yaw), Math.sin(pitch), Math.cos(pitch) * Math.sin(yaw)};
        double[] rt = {-Math.sin(yaw), 0, Math.cos(yaw)};
        double[] up = {rt[1] * fw[2] - rt[2] * fw[1], rt[2] * fw[0] - rt[0] * fw[2], rt[0] * fw[1] - rt[1] * fw[0]};
        if (up[1] < 0) up = new double[] {-up[0], -up[1], -up[2]};
        int ss = 2;
        for (int py = 0; py < H; py++) {
            for (int px = 0; px < W; px++) {
                float r = 0, gg = 0, b = 0;
                for (int sy = 0; sy < ss; sy++) for (int sx = 0; sx < ss; sx++) {
                    double u = ((px + (sx + 0.5) / ss) / W * 2 - 1) * t, v = -((py + (sy + 0.5) / ss) / H * 2 - 1) * t * H / W;
                    double dx = fw[0] + rt[0] * u + up[0] * v, dy = fw[1] + rt[1] * u + up[1] * v, dz = fw[2] + rt[2] * u + up[2] * v;
                    double n = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    float[] col = cast(c[0], c[1], c[2], dx / n, dy / n, dz / n);
                    r += col[0]; gg += col[1]; b += col[2];
                }
                int q = ss * ss;
                img.setRGB(px, py, rgb(r / q, gg / q, b / q));
            }
        }
        return img;
    }

    static int rgb(float r, float g, float b) {
        // a soft shoulder so lamps bloom rather than clip
        r = r / (1 + r * 0.25f) * 1.25f; g = g / (1 + g * 0.25f) * 1.25f; b = b / (1 + b * 0.25f) * 1.25f;
        return (cl(r) << 16) | (cl(g) << 8) | cl(b);
    }

    static int cl(float v) {
        return Math.max(0, Math.min(255, (int) (Math.pow(Math.max(0, v), 1 / 2.2) * 255)));
    }

    static final float[] FOG = {0.05f, 0.04f, 0.035f};

    /** The Page-turn's leading face at the floor (x), or NaN for none; the boxes of people standing about. */
    static double pageX = Double.NaN;
    static final List<double[]> boxes = new ArrayList<>();
    static double hitDist;

    /** Where the page's face stands at height {@code y}: it leans ahead as it rises, curling over like a turning leaf. */
    static double pageAt(double y) {
        double h = Math.max(0, y - RingPlan.FLOOR) / 56.0;
        return pageX - 20 * h * h;
    }

    static boolean inPage(double x, double y, double z) {
        return Math.abs(z - Bands.TWO_Z) < Bands.TWO_HALF && y > RingPlan.FLOOR && y < RingPlan.FLOOR + RingPlan.WALL + 6;
    }

    static float[] cast(double ox, double oy, double oz, double dx, double dy, double dz) {
        float[] col = castWorld(ox, oy, oz, dx, dy, dz);
        double far = Math.min(hitDist, 260);
        // people
        for (double[] b : boxes) {
            double t0 = 0, t1 = far;
            double[] o = {ox, oy, oz}, dd = {dx, dy, dz};
            boolean ok = true;
            int axis = 0;
            for (int k = 0; k < 3 && ok; k++) {
                if (Math.abs(dd[k]) < 1e-9) { if (o[k] < b[k] || o[k] > b[k + 3]) ok = false; continue; }
                double a = (b[k] - o[k]) / dd[k], c = (b[k + 3] - o[k]) / dd[k];
                if (a > c) { double q = a; a = c; c = q; }
                if (a > t0) { t0 = a; axis = k; }
                t1 = Math.min(t1, c);
                if (t0 > t1) ok = false;
            }
            if (ok && t0 > 0 && t0 < far) {
                far = t0;
                int rgb = (int) b[6];
                float sh = axis == 1 ? 1f : axis == 0 ? 0.8f : 0.65f;
                float[] lit = light(ox + dx * t0, oy + dy * t0, oz + dz * t0, 0, 1, 0);
                col = new float[] {lin((rgb >> 16) & 255) * sh * lit[0] * 2.2f, lin((rgb >> 8) & 255) * sh * lit[1] * 2.2f, lin(rgb & 255) * sh * lit[2] * 2.2f};
            }
        }
        if (Double.isNaN(pageX)) return col;
        // the passed side is wiped white
        double hx = ox + dx * far, hy = oy + dy * far, hz = oz + dz * far;
        if (far < 250 && hx > pageAt(hy) && inPage(hx, hy, hz)) {
            float w = 0.55f;
            for (int k = 0; k < 3; k++) col[k] = col[k] * (1 - w) + 0.9f * w;
        }
        // the page itself: the first crossing of its face before whatever the ray hits
        double prev = ox - pageAt(oy);
        for (double t = 2; t < far + 2; t += 2) {
            double px = ox + dx * t, py = oy + dy * t, pz = oz + dz * t;
            double g = px - pageAt(py);
            if ((g > 0) != (prev > 0) && inPage(px, py, pz)) {
                double lo = t - 2, hi = t;
                for (int it = 0; it < 12; it++) {
                    double m = (lo + hi) / 2, gm = ox + dx * m - pageAt(oy + dy * m);
                    if ((gm > 0) == (prev > 0)) lo = m; else hi = m;
                }
                double yy = oy + dy * hi, zz = oz + dz * hi;
                // paper with lines of writing faintly through it, a hard bright edge low down where it meets the floor
                double ry = (yy - RingPlan.FLOOR) % 3;
                boolean line = ry < 0.35 && Math.floorMod((long) Math.floor((zz + yy * 7) / 2.3), 5) != 0;
                float a = line ? 0.9f : 0.78f;
                float v = line ? 0.55f : 1.3f;
                if (yy < RingPlan.FLOOR + 1.6) { v = 2.2f; a = 0.95f; }
                float[] paper = {v, v * 0.98f, v * 0.93f};
                for (int k = 0; k < 3; k++) col[k] = col[k] * (1 - a) + paper[k] * a;
                return col;
            }
            prev = g;
        }
        return col;
    }

    static float[] castWorld(double ox, double oy, double oz, double dx, double dy, double dz) {
        hitDist = 1e9;
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double tx = dx == 0 ? 1e9 : ((dx > 0 ? x + 1 - ox : ox - x) / Math.abs(dx));
        double ty = dy == 0 ? 1e9 : ((dy > 0 ? y + 1 - oy : oy - y) / Math.abs(dy));
        double tz = dz == 0 ? 1e9 : ((dz > 0 ? z + 1 - oz : oz - z) / Math.abs(dz));
        double ddx = Math.abs(1 / dx), ddy = Math.abs(1 / dy), ddz = Math.abs(1 / dz);
        int face = -1;
        double dist = 0;
        for (int step = 0; step < 900; step++) {
            if (tx < ty && tx < tz) { x += sx; dist = tx; tx += ddx; face = 0; }
            else if (ty < tz) { y += sy; dist = ty; ty += ddy; face = 1; }
            else { z += sz; dist = tz; tz += ddz; face = 2; }
            if (dist > 260) break;
            int i = idx(x - x0, y - y0, z - z0);
            if (i < 0) {
                if (y - y0 >= ny) break;
                continue;
            }
            Fill f = fill[i];
            if (f == null) continue;
            double hx = ox + dx * dist, hy = oy + dy * dist, hz = oz + dz * dist;
            double tu, tv;
            int nX = 0, nY = 0, nZ = 0;
            if (face == 0) { tu = hz - Math.floor(hz); tv = 1 - (hy - Math.floor(hy)); nX = -sx; }
            else if (face == 1) { tu = hx - Math.floor(hx); tv = hz - Math.floor(hz); nY = -sy; }
            else { tu = hx - Math.floor(hx); tv = 1 - (hy - Math.floor(hy)); nZ = -sz; }
            float[] alb = texel(f, tag[i], face == 1, tu, tv, x, y, z);
            float[] em = glow(f, tag[i]);
            float[] lit = light(hx + nX * 0.01, hy + nY * 0.01, hz + nZ * 0.01, nX, nY, nZ);
            float[] out = new float[3];
            for (int k = 0; k < 3; k++) {
                out[k] = alb[k] * lit[k];
                if (em != null) out[k] = Math.max(out[k], alb[k] * em[k] * 1.6f);
            }
            hitDist = dist;
            float fog = (float) Math.min(1, Math.pow(dist / 230, 1.6));
            for (int k = 0; k < 3; k++) out[k] = out[k] * (1 - fog) + FOG[k] * fog;
            return out;
        }
        // the dark vault overhead, a little warmer toward the horizon
        float h = (float) Math.max(0, dy);
        return new float[] {0.03f + 0.03f * (1 - h), 0.025f + 0.022f * (1 - h), 0.03f + 0.012f * (1 - h)};
    }

    static float[] light(double x, double y, double z, int nX, int nY, int nZ) {
        // overhead gloom from the open vault (tops catch the most), then the lamps and organs
        float sky = nY > 0 ? 0.20f : nY < 0 ? 0.05f : 0.11f;
        float open = y > RingPlan.FLOOR + 30 ? 1 : 0.55f + 0.45f * (float) ((y - RingPlan.FLOOR) / 30);
        float[] l = {sky * open * 1.0f, sky * open * 0.92f, sky * open * 0.86f};
        if (!Double.isNaN(pageX) && inPage(x, y, z)) {
            // the page lights what is near it, the wiped side most
            double gap = x - pageAt(y);
            double k = gap > 0 ? 0.9 : 2.4 / (1 + gap * gap / 30.0);
            l[0] += k; l[1] += k * 0.98f; l[2] += k * 0.95f;
        }
        for (float[] s : lights) {
            double ex = s[0] - x, ey = s[1] - y, ez = s[2] - z, d2 = ex * ex + ey * ey + ez * ez;
            if (d2 > 26 * 26) continue;
            double dd = Math.sqrt(d2);
            double lam = Math.max(0, (ex * nX + ey * nY + ez * nZ) / dd) * 0.75 + 0.25;
            double k = s[6] * lam / (1 + d2 / 22.0) * Math.max(0, 1 - dd / 26);
            l[0] += s[3] * k; l[1] += s[4] * k; l[2] += s[5] * k;
        }
        return l;
    }

    /** What a fill gives off: {r, g, b, strength as a light}, or null. */
    static float[] glow(Fill f, int t) {
        return switch (f) {
            case LAMP -> new float[] {1.0f, 0.82f, 0.52f, 3.2f};
            case BATTERY_CORE -> t == 0 ? null : new float[] {0.6f, 0.9f, 1.0f, 1.2f * t};
            case BATTERY_SHELL -> t >= 2 ? new float[] {0.6f, 0.9f, 1.0f, 0} : null;
            case FONT -> new float[] {1.0f, 1.0f, 1.0f, 2.0f};
            case SOCKET_SEAM -> new float[] {0.3f, 0.6f, 1.0f, 0.5f};
            case MARROW_CORE -> new float[] {0.45f, 0.6f, 1.0f, 1.2f};
            case INDEX -> t == 1 ? new float[] {1.0f, 0.5f, 0.9f, 1.5f} : null;
            default -> null;
        };
    }

    // ---- looks -------------------------------------------------------------------------------------------------------

    static final Map<String, int[]> PNG = new HashMap<>();

    static int[] png(String name) {
        return PNG.computeIfAbsent(name, n -> {
            try {
                BufferedImage im = ImageIO.read(new File(TEX + n + ".png"));
                int[] px = new int[256];
                for (int j = 0; j < 16; j++) for (int i = 0; i < 16; i++) px[j * 16 + i] = im.getRGB(i, j);
                return px;
            } catch (Exception e) {
                throw new RuntimeException(n, e);
            }
        });
    }

    static float[] texel(Fill f, int t, boolean top, double u, double v, int x, int y, int z) {
        int i = Math.min(15, (int) (u * 16)), j = Math.min(15, (int) (v * 16));
        String a = "archivist_";
        int c = switch (f) {
            case TISSUE_DEEP -> png(a + "tissue_deep")[j * 16 + i];
            case PLATE -> png(a + "plate")[j * 16 + i];
            case PLATE_RIB -> png(a + "plate_rib")[j * 16 + i];
            case PLATE_DARK -> png(a + "plate_cap")[j * 16 + i];
            case LAMP -> png(a + "lamp")[j * 16 + i];
            case DOOR_LID -> png(a + (t == 2 ? "iris_seam" : "iris_blade_" + t))[j * 16 + i];
            case DOOR_RIM -> png(a + "iris_rim")[j * 16 + i];
            case SOCKET_RIM -> png(a + "socket_rim")[j * 16 + i];
            case SOCKET_SEAM -> png(a + "iris_seam")[j * 16 + i];
            case SOCKET_LID -> png(a + "socket_lid")[j * 16 + i];
            case BATTERY_SHELL -> png(a + "battery_shell_" + t)[j * 16 + i];
            case BATTERY_CORE -> png(a + "battery_core_" + t)[j * 16 + i];
            case MARROW -> png(a + "marrow")[j * 16 + i];
            case MARROW_CORE -> png(a + "marrow_core")[j * 16 + i];
            case WELL_RIM -> png(a + "well_rim")[j * 16 + i];
            case WELL_BED -> png(a + "well_bed")[j * 16 + i];
            case FONT -> 0xFFFFFF;
            case VELLUM -> vellum(i, j, x, z);
            case INK -> ink(i, j, x, z);
            case SHELF, RAIL -> wood(i, j, top, f == Fill.RAIL);
            case BOOKS -> top ? wood(i, j, true, false) : books(i, j, t, x, y, z);
            case SPECIMEN -> top ? wood(i, j, true, false) : specimen(i, j, t);
            case INDEX -> index(i, j, t == 1);
            case DESK -> top ? desk(i, j) : wood(i, j, false, false);
            default -> 0x888888;
        };
        return new float[] {lin((c >> 16) & 255), lin((c >> 8) & 255), lin(c & 255)};
    }

    static float lin(int v) {
        return (float) Math.pow(v / 255.0, 2.2);
    }

    static int noise(int i, int j, int seed, int amp) {
        long h = (i * 73856093L) ^ (j * 19349663L) ^ (seed * 83492791L);
        h = (h ^ (h >>> 13)) * 0x5bd1e995L;
        return (int) ((h >>> 7) % (amp * 2 + 1)) - amp;
    }

    static int mix(int r, int g, int b) {
        return (Math.max(0, Math.min(255, r)) << 16) | (Math.max(0, Math.min(255, g)) << 8) | Math.max(0, Math.min(255, b));
    }

    static int vellum(int i, int j, int x, int z) {
        int n = noise(i + x * 16, j + z * 16, 3, 6);
        int r = 226 + n, g = 212 + n, b = 180 + n;
        if (j == 15) { r -= 30; g -= 32; b -= 34; }  // a ruled line every block across the grain
        return mix(r, g, b);
    }

    static int ink(int i, int j, int x, int z) {
        int n = noise(i + x * 16, j + z * 16, 5, 5);
        boolean pale = j < 3 || j > 12;  // a stroke inside the vellum's margin
        return pale ? mix(200 + n, 186 + n, 156 + n) : mix(38 + n, 30 + n, 28 + n);
    }

    static int wood(int i, int j, boolean top, boolean rail) {
        int grain = noise(top ? j / 3 : i / 2, top ? 0 : 0, 9, 8) + noise(i, j, 11, 4);
        int r = 84 + grain, g = 54 + grain, b = 32 + grain;
        if (!top && (j == 0 || j == 15)) { r -= 22; g -= 16; b -= 10; }
        if (rail && !top && j > 3 && j < 13 && (i < 2 || i > 13)) { r = 196; g = 160; b = 96; }  // gilt caps
        return mix(r, g, b);
    }

    static final int[][] SPINES = {{120, 34, 30}, {38, 66, 48}, {34, 44, 82}, {150, 110, 52}, {40, 32, 30}, {98, 70, 108}, {176, 160, 128}};

    static int books(int i, int j, int t, int x, int y, int z) {
        // spines of two to three pixels, a gilt band near the top of each, heights uneven
        Random rnd = new Random(x * 341873128712L + y * 132897987541L + z * 9127L + t);
        int at = 0, k = 0;
        int[] edges = new int[8];
        while (at < 16 && k < 8) { edges[k++] = at; at += 2 + rnd.nextInt(2); }
        int sp = 0;
        for (int q = 0; q < k; q++) if (i >= edges[q]) sp = q;
        Random b = new Random(x * 31L + y * 977L + z * 131L + sp * 7919L);
        int[] col = SPINES[b.nextInt(SPINES.length)];
        int topGap = b.nextInt(4);
        if (j < topGap) return mix(26, 18, 14);  // the shelf's shadow over a short book
        int n = noise(i, j, sp, 6);
        if (i == edges[sp]) n -= 24;
        if (j == topGap + 2 || j == 12) return mix(206, 170, 96);
        return mix(col[0] + n, col[1] + n, col[2] + n);
    }

    static int specimen(int i, int j, int t) {
        if (i == 0 || i == 15 || j == 0 || j == 15) return mix(200, 164, 98);  // the brass frame
        // a jar of pale fluid, something blocky of what it took inside
        boolean thing = switch (t & 3) {
            case 0 -> i >= 5 && i <= 10 && j >= 5 && j <= 12;
            case 1 -> (i >= 4 && i <= 11 && j >= 9 && j <= 12) || (i >= 6 && i <= 9 && j >= 4 && j <= 9);
            case 2 -> (i >= 3 && i <= 12 && j >= 10 && j <= 12) || ((i == 4 || i == 11) && j >= 4 && j < 10);
            default -> i >= 6 && i <= 9 && j >= 3 && j <= 13;
        };
        if (thing) return mix(70 + noise(i, j, t, 6), 58, 52);
        boolean shine = i == 3 && j > 2 && j < 12;
        return shine ? mix(220, 240, 236) : mix(128 + noise(i, j, 2, 4), 168, 162);
    }

    static int index(int i, int j, boolean lit) {
        int n = noise(i, j, 13, 7);
        boolean glyph = (i == 4 || i == 11) && j > 3 && j < 12 || (j == 4 || j == 11) && i > 3 && i < 12 || (i == j && i > 5 && i < 10);
        if (glyph) return lit ? mix(255, 120, 230) : mix(60, 54, 58);
        return mix(186 + n, 180 + n, 172 + n);
    }

    static int desk(int i, int j) {
        boolean page = i > 2 && i < 13 && j > 3 && j < 12;
        if (page) return (j % 2 == 0 && i > 3 && i < 12) ? mix(80, 66, 56) : mix(230, 218, 190);
        return wood(i, j, true, false);
    }
}
