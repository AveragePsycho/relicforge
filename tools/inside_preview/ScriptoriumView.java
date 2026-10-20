import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;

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
 * Standing in ring three (the Scriptorium), ray cast through the blocks {@link ScriptoriumPlan} lays down, with the
 * sun-eye blazing close overhead and lighting everything from above, the drop between the hanging pages falling away to
 * ring two far below, and the Gaze (T4A): the eye's stare as a column of light sweeping the band, the canopies' shade
 * the only cover. Run: tools/inside_preview/map.sh walk|gaze.
 */
public class ScriptoriumView {
    static final int W = 960, H = 540;
    static final String TEX = "src/main/resources/assets/relicforge/textures/block/";
    static int x0, y0, z0, nx, ny, nz;
    static Fill[] fill;
    static byte[] tag;
    static final List<float[]> lights = new ArrayList<>();

    public static void main(String[] a) throws Exception {
        if (a.length > 1 && a[1].equals("ground")) { ground(a[0], Long.parseLong(a[2]), Integer.parseInt(a[3])); return; }
        int d = 1, s = ScriptoriumPlan.start(d);
        x0 = s - 12; nx = ScriptoriumPlan.DLEN + 24;
        y0 = RingPlan.FLOOR - 8; ny = RingPlan.WALL + 10;
        z0 = Bands.THREE_Z - Bands.THREE_HALF - RingPlan.WALL_THICK; nz = (Bands.THREE_HALF + RingPlan.WALL_THICK) * 2;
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
        int F = RingPlan.FLOOR, zm = Bands.THREE_Z;
        if (a.length > 1 && a[1].equals("gaze")) { gaze(a[0], s, F, zm); return; }
        person(s + 44.5, F + 1, zm + 10.5, 0x3A8F5A, true);
        // crossing the gap after page 1 on its quill shaft
        person(s + 39.5, F + 1, zm - 15.5, 0x8F6A3A, true);
        // {x, y, z, yaw (deg, 0 = +x), pitch, fov}
        float[][] cams = {
                {s + 5, F + 2.62f, zm - 1.5f, 2, 10, 80},
                {s + 31, F + 3.4f, zm - 12.5f, -12, -20, 84},
                {s + 70, F + 2.62f, zm - 20.5f, 20, 62, 92},
        };
        String[] names = {
                "on district 1's landing by its door: the pages hung ahead on their chains, quill shafts across the gaps, the walls climbing to where the chains hang",
                "at a page's end: a quill shaft over the drop, ring two's Stacks far below in the dark, the next page beyond",
                "looking up from the middle page: the sun-eye filling the sky over the walls, close enough to feel its heat",
        };
        render(a[0], cams, names);
    }

    static void render(String out, float[][] cams, String[] names) throws Exception {
        BufferedImage sheet = new BufferedImage(W, H * cams.length, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        for (int i = 0; i < cams.length; i++) {
            if (gazes != null) gazeX = gazes[i];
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

    /** The Gaze: the eye's stare coming across, one player caught in the open, one under a canopy. */
    static double[] gazes;
    static double gazeX = Double.NaN, gazeZ = 0;
    static final double GAZE_R = 9;

    static void gaze(String out, int s, int F, int zm) throws Exception {
        person(s + 30.5, F + 1, zm - 4.5, 0x3A8F5A, true);
        person(s + 17.5, F + 1, zm + 10.5, 0x8F3A5A, false);
        gazeZ = zm - 2;
        gazes = new double[] {s + 34, s + 22};
        float[][] cams = {
                {s + 4, F + 2.62f, zm + 2.5f, 8, 14, 82},
                {s + 42, F + 13f, zm + 22.5f, -150, -22, 80},
        };
        String[] names = {
                "the Gaze: the sun-eye opens and its stare sweeps the band as a column of white fire; caught in the open, you're seared and Marked",
                "from above: the stare passing a lectern, the page round it blazing, its canopy's shade holding the player under it",
        };
        render(out, cams, names);
    }

    /** Loads district d's blocks (and a margin either side) as {@code v} draws them. */
    static void load(int d, InsidePlan.View v) {
        int s = ScriptoriumPlan.start(d);
        x0 = s - 12; nx = ScriptoriumPlan.DLEN + 24;
        y0 = RingPlan.FLOOR - 8; ny = RingPlan.WALL + 10;
        z0 = Bands.THREE_Z - Bands.THREE_HALF - RingPlan.WALL_THICK; nz = (Bands.THREE_HALF + RingPlan.WALL_THICK) * 2;
        fill = new Fill[nx * ny * nz];
        tag = new byte[nx * ny * nz];
        lights.clear();
        InsidePlan.fill(x0, z0, nx, nz, y0, y0 + ny, v, (x, y, z, f, t) -> {
            int i = idx(x - x0, y - y0, z - z0);
            if (i < 0 || f == Fill.BARRIER || f == Fill.HOLLOW) return;
            fill[i] = f;
            tag[i] = (byte) t;
            float[] c = glow(f, t);
            if (c != null && c[3] > 0) lights.add(new float[] {x + 0.5f, y + 0.5f, z + 0.5f, c[0], c[1], c[2], c[3]});
        });
    }

    static InsidePlan.View at(long t, boolean gates) {
        ScriptoriumPlan.View three = new ScriptoriumPlan.View() {
            public long time() { return t; }
            public boolean gateOpen(int d, int i) { return gates; }
        };
        return new InsidePlan.View() {
            public boolean clean(int dd) { return false; }
            public boolean doorOpen(int dd) { return false; }
            public int battery(int dd, int i) { return 0; }
            public boolean spawnerClean(int dd, int i) { return false; }
            public boolean eyeOpen(int dd) { return false; }
            public int well(int dd, int i) { return 2; }
            public boolean padLit(int dd) { return false; }
            public ScriptoriumPlan.View three() { return three; }
        };
    }

    static long first(java.util.function.LongPredicate p) {
        for (long t = 0; t < 1_000_000; t++) if (p.test(t)) return t;
        return 0;
    }

    /**
     * Ring three's seeded ground as the generator draws it (G3A), for a world seed's district d: the ink deep in its
     * gutter, the wax wall and its seal gate, the leaf standing as a wall at its crease (and half up as a ramp), the quill
     * thicket's stems, and the blotted words, each from where a player would stand to cross it.
     */
    static void ground(String out, long seed, int d) throws Exception {
        com.jams.relicforge.core.archivist.inside.layout.RingLayouts.seed(seed);
        ScriptoriumPlan.Pages P = ScriptoriumPlan.pages(d);
        int s = ScriptoriumPlan.start(d), F = RingPlan.FLOOR, zm = Bands.THREE_Z;
        long turned = first(t -> ScriptoriumPlan.inkDeep(d, t) && ScriptoriumPlan.fold(d, t) == ScriptoriumPlan.Fold.WALL);
        long ramp = first(t -> ScriptoriumPlan.fold(d, t) == ScriptoriumPlan.Fold.RAMP);
        List<float[]> cams = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (var o : P.inks) {
            if (o.l1() - o.l0() < o.z1() - o.z0()) continue;
            // along a gutter, the ink risen deep in it
            cams.add(new float[] {s + o.l0() - 3, F + 3.2f, zm + o.z0() - 2.5f, 8, -18, 80});
            names.add("ink flood, risen: deep ink brimming in the page's gutter (sunk a block into the page; it drags and bites whoever wades in)");
            break;
        }
        if (!P.gates.isEmpty()) {
            var g = P.gates.get(0);
            cams.add(new float[] {s + g.l0() - 7, F + 2.62f, zm + (g.z0() + g.z1()) / 2f + 0.5f, 0, 8, 80});
            names.add("seal gate: the wax wall across the page, its gate between plate jambs under a sealed lintel; pour Font into it and it opens for good");
        }
        for (var f : P.leaves) {
            float cz = zm + (f.z0() + f.z1()) / 2f + 0.5f;
            cams.add(new float[] {s + f.crease() - f.dir() * 9 + 0.5f, F + 2.62f, cz - 9, f.dir() > 0 ? 25 : 155, 14, 84});
            names.add("folding page, standing: the leaf past the crease folded straight up into a wall, the drop to ring two where it lay");
            break;
        }
        for (var o : P.thickets) {
            cams.add(new float[] {s + o.l0() - 3, F + 2.62f, zm + (o.z0() + o.z1()) / 2f, 0, 2, 80});
            names.add("quill thicket: stems standing over a floor of fallen quills; slow going, and cells hide among them");
            break;
        }
        for (var o : P.blots) {
            cams.add(new float[] {s + o.l0() - 4, F + 5f, zm + (o.z0() + o.z1()) / 2f, 0, -30, 84});
            names.add("blotted words: the page erased in blots (the drop beneath), a set written back for a while; the layout keeps a way across");
            break;
        }
        load(d, at(turned, false));
        render(out, cams.toArray(new float[0][]), names.toArray(new String[0]));
        if (!P.leaves.isEmpty()) {
            var f = P.leaves.get(0);
            float cz = zm + (f.z0() + f.z1()) / 2f + 0.5f;
            load(d, at(ramp, false));
            render(out.replace(".png", "-ramp.png"), new float[][] {{s + f.crease() - f.dir() * 9 + 0.5f, F + 2.62f, cz - 9, f.dir() > 0 ? 25 : 155, 14, 84}},
                    new String[] {"folding page, lifting: the leaf half up as a ramp, stairs climbing off its crease into the air over the drop"});
        }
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

    static final float[] FOG = {0.16f, 0.12f, 0.08f};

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
        return false;
    }

    /** Whether (x, y, z) stands in the Gaze's column and nothing over it shades it. */
    static boolean inGaze(double x, double y, double z) {
        if (Double.isNaN(gazeX) || Math.hypot(x - gazeX, z - gazeZ) > GAZE_R) return false;
        return !roofed(x, y, z);
    }

    /** Whether anything solid stands over (x, y, z). */
    static boolean roofed(double x, double y, double z) {
        int bx = (int) Math.floor(x) - x0, bz = (int) Math.floor(z) - z0;
        for (int yy = (int) Math.floor(y) + 1 - y0; yy < ny; yy++) {
            int i = idx(bx, yy, bz);
            if (i >= 0 && fill[i] != null && fill[i] != Fill.CHAIN) return true;
        }
        return false;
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
                // a silhouette against the stare, not lost in it
                for (int q = 0; q < 3; q++) lit[q] = Math.min(lit[q], 0.5f);
                col = new float[] {lin((rgb >> 16) & 255) * sh * lit[0] * 2.2f, lin((rgb >> 8) & 255) * sh * lit[1] * 2.2f, lin(rgb & 255) * sh * lit[2] * 2.2f};
            }
        }
        if (!Double.isNaN(gazeX)) {
            // the stare as a column of light: the ray's length inside it glows
            double inside = 0;
            for (double t = 0.5; t < Math.min(far, 200); t += 0.5) {
                double px = ox + dx * t, pz = oz + dz * t, py = oy + dy * t;
                if (Math.hypot(px - gazeX, pz - gazeZ) < GAZE_R && py > RingPlan.FLOOR && !roofed(px, py, pz)) inside += 0.5;
            }
            float k = (float) Math.min(0.85, inside / 30);
            col[0] = col[0] * (1 - k) + 3.0f * k; col[1] = col[1] * (1 - k) + 2.4f * k; col[2] = col[2] * (1 - k) + 1.5f * k;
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
            float fog = (float) Math.min(0.85, Math.pow(dist / 260, 1.6));
            for (int k = 0; k < 3; k++) out[k] = out[k] * (1 - fog) + FOG[k] * fog;
            return out;
        }
        return sky(ox, oy, oz, dx, dy, dz);
    }

    /** The sky from ring three: the sun-eye a great disc overhead, ring two's band curving far below through the drop. */
    static float[] sky(double ox, double oy, double oz, double dx, double dy, double dz) {
        if (dy < -0.05) {
            // the drop: ring two's Stacks far below, dim lamps in a dark band
            double t = (oy - (RingPlan.FLOOR - 62)) / -dy, hx = ox + dx * t, hz = oz + dz * t;
            boolean band = Math.abs(hz - oz) < 44 + Math.abs(hx - ox) * 0.05;
            float lamp = band && Math.floorMod((long) Math.floor(hx / 6) * 31 + (long) Math.floor(hz / 6) * 17, 23) == 0 ? 0.25f : 0;
            float k = band ? 0.05f : 0.012f;
            float fade = (float) Math.min(1, t / 400);
            return new float[] {k + lamp + 0.04f * fade, k * 0.85f + lamp * 0.8f + 0.03f * fade, k * 0.7f + lamp * 0.5f + 0.025f * fade};
        }
        // the sun-eye: straight up from the band's middle, filling some 70 degrees of sky
        double up = dy, ang = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, up))));
        if (ang < 36) {
            double r = ang / 36;
            double ex = dx, ez = dz;
            double a = Math.atan2(ez, ex);
            float[] c;
            if (r < 0.16) c = new float[] {0.02f, 0.01f, 0.02f};                       // the pupil
            else if (r < 0.5) {
                double streak = 0.5 + 0.5 * Math.sin(a * 23 + r * 9);
                c = new float[] {(float) (1.6 + streak * 0.8), (float) (0.45 + streak * 0.35), 0.08f};
            } else if (r < 0.92) c = new float[] {3.2f, 2.6f, 1.6f};                  // the blazing white of it
            else c = new float[] {(float) (3.0 * (1 - r) / 0.08 + 0.6), (float) (2.0 * (1 - r) / 0.08 + 0.4), 0.3f};
            return c;
        }
        // the glare round it, then the far rings' dark
        float g = (float) Math.max(0, 1 - (ang - 36) / 50);
        return new float[] {0.05f + 0.9f * g * g, 0.035f + 0.6f * g * g, 0.03f + 0.3f * g * g};
    }

    static float[] light(double x, double y, double z, int nX, int nY, int nZ) {
        // the sun-eye overhead lights whatever faces up and isn't roofed over; the walls and undersides stay dim
        boolean shade = roofed(x, y + 0.02, z);
        float sun = shade ? 0.08f : nY > 0 ? 0.62f : nY < 0 ? 0.04f : 0.26f;
        float[] l = {sun * 1.0f, sun * 0.86f, sun * 0.66f};
        if (inGaze(x, y, z)) {
            l[0] += 9; l[1] += 7; l[2] += 4.5f;
        } else if (!Double.isNaN(gazeX)) {
            double gap = Math.hypot(x - gazeX, z - gazeZ) - GAZE_R;
            if (gap > 0 && gap < 12) {
                float k = (float) (1.6 / (1 + gap * gap / 6));
                l[0] += k; l[1] += k * 0.8f; l[2] += k * 0.5f;
            }
        }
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
            case WAX -> t == 1 ? new float[] {1.0f, 0.6f, 0.3f, 1.2f} : null;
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
            case CHAIN -> (i >= 6 && i <= 9) ? mix(70 + noise(i, j, 17, 8), 70, 78) : 0x000000;
            case QUILL -> t == 1 ? mix(150, 160, 172) : mix(236 + noise(i, j, 19, 6), 230, 214 - (i == 7 || i == 8 ? 40 : 0));
            case WAX -> t == 1 ? mix(255, 150, 70) : mix(150 + noise(i, j, 21, 10), 24, 24);
            case INK_FLOOD -> png(a + "ink_flood")[j * 16 + i];
            case FOLD_STAIR -> vellum(i, j, x, z);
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
