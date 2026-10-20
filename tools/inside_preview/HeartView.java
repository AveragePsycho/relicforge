import com.jams.relicforge.client.archivist.inside.cells.CellMesh;
import com.jams.relicforge.client.archivist.inside.cells.HeartModels;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.HeartPlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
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
import java.util.stream.IntStream;

/**
 * The Heart's chamber inside the sun-eye (archivist-inside-design.md H1A, H4 again), ray cast through the blocks
 * {@link HeartPlan} lays down (as ScriptoriumView casts ring three's), with the Heart's forms drawn into the same frame
 * from the game's own meshes ({@link HeartModels} into a {@link CellMesh}): every quad lit by the chamber's lights and
 * depth tested against the blocks. The chamber is dark but for its own lights: the pupil in the floor glowing up from
 * below, the lamps up the ribs, the batteries and lances, the Heart itself blue-white. Run: tools/inside_preview/map.sh
 * heart|fallen (heart writes heart-chamber, heart-ledge, heart-root; fallen writes heart-fallen).
 */
public class HeartView {
    static final String TEX = "src/main/resources/assets/relicforge/textures/block/";
    static final int SS = 2;
    static int x0, y0, z0, nx, ny, nz;
    static Fill[] fill;
    static byte[] tag;
    static final double CX = Bands.HEART_X + 0.5, CZ = Bands.HEART_Z + 0.5;
    static final int F = RingPlan.FLOOR, STAND = F + 1;
    static int[] charges = {0, 0, 0, 0, 0, 0};

    /** Point lights: x y z, r g b, strength, falloff (blocks squared), range. */
    static final List<float[]> lights = new ArrayList<>(), blockLights = new ArrayList<>();
    /** Glowing beams and halos: x0 y0 z0 x1 y1 z1, radius, r g b, strength. */
    static final List<double[]> beams = new ArrayList<>();
    /** The models' quads, world space, lit: 4 x (x y z r g b a) and a flag (1 see-through). */
    static final List<float[]> quads = new ArrayList<>();
    static final CellMesh MESH = new CellMesh();
    /** A dim fill so the far walls read in the dark. */
    static float AMBIENT = 0.035f;

    public static void main(String[] a) throws Exception {
        for (String n : new String[] {"archivist_tissue_deep", "archivist_plate", "archivist_plate_rib", "archivist_plate_cap", "archivist_lamp", "archivist_lens",
                "archivist_lens_rim", "archivist_eye_pupil", "archivist_crust_edge", "archivist_vein"}) png(n);
        for (int c = 0; c < 4; c++) {
            png("archivist_battery_shell_" + c);
            png("archivist_battery_core_" + c);
        }
        String out = a[0], mode = a.length > 1 ? a[1] : "heart";
        if (mode.equals("fallen")) fallen(out + "/heart-fallen.png");
        else if (mode.equals("room")) room(out + "/heart-room.png");
        else if (mode.equals("below")) below(out + "/heart-below.png", a.length > 2 ? Float.parseFloat(a[2]) : 300);
        else if (mode.equals("debug")) debug(out + "/heart-debug.png", a.length > 2 ? a[2] : "grab");
        else {
            // a third argument renders just that one (chamber, ledge or root)
            String only = a.length > 2 ? a[2] : "";
            if (only.isEmpty() || only.equals("chamber")) chamber(out + "/heart-chamber.png");
            if (only.isEmpty() || only.equals("ledge")) ledge(out + "/heart-ledge.png");
            if (only.isEmpty() || only.equals("root")) root(out + "/heart-root.png");
        }
    }

    // ---- the chamber's blocks ----------------------------------------------------------------------------------

    /** The room's moving parts for the next {@link #load} (P1A, P2A): plate heights, the pupil's pit, the rams. */
    static int[] plates = new int[com.jams.relicforge.core.archivist.inside.HeartArena.PLATES], rams = new int[6];
    static int pupil;

    static void load(int[] ch, boolean caged) {
        charges = ch;
        int r = Bands.HEART_R + 4;
        x0 = Bands.HEART_X - r; nx = 2 * r + 1;
        z0 = Bands.HEART_Z - r; nz = 2 * r + 1;
        y0 = F - 7; ny = Bands.HEART_HIGH + 10;
        fill = new Fill[nx * ny * nz];
        tag = new byte[nx * ny * nz];
        HeartPlan.View hv = new HeartPlan.View() {
            public int ledge(int i) { return ch[i]; }
            public boolean caged() { return caged; }
            public int plate(int p) { return plates[p]; }
            public int pupil() { return pupil; }
            public int ram(int i) { return rams[i]; }
        };
        InsidePlan.View v = new InsidePlan.View() {
            public boolean clean(int d) { return false; }
            public boolean doorOpen(int d) { return false; }
            public int battery(int d, int i) { return 0; }
            public boolean spawnerClean(int d, int i) { return false; }
            public boolean eyeOpen(int d) { return false; }
            public int well(int d, int i) { return 2; }
            public boolean padLit(int d) { return false; }
            public HeartPlan.View heart() { return hv; }
        };
        InsidePlan.fill(x0, z0, nx, nz, y0, y0 + ny, v, (x, y, z, f, t) -> {
            int i = idx(x - x0, y - y0, z - z0);
            if (i < 0 || f == Fill.BARRIER || f == Fill.HOLLOW) return;
            fill[i] = f;
            tag[i] = (byte) t;
        });
        // the lights the blocks give: only those that face the hall
        blockLights.clear();
        for (int x = 0; x < nx; x++) for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) {
            int i = idx(x, y, z);
            Fill f = fill[i];
            if (f == null) continue;
            float[] g = glow(f, tag[i]);
            if (g == null || g[3] <= 0) continue;
            if (!open(x + 1, y, z) && !open(x - 1, y, z) && !open(x, y + 1, z) && !open(x, y - 1, z) && !open(x, y, z + 1) && !open(x, y, z - 1)) continue;
            blockLights.add(new float[] {x + x0 + 0.5f, y + y0 + 0.5f, z + z0 + 0.5f, g[0], g[1], g[2], g[3], 22, 26});
        }
    }

    static boolean open(int x, int y, int z) {
        int i = idx(x, y, z);
        return i >= 0 && fill[i] == null;
    }

    static int idx(int x, int y, int z) {
        if (x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz) return -1;
        return (x * ny + y) * nz + z;
    }

    /** The scene's own lights: the pupil glowing up from under the floor, the Heart blue-white where it hangs. */
    static void sceneLights(double heartX, double heartY, double heartZ, float heartK) {
        lights.clear();
        lights.addAll(blockLights);
        // the pupil: a disc of lens in the floor, glowing up
        for (int k = 0; k < 7; k++) {
            double a = k * Math.PI / 3, r = k == 0 ? 0 : 8;
            lights.add(new float[] {(float) (CX + Math.cos(a) * r), F + 2.5f, (float) (CZ + Math.sin(a) * r), 1.0f, 0.86f, 0.62f, 0.5f, 120, 110});
        }
        beam(CX, F + 1.2, CZ, CX, F + 1.2, CZ, 15, 1.0f, 0.85f, 0.6f, 0.12f);
        if (heartK > 0) lights.add(new float[] {(float) heartX, (float) heartY, (float) heartZ, 0.62f, 0.8f, 1.0f, heartK, 600, 190});
    }

    static void light(double x, double y, double z, float r, float g, float b, float k, float falloff, float range) {
        lights.add(new float[] {(float) x, (float) y, (float) z, r, g, b, k, falloff, range});
    }

    static void beam(double ax, double ay, double az, double bx, double by, double bz, double radius, float r, float g, float b, float k) {
        beams.add(new double[] {ax, ay, az, bx, by, bz, radius, r, g, b, k});
    }

    static double[] polar(double r, double deg) {
        double a = Math.toRadians(deg);
        return new double[] {CX + Math.cos(a) * r, CZ + Math.sin(a) * r};
    }

    static double ribDeg(int i) {
        return Math.toDegrees(HeartPlan.ribAngle(i));
    }

    // ---- drawing the models into the scene -----------------------------------------------------------------------

    static CellMesh begin() {
        MESH.clear();
        return MESH;
    }

    /** The mesh as built, placed at (x, y, z) and turned {@code yaw} (its +z toward +x), lit by the scene's lights. */
    static void add(double x, double y, double z, double yaw) {
        CellMesh m = MESH;
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        for (int layer = 0; layer < CellMesh.LAYERS; layer++) {
            float[] d = m.data(layer);
            int n = m.vertices(layer);
            for (int q = 0; q + 3 < n; q += 4) {
                float[] quad = new float[29];
                for (int v = 0; v < 4; v++) {
                    int o = (q + v) * CellMesh.STRIDE;
                    float lx = d[o], ly = d[o + 1], lz = d[o + 2];
                    float wx = (float) (x + lx * c + lz * s), wy = (float) (y + ly), wz = (float) (z - lx * s + lz * c);
                    float nx = d[o + 3] * c + d[o + 5] * s, ny = d[o + 4], nz = -d[o + 3] * s + d[o + 5] * c;
                    float r = lin(d[o + 6]), g = lin(d[o + 7]), b = lin(d[o + 8]);
                    if (layer == CellMesh.GLOW) {
                        r *= 2.2f; g *= 2.2f; b *= 2.2f;
                    } else {
                        float[] l = lightAt(wx + nx * 0.05, wy + ny * 0.05, wz + nz * 0.05, nx, ny, nz);
                        // a touch of the shape's own shading, as the game's entity lighting gives it
                        float shade = 0.75f + 0.25f * Math.max(0, ny) + 0.1f * nx;
                        r *= l[0] * shade; g *= l[1] * shade; b *= l[2] * shade;
                    }
                    int p = v * 7;
                    quad[p] = wx; quad[p + 1] = wy; quad[p + 2] = wz;
                    quad[p + 3] = r; quad[p + 4] = g; quad[p + 5] = b; quad[p + 6] = d[o + 9];
                }
                quad[28] = layer == CellMesh.MEMBRANE ? 1 : 0;
                quads.add(quad);
            }
        }
    }

    static float lin(float v) {
        return (float) Math.pow(Math.max(0, v), 2.2);
    }

    /** A blocky player: legs, body, arms, head, in the game's pixels; poses: 0 standing, 1 running, 2 pouring, 3 striking overhead, 4 held (kicking), 5 slashing forward. */
    static void person(int shirt, int pose, float t) {
        CellMesh m = begin();
        float px = 0.9375f / 16;
        int skin = 0xC69C78, legs = 0x2E3550, hair = 0x3A2A1E;
        float leg = pose == 1 ? 0.6f : pose == 4 ? 0.5f * (float) Math.sin(t) : 0;
        for (int s = -1; s <= 1; s += 2) {
            float sw = pose == 4 ? s * leg + 0.2f : s * leg;
            m.frame(s * 2 * px, 12 * px, 0, 0, sw, 0);
            m.paint(legs).box(CellMesh.TISSUE, 0, -6 * px, 0, 2 * px, 6 * px, 2 * px);
            m.paint(0x3A3A3A).box(CellMesh.TISSUE, 0, -11 * px, 0.3f * px, 2.1f * px, 1 * px, 2.3f * px);
        }
        m.frame(0, 0, 0, 0, pose == 1 ? 0.15f : 0, 0);
        m.paint(shirt).box(CellMesh.TISSUE, 0, 18 * px, 0, 4 * px, 6 * px, 2 * px);
        m.frame(0, 24 * px, 0, 0, pose == 2 ? 0.25f : pose == 3 ? -0.2f : 0, 0);
        m.paint(skin).box(CellMesh.TISSUE, 0, 4 * px, 0, 4 * px, 4 * px, 4 * px);
        m.paint(hair).box(CellMesh.TISSUE, 0, 7.5f * px, -0.5f * px, 4.2f * px, 0.8f * px, 3.8f * px);
        m.paint(0x2A2A2A);
        m.face(CellMesh.TISSUE, 4, -0.6f, -0.05f, -0.25f, 0.2f, 0.006f);
        m.face(CellMesh.TISSUE, 4, 0.25f, -0.05f, 0.6f, 0.2f, 0.006f);
        for (int s = -1; s <= 1; s += 2) {
            float pitch, roll = s * 0.08f;
            if (pose == 1) pitch = -s * 0.7f;
            else if (pose == 2) pitch = -1.35f;
            else if (pose == 3) pitch = s > 0 ? -2.9f : -0.4f;
            else if (pose == 4) { pitch = -2.2f - 0.5f * (float) Math.sin(t + s); roll = s * 0.5f; }
            else if (pose == 5) pitch = s > 0 ? -1.6f : -0.3f;
            else pitch = 0;
            m.frame(s * 6 * px, 22 * px, 0, pose == 2 ? -s * 0.25f : 0, pitch, roll);
            m.paint(shirt).box(CellMesh.TISSUE, 0, -1 * px, 0, 2.1f * px, 2.2f * px, 2.1f * px);
            m.paint(skin).box(CellMesh.TISSUE, 0, -6 * px, 0, 2 * px, 4 * px, 2 * px);
            if (s > 0 && (pose == 3 || pose == 5)) {
                // a sword in the hand, pointing on from it
                float hy = -9 * px;
                m.paint(0x6B5A44).box(CellMesh.TISSUE, 0, hy, 0, 0.7f * px, 0.7f * px, 2.2f * px);
                m.paint(0x3A3A40).box(CellMesh.TISSUE, 0, hy, 2.4f * px, 3.2f * px, 0.9f * px, 0.7f * px);
                m.paint(0xDDE6EE).box(CellMesh.TISSUE, 0, hy, 10 * px, 0.5f * px, 1.6f * px, 7 * px);
            }
        }
        m.identity();
    }

    // ---- the four images ---------------------------------------------------------------------------------------

    /** The six tendrils' roots: round the cage's foot. */
    static double[] tendrilBase(int i) {
        double a = Math.toRadians(ribDeg(i) + 30);
        return new double[] {CX + Math.cos(a) * 3.2, F + HeartPlan.CAGE_LO - 1, CZ + Math.sin(a) * 3.2};
    }

    /** A tendril from its root to a tip (world), relative to the chamber's middle. */
    static void tendril(int i, double tx, double ty, double tz, float t, float slam, float bloom) {
        double[] b = tendrilBase(i);
        float[] base = {(float) (b[0] - CX), (float) (b[1] - F), (float) (b[2] - CZ)};
        float[] tip = {(float) (tx - CX), (float) (ty - F), (float) (tz - CZ)};
        HeartModels.tendril(begin(), t, base, tip, slam, bloom, 11 + i * 7);
        add(CX, F, CZ, 0);
        if (bloom > 0.05f) {
            // the bloom's light, where it lies
            float[] j = MESH.joints;
            int at = Math.round(21 * HeartModels.BLOOM_AT) * 3;
            double bx = CX + j[at], by = F + j[at + 1], bz = CZ + j[at + 2];
            lastBloom = new double[] {bx, by, bz};
            light(bx, by + 1, bz, 0.35f, 0.65f, 1.0f, 3.5f * bloom, 60, 30);
            beam(bx, by + 1, bz, bx, by + 1, bz, 2.6, 0.3f, 0.6f, 1.0f, 0.5f * bloom);
        }
    }

    static double[] lastBloom = {CX, F, CZ};

    /** The Heart in its cage, its eye toward {@code facing} (degrees round the chamber, where the camera is). */
    static void caged(float t, float beat, double facing) {
        double hy = F + HeartPlan.HANG, a = Math.toRadians(facing);
        HeartModels.heart(begin(), t, beat, 3);
        add(CX, hy - HeartModels.HEART_MID, CZ, Math.atan2(Math.cos(a), Math.sin(a)));
        beam(CX, hy, CZ, CX, hy, CZ, 7, 0.55f, 0.75f, 1.0f, 0.55f);
    }

    static void clear() {
        quads.clear();
        beams.clear();
    }

    static void chamber(String out) throws Exception {
        load(new int[] {1, 3, 0, 2, 0, 1}, true);
        clear();
        double hy = F + HeartPlan.HANG;
        sceneLights(CX, hy, CZ, 16);
        float t = 300;
        double camDeg = -8, camR = 52;
        double[] cp = polar(camR, camDeg);
        // three tendrils: one slammed down near the camera, its bloom open; one sweeping; one rearing
        double[] s1 = polar(44, -12), s2 = polar(27, 62), s3 = polar(30, 18);
        tendril(0, s2[0], STAND + 3, s2[1], t + 40, 0, 0);
        tendril(4, s3[0], F + 15, s3[1], t + 80, 0, 0);
        caged(t, 0.8f, -8);
        // players: one striking the bloom, one running in, one on the ledge pouring
        tendril(5, s1[0], STAND, s1[1], t, 1, 1);
        double[] bl = lastBloom;
        double[] p2 = polar(44, -4);
        person(0x3A8F5A, 3, t);
        add(bl[0] + 2.2, STAND, bl[2] + 1.0, Math.atan2(-2.2, -1.0));
        person(0x3A5A8F, 5, t);
        add(bl[0] - 1.5, STAND, bl[2] + 2.4, Math.atan2(1.5, -2.4));
        person(0x8F3A3A, 1, t);
        add(p2[0], STAND, p2[1], Math.atan2(CX - p2[0], CZ - p2[1]) - 0.5);
        pourer(1, t);
        lance(1, false);
        // look in at the root over the far side, up toward the cage
        float[] cam = lookAt(cp[0], STAND + 1.62, cp[1], CX - 14, F + 27, CZ + 8, 96);
        BufferedImage img = render(cam, 1280, 720);
        Graphics2D g = img.createGraphics();
        tag(g, cam, 1280, 720, "the Heart in its cage (blue-white)", CX, hy + 6, CZ);
        tag(g, cam, 1280, 720, "the root down from the crown", CX, F + 60, CZ);
        tag(g, cam, 1280, 720, "slammed: its bloom open (weak point)", bl[0], STAND + 3.5, bl[2]);
        tag(g, cam, 1280, 720, "sweeping", s2[0], STAND + 6, s2[1]);
        tag(g, cam, 1280, 720, "rearing", s3[0], F + 19, s3[1]);
        double[] l1 = polar(Bands.HEART_R - 5, ribDeg(1));
        tag(g, cam, 1280, 720, "rib 2's battery ledge, lance lit", l1[0], HeartPlan.LEDGE_STAND + 5, l1[1]);
        tag(g, cam, 1280, 720, "the pupil, glowing up", CX, F + 3, CZ);
        label(g, "the Heart's chamber (120 across, 72 high) from its floor near the wall: the iris underfoot, ribs and ledges up the wall, the root, the caged Heart, three of its tendrils", 1280);
        // an inset: the caged Heart from close by
        clear();
        sceneLights(CX, hy, CZ, 16);
        caged(t, 0.8f, -8);
        tendril(5, s1[0], STAND, s1[1], t, 1, 1);
        tendril(0, s2[0], STAND + 3, s2[1], t + 40, 0, 0);
        double[] ip = polar(14, -14);
        float[] icam = lookAt(ip[0], hy + 1.5, ip[1], CX, hy, CZ, 46);
        BufferedImage in = render(icam, 440, 300);
        Graphics2D ig = in.createGraphics();
        label(ig, "inset: the Heart in its cage, close (cage 10 across)", 440);
        ig.dispose();
        g.drawImage(in, 1280 - 440 - 10, 34, null);
        g.setColor(new Color(0xEBE1CD));
        g.setStroke(new BasicStroke(2));
        g.drawRect(1280 - 440 - 10, 34, 440, 300);
        g.dispose();
        ImageIO.write(img, "png", new File(out));
        System.out.println(out);
    }

    /** Someone on ledge i pouring Font into its battery: the Font a beam from their hands into the battery's core. */
    static double[] pourer(int i, float t) {
        double deg = ribDeg(i), r = Bands.HEART_R - HeartPlan.CELL_IN - 0.3;
        // stood off to one side of the battery along the wall, facing it
        double off = Math.toDegrees(3.7 / r);
        double[] p = polar(r, deg - off), c = HeartPlan.cell(i);
        person(0x8F7A3A, 2, t);
        add(p[0], HeartPlan.LEDGE_STAND, p[1], Math.atan2(c[0] - p[0], c[1] - p[1]));
        double hx = p[0] + (c[0] - p[0]) * 0.18, hz = p[1] + (c[1] - p[1]) * 0.18;
        beam(hx, HeartPlan.LEDGE_STAND + 1.3, hz, c[0], HeartPlan.LEDGE_STAND + 1.8, c[1], 0.35, 0.45f, 0.8f, 1.0f, 3.0f);
        light(c[0], HeartPlan.LEDGE_STAND + 2, c[1], 0.8f, 0.95f, 1.0f, 3f, 30, 22);
        return p;
    }

    /** Ledge i's lance, lit: a glow at its lip, aimed at the Heart. */
    static double[] lance(int i, boolean firing) {
        double[] l = polar(Bands.HEART_R - HeartPlan.LEDGE_DEEP + 0.5, ribDeg(i));
        double ly = HeartPlan.LEDGE_STAND + 0.5;
        beam(l[0], ly, l[1], l[0], ly, l[1], 1.6, 0.75f, 0.92f, 1.0f, 0.9f);
        light(l[0], ly + 1, l[1], 0.75f, 0.92f, 1.0f, 2.5f, 30, 22);
        if (firing) {
            double hy = F + HeartPlan.HANG;
            beam(l[0], ly, l[1], CX, hy, CZ, 0.9, 0.8f, 0.95f, 1.0f, 1.4f);
        }
        return new double[] {l[0], ly, l[1]};
    }

    static void ledge(String out) throws Exception {
        load(new int[] {0, 3, 0, 1, 0, 0}, true);
        clear();
        double hy = F + HeartPlan.HANG;
        sceneLights(CX, hy, CZ, 16);
        float t = 520;
        int i = 1;
        double deg = ribDeg(i);
        double[] p = pourer(i, t);
        double[] lp = lance(i, false);
        // a tendril rearing over the ledge, its blade drawn back over them
        double[] tp = polar(Bands.HEART_R - 8, deg - 2);
        tendril(i, tp[0], HeartPlan.LEDGE_STAND + 6, tp[1], t, 0, 0);
        double[] sp = polar(36, deg - 14);
        tendril(i + 1, sp[0], STAND, sp[1], t + 30, 1, 0.3f);
        caged(t, 0.4f, ribDeg(1) - 24);
        // a second player below on the floor, at the stair's foot
        double[] fp = polar(Bands.HEART_R - 3, deg + Math.toDegrees((HeartPlan.LEDGE_HALF + HeartPlan.STAIR + 2.0) / (Bands.HEART_R - 3)));
        person(0x3A8F5A, 1, t);
        add(fp[0], STAND, fp[1], Math.atan2(CX - fp[0], CZ - fp[1]));
        // from out in the hall, a little to one side and up, looking back at the ledge, the tendril over it
        double[] cp = polar(Bands.HEART_R - 34, deg - 32);
        double[] look = polar(Bands.HEART_R - 12, deg - 3);
        float[] cam = lookAt(cp[0], HeartPlan.LEDGE_STAND + 8, cp[1], look[0], HeartPlan.LEDGE_STAND + 6, look[1], 74);
        BufferedImage img = render(cam, 1280, 720);
        Graphics2D g = img.createGraphics();
        double[] c = HeartPlan.cell(i);
        tag(g, cam, 1280, 720, "battery (charged: 3 of 3)", c[0], HeartPlan.LEDGE_STAND + 5.2, c[1]);
        tag(g, cam, 1280, 720, "the Font lance at the lip, lit", lp[0], lp[1] - 1.8, lp[2]);
        tag(g, cam, 1280, 720, "a tendril rearing over the ledge", tp[0], HeartPlan.LEDGE_STAND + 10, tp[1]);
        tag(g, cam, 1280, 720, "at the stair's foot", fp[0], STAND - 0.6, fp[1]);
        label(g, "a battery ledge (7 up, 7 deep, 9 wide): someone pours Font into its battery to charge the lance at its lip while a tendril rears over them", 1280);
        // an inset: close on the ledge's top, the Font pouring in
        double[] ip = polar(Bands.HEART_R - 15, deg - 15);
        double[] il = polar(Bands.HEART_R - 4.5, deg - 2);
        float[] icam = lookAt(ip[0], HeartPlan.LEDGE_STAND + 4.5, ip[1], il[0], HeartPlan.LEDGE_STAND + 1.6, il[1], 58);
        BufferedImage in = render(icam, 480, 300);
        Graphics2D ig = in.createGraphics();
        label(ig, "inset: on the ledge, the Font beam into the battery", 480);
        ig.dispose();
        g.drawImage(in, 10, 34, null);
        g.setColor(new Color(0xEBE1CD));
        g.setStroke(new BasicStroke(2));
        g.drawRect(10, 34, 480, 300);
        g.dispose();
        ImageIO.write(img, "png", new File(out));
        System.out.println(out);
    }

    static void root(String out) throws Exception {
        load(new int[] {3, 1, 0, 2, 0, 3}, true);
        clear();
        double hy = F + HeartPlan.HANG;
        sceneLights(CX, hy, CZ, 18);
        float t = 777;
        // six tendrils: two slammed with their blooms open, two sweeping low, two rearing
        double[][] tips = new double[6][], blooms = new double[2][];
        float[][] st = {{1, 1}, {0, 0}, {0, 0}, {1, 0.7f}, {0, 0}, {0, 0}};
        double[] tr = {32, 24, 20, 35, 27, 18}, ty = {STAND, STAND + 2, F + 14, STAND, STAND + 3, F + 12};
        for (int i = 0; i < 6; i++) {
            double[] q = polar(tr[i], ribDeg(i) + 18 + i * 6);
            tips[i] = new double[] {q[0], ty[i], q[1]};
            tendril(i, q[0], ty[i], q[1], t + i * 23, st[i][0], st[i][1]);
            if (i == 0) blooms[0] = lastBloom;
            if (i == 3) blooms[1] = lastBloom;
        }
        caged(t, 0.6f, 215);
        lance(0, false);
        lance(5, false);
        pourer(3, t);
        // players about the floor: at the blooms, running between, on the stairs
        for (int k = 0; k < 2; k++) {
            double[] q = blooms[k];
            person(k == 0 ? 0x3A8F5A : 0x8F3A3A, 3, t);
            add(q[0] + 2, STAND, q[2] + 1, Math.atan2(-2, -1));
            person(0x3A5A8F, 5, t);
            add(q[0] - 1.5, STAND, q[2] - 2, Math.atan2(1.5, 2));
        }
        double[] r1 = polar(40, 250), r2 = polar(46, 300);
        person(0x3A5A8F, 1, t);
        add(r1[0], STAND, r1[1], 0.4);
        person(0x8F7A3A, 1, t);
        add(r2[0], STAND, r2[1], 2.0);
        double[] cp = polar(52, 215);
        float[] cam = lookAt(cp[0], F + 50, cp[1], polar(12, 35)[0], F + 10, polar(12, 35)[1], 98);
        BufferedImage img = render(cam, 1280, 720);
        Graphics2D g = img.createGraphics();
        tag(g, cam, 1280, 720, "the Heart, caged (out of reach)", CX, hy + 8, CZ);
        tag(g, cam, 1280, 720, "bloom open: players hit it to sever", blooms[0][0], STAND + 5, blooms[0][2]);
        tag(g, cam, 1280, 720, "bloom opening", blooms[1][0], STAND + 5, blooms[1][2]);
        for (int i : new int[] {0, 3, 5}) {
            double[] c = HeartPlan.cell(i);
            tag(g, cam, 1280, 720, "ledge " + (i + 1) + (charges[i] >= 3 ? ": lance lit" : ": charging"), c[0], HeartPlan.LEDGE_STAND + 6, c[1]);
        }
        tag(g, cam, 1280, 720, "the pupil", CX, F + 2, CZ);
        label(g, "Form 1, the Root, from high over the chamber: six tendrils slam and sweep the iris; two lie slammed with their blooms open; ledges charge their lances", 1280);
        g.dispose();
        ImageIO.write(img, "png", new File(out));
        System.out.println(out);
    }

    static void fallen(String out) throws Exception {
        load(new int[] {3, 3, 3, 3, 3, 3}, false);
        int W = 1280;
        BufferedImage sheet = new BufferedImage(W, 720 + 420 + 420, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        float t = 410;
        // ---- 1: mid-charge across the iris at a player, seen side on
        clear();
        sceneLights(CX, F + HeartPlan.HANG, CZ, 0);
        double[] fp = polar(30, 140), pp = polar(36, 162);
        double yaw = Math.atan2(pp[0] - fp[0], pp[1] - fp[1]);
        HeartModels.fallen(begin(), t, 13.3f, 1, 0, 0.1f, 0.2f, 5);
        add(fp[0], STAND, fp[1], yaw);
        person(0x8F3A3A, 1, t);
        add(pp[0], STAND, pp[1], yaw + 0.6);
        double mx = fp[0] * 0.55 + pp[0] * 0.45, mz = fp[1] * 0.55 + pp[1] * 0.45;
        double ux = Math.sin(yaw), uz = Math.cos(yaw);
        // off to one side and ahead of it, so it comes at the camera three-quarters on, its target across the frame
        double camX = mx + uz * 17 + ux * 7, camZ = mz - ux * 17 + uz * 7;
        float[] cam = lookAt(camX, STAND + 2.8, camZ, mx + ux * 0.5, STAND + 2.4, mz + uz * 0.5, 60);
        BufferedImage img = render(cam, W, 720);
        Graphics2D ig = img.createGraphics();
        tag(ig, cam, W, 720, "the Fallen, charging (5.5 tall)", fp[0], STAND + 6.6, fp[1]);
        tag(ig, cam, W, 720, "its target", pp[0], STAND - 0.6, pp[1]);
        label(ig, "Form 2, the Fallen: the Heart dropped onto the iris and stood up on its root, charging a player across the gold plate rings", W);
        ig.dispose();
        g.drawImage(img, 0, 0, null);

        // ---- 2: it grabs one, a friend strikes its open eye
        clear();
        sceneLights(CX, F + HeartPlan.HANG, CZ, 0);
        double[] gp = polar(40, 100);
        double gy = Math.atan2(CX - gp[0], CZ - gp[1]);
        HeartModels.fallen(begin(), t + 20, 2, 0, 1, 1, 0.35f, 5);
        add(gp[0], STAND, gp[1], gy);
        double c = Math.cos(gy), s = Math.sin(gy);
        double hx = gp[0] + HeartModels.GRIP_X * c + HeartModels.GRIP_Z * s, hz = gp[1] - HeartModels.GRIP_X * s + HeartModels.GRIP_Z * c;
        person(0x8F3A3A, 4, t);
        add(hx, STAND + HeartModels.GRIP_Y - 1.0, hz, gy + Math.PI);
        double ex = gp[0] + 3.0 * s - 0.6 * c, ez = gp[1] + 3.0 * c + 0.6 * s;
        person(0x3A8F5A, 5, t);
        add(ex, STAND, ez, gy + Math.PI + 0.25);
        double eyeX = gp[0] + 1.2 * s, eyeZ = gp[1] + 1.2 * c;
        light(eyeX + s, STAND + 3.6, eyeZ + c, 0.55f, 0.75f, 1.0f, 2.5f, 20, 16);
        beam(eyeX + 0.4 * s, STAND + 3.6, eyeZ + 0.4 * c, eyeX + 0.4 * s, STAND + 3.6, eyeZ + 0.4 * c, 0.9, 0.6f, 0.85f, 1.0f, 0.6f);
        double[] gc = {gp[0] + 7.5 * s - 3.8 * c, gp[1] + 7.5 * c + 3.8 * s};
        cam = lookAt(gc[0], STAND + 2.4, gc[1], gp[0] + 0.8 * s, STAND + 2.7, gp[1] + 0.8 * c, 62);
        img = render(cam, W / 2, 420);
        ig = img.createGraphics();
        label(ig, "grab: it lifts one in its huge hand; a friend hits its open eye", W / 2);
        tag(ig, cam, W / 2, 420, "held (mash to break free)", hx, STAND + HeartModels.GRIP_Y + 1.4, hz);
        tag(ig, cam, W / 2, 420, "eye open: the weak point", eyeX, STAND + 1.2, eyeZ);
        ig.dispose();
        g.drawImage(img, 0, 720, null);

        // ---- 3: charged into the wall: stunned, its eye open, plate shed
        clear();
        sceneLights(CX, F + HeartPlan.HANG, CZ, 0);
        double wdeg = 0;
        double[] wp = polar(Bands.HEART_R - 4.2, wdeg);
        double wy = Math.atan2(CX - wp[0], CZ - wp[1]);
        HeartModels.fallen(begin(), t + 50, 0, 0.3f, 0, 1, 0.6f, 5);
        add(wp[0], STAND, wp[1], wy + 0.35);
        double[] wc = polar(Bands.HEART_R - 14, wdeg + 2.5);
        double[] p3 = polar(Bands.HEART_R - 8.5, wdeg - 1.2);
        person(0x3A5A8F, 3, t);
        add(p3[0], STAND, p3[1], Math.atan2(wp[0] - p3[0], wp[1] - p3[1]));
        cam = lookAt(wc[0], STAND + 3.2, wc[1], wp[0], STAND + 2.6, wp[1], 60);
        light(wp[0] - 3, STAND + 4, wp[1], 0.55f, 0.75f, 1.0f, 2.5f, 20, 16);
        light(wc[0], STAND + 6, wc[1], 1.0f, 0.9f, 0.75f, 1.5f, 60, 30);
        img = render(cam, W / 2, 420);
        ig = img.createGraphics();
        label(ig, "stunned: it charged into the wall; eye open, plate shed", W / 2);
        ig.dispose();
        g.drawImage(img, W / 2, 720, null);

        // ---- 4: the four models side by side, a person for scale
        clear();
        sceneLights(CX, F + HeartPlan.HANG, CZ, 0);
        double[] base = polar(20, 270);
        double bx = base[0], bz = base[1];
        // in a row along x, facing the camera (-z side)
        AMBIENT = 0.07f;
        light(bx + 4, STAND + 10, bz + 16, 1.0f, 0.95f, 0.85f, 2.0f, 200, 60);
        light(bx - 14, STAND + 6, bz + 8, 0.6f, 0.8f, 1.0f, 1.2f, 120, 40);
        HeartModels.heart(begin(), t, 0.7f, 3);
        add(bx - 11, STAND + 0.2, bz, -0.5);
        float[] tb = {-1.5f, 8.5f, 1.2f}, tt = {2.8f, 0, -1.5f};
        HeartModels.tendril(begin(), t, tb, tt, 1, 1, 9);
        add(bx - 5.5, STAND, bz, 0.3);
        person(0x8F3A3A, 0, t);
        add(bx - 1.2, STAND, bz + 1, 0);
        HeartModels.fallen(begin(), t, 0, 0, 0, 0.3f, 0, 5);
        add(bx + 2.8, STAND, bz, 0.35);
        HeartModels.lastStand(begin(), t, 1, 5);
        add(bx + 11, STAND, bz - 1, -0.6);
        cam = lookAt(bx + 2.75, STAND + 6, bz + 34, bx + 2.75, STAND + 4.6, bz, 54);
        img = render(cam, W, 420);
        AMBIENT = 0.035f;
        ig = img.createGraphics();
        tag(ig, cam, W, 420, "heart (Form 1)", bx - 11, STAND - 0.8, bz);
        tag(ig, cam, W, 420, "tendril (short, bloom open)", bx - 5.5, STAND - 0.8, bz);
        tag(ig, cam, W, 420, "player", bx - 1.2, STAND - 0.8, bz + 1);
        tag(ig, cam, W, 420, "the Fallen (Form 2)", bx + 2.6, STAND - 0.8, bz);
        tag(ig, cam, W, 420, "last stand (Form 3)", bx + 11, STAND - 0.8, bz - 1);
        label(ig, "the four models from the game's own meshes (HeartModels), all boxes, a player for scale", W);
        ig.dispose();
        g.drawImage(img, 0, 720 + 420, null);
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
        System.out.println(out);
    }

    /** One model from four sides, well lit, for working on it: debug grab|charge|fallen|heart|tendril|last. */
    static void debug(String out, String what) throws Exception {
        load(new int[] {0, 0, 0, 0, 0, 0}, false);
        BufferedImage sheet = new BufferedImage(1280, 800, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        double[] b = polar(30, 270);
        for (int k = 0; k < 4; k++) {
            clear();
            sceneLights(CX, F + HeartPlan.HANG, CZ, 0);
            AMBIENT = 0.2f;
            float t = 410;
            switch (what) {
                case "grab" -> HeartModels.fallen(begin(), t, 2, 0, 1, 1, 0, 5);
                case "charge" -> HeartModels.fallen(begin(), t, 13.3f, 1, 0, 0, 0, 5);
                case "fallen" -> HeartModels.fallen(begin(), t, 0, 0, 0, 0.3f, 0, 5);
                case "heart" -> HeartModels.heart(begin(), t, 0.5f, 3);
                case "tendril" -> HeartModels.tendril(begin(), t, new float[] {-1.5f, 8.5f, 1.2f}, new float[] {2.8f, 0, -1.5f}, 1, 1, 9);
                default -> HeartModels.lastStand(begin(), t, 1, 5);
            }
            add(b[0], STAND, b[1], 0);
            if (what.equals("grab")) {
                person(0x8F3A3A, 4, t);
                add(b[0] + HeartModels.GRIP_X, STAND + HeartModels.GRIP_Y - 1.0, b[1] + HeartModels.GRIP_Z, Math.PI);
            }
            double a = Math.toRadians(20 + k * 90), r = what.equals("last") || what.equals("tendril") ? 16 : 11;
            float[] cam = lookAt(b[0] + Math.sin(a) * r, STAND + 4, b[1] + Math.cos(a) * r, b[0], STAND + 2.8, b[1], 55);
            g.drawImage(render(cam, 640, 400), (k % 2) * 640, (k / 2) * 400, null);
        }
        AMBIENT = 0.035f;
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
        System.out.println(out);
    }

    // ---- the room at work (Region 7, P1A P2A) ---------------------------------------------------------------------

    /** Under the caged Heart looking straight up, as a player sees the Root's six tendrils reaching out to the walls (where they start in game). */
    static void below(String out, float t) throws Exception {
        java.util.Arrays.fill(plates, 0);
        java.util.Arrays.fill(rams, 0);
        pupil = 0;
        load(new int[] {3, 1, 0, 2, 0, 3}, true);
        clear();
        sceneLights(CX, F + HeartPlan.HANG, CZ, 18);
        double[] tr = {52, 40, 30, 55, 46, 24}, ty = {STAND, STAND + 2, F + 14, STAND, STAND + 6, F + 18};
        float[][] st = {{1, 0}, {0, 0}, {0, 0}, {0.7f, 0}, {0, 0}, {0, 0}};
        for (int i = 0; i < 6; i++) {
            double a = Math.toDegrees(HeartPlan.ribAngle(i)) + 14;
            double[] q = polar(tr[i], a);
            double ra = HeartPlan.ribAngle(i);
            float[] base = {(float) (Math.cos(ra) * HeartPlan.CAGE_R), HeartPlan.CAGE_LO, (float) (Math.sin(ra) * HeartPlan.CAGE_R)};
            float[] tip = {(float) (q[0] - CX), (float) (ty[i] - F), (float) (q[1] - CZ)};
            HeartModels.tendril(begin(), t + i * 23, base, tip, st[i][0], st[i][1], 11 + i * 7);
            add(CX, F, CZ, 0);
        }
        caged(t, 0.6f, 215);
        float[] cam = lookAt(CX + 6, STAND + 1.6, CZ + 9, CX, F + HeartPlan.HANG, CZ, 100);
        BufferedImage img = render(cam, 1280, 720);
        Graphics2D g = img.createGraphics();
        label(g, "under the caged Heart, looking up: its six tendrils from the cage's foot out to the hall", 1280);
        g.dispose();
        javax.imageio.ImageIO.write(img, "png", new java.io.File(out));
        System.out.println(out);
    }

    static void room(String out) throws Exception {
        int W = 1280;
        BufferedImage sheet = new BufferedImage(W, 720 + 420 + 520, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        float t = 410;
        // ---- 1: the floor torn up round the Fallen's slam; its charge stopped dead on a risen plate
        java.util.Arrays.fill(plates, 0);
        java.util.Arrays.fill(rams, 0);
        pupil = 0;
        int[] up = {12 + 1, 12 + 2, 12 + 3, 24 + 2, 24 + 3, 0 + 1, 12 + 7, 24 + 8};
        for (int p : up) plates[p] = 4;
        plates[12 + 4] = -3;
        plates[24 + 4] = -3;
        plates[0 + 4] = 3;
        load(new int[] {3, 1, 0, 2, 0, 0}, false);
        clear();
        sceneLights(CX, F + HeartPlan.HANG, CZ, 0);
        // stunned against plate 12+2 (ring 1, sector 2), coming from the middle
        double sa = Math.toDegrees(com.jams.relicforge.core.archivist.inside.HeartArena.sectorMid(2));
        double[] fp = polar(21.6, sa);
        double fy = Math.atan2(fp[0] - CX, fp[1] - CZ);
        HeartModels.fallen(begin(), t, 0, 0.3f, 0, 1, 0.3f, 5);
        add(fp[0], STAND, fp[1], fy);
        // players: one behind the plate it hit, one on a risen plate, one striking its eye
        double[] p1 = polar(31, sa + 4), p2 = polar(42, sa + 30);
        person(0x8F3A3A, 0, t);
        add(p1[0], STAND, p1[1], Math.atan2(fp[0] - p1[0], fp[1] - p1[1]));
        person(0x3A5A8F, 1, t);
        add(p2[0], STAND + 4, p2[1], Math.atan2(CX - p2[0], CZ - p2[1]));
        double[] p3 = polar(17.5, sa - 3);
        person(0x3A8F5A, 3, t);
        add(p3[0], STAND, p3[1], Math.atan2(fp[0] - p3[0], fp[1] - p3[1]));
        light(fp[0], STAND + 4, fp[1], 0.55f, 0.75f, 1.0f, 2.5f, 20, 16);
        double[] cp = polar(9, sa - 48);
        float[] cam = lookAt(cp[0], STAND + 6.5, cp[1], fp[0], STAND + 2.5, fp[1], 62);
        BufferedImage img = render(cam, W, 720);
        Graphics2D ig = img.createGraphics();
        label(ig, "P1: the iris plates. Risen plates (cover, high ground) and sunk ones (trenches); the Fallen charged into a risen plate and stands stunned, eye open", W);
        tag(ig, cam, W, 720, "stunned on a risen plate", fp[0], STAND + 6.6, fp[1]);
        double[] sk = com.jams.relicforge.core.archivist.inside.HeartArena.middle(12 + 4);
        tag(ig, cam, W, 720, "a sunk plate (trench)", sk[0], F - 1, sk[1]);
        tag(ig, cam, W, 720, "on a risen plate", p2[0], STAND + 6.5, p2[1]);
        ig.dispose();
        g.drawImage(img, 0, 0, null);

        // ---- 2: the pupil open: a stepped pit over the eye's dark, the Fallen fallen in
        java.util.Arrays.fill(plates, 0);
        pupil = com.jams.relicforge.core.archivist.inside.HeartArena.PUPIL_OPEN;
        load(new int[] {0, 0, 0, 0, 0, 0}, false);
        clear();
        sceneLights(CX, F + HeartPlan.HANG, CZ, 0);
        // the open pit lights it from the eye's dark: blight blue, not the lens's gold
        lights.removeIf(l -> l[1] == F + 2.5f);
        light(CX, F - 2, CZ, 0.35f, 0.55f, 1.0f, 3.5f, 60, 40);
        double[] fq = polar(6, 210);
        HeartModels.fallen(begin(), t + 30, 0, 0.3f, 0, 1, 0.6f, 5);
        add(fq[0], F - 5, fq[1], Math.atan2(CX - fq[0], CZ - fq[1]) + 2.4);
        light(fq[0] + 2, F - 1, fq[1], 0.55f, 0.75f, 1.0f, 2.5f, 20, 16);
        double[] q1 = polar(21, 200);
        person(0x8F3A3A, 3, t);
        add(q1[0], STAND, q1[1], Math.atan2(fq[0] - q1[0], fq[1] - q1[1]));
        double[] q2 = polar(16.5, 228);
        person(0x3A5A8F, 1, t);
        add(q2[0], F - 3, q2[1], Math.atan2(q1[0] - q2[0], q1[1] - q2[1]));
        double[] qc = polar(25, 205);
        cam = lookAt(qc[0], STAND + 7, qc[1], fq[0], F - 3, fq[1], 64);
        img = render(cam, W / 2, 420);
        ig = img.createGraphics();
        label(ig, "P1: the pupil open: a stepped pit 6 deep; the Fallen charged into it (long stun, 1.5x)", W / 2);
        ig.dispose();
        g.drawImage(img, 0, 720, null);

        // ---- 3: a ram thrust out on the beat, the Fallen caught in front of it
        pupil = 0;
        java.util.Arrays.fill(rams, 0);
        rams[0] = com.jams.relicforge.core.archivist.inside.HeartArena.THRUST;
        load(new int[] {3, 3, 0, 0, 0, 0}, false);
        clear();
        sceneLights(CX, F + HeartPlan.HANG, CZ, 0);
        double ra = Math.toDegrees(com.jams.relicforge.core.archivist.inside.HeartArena.ramAngle(0));
        double[] rp = polar(Bands.HEART_R - 6 - 2.4, ra);
        HeartModels.fallen(begin(), t + 60, 0, 0.3f, 0, 1, 0.3f, 5);
        add(rp[0], STAND, rp[1], Math.atan2(CX - rp[0], CZ - rp[1]) + 2.6);
        double[] pr = polar(Bands.HEART_R - 15, ra + 4);
        person(0x3A8F5A, 1, t);
        add(pr[0], STAND, pr[1], Math.atan2(CX - pr[0], CZ - pr[1]));
        double[] rc = polar(Bands.HEART_R - 12, ra - 24);
        double[] rf = com.jams.relicforge.core.archivist.inside.HeartArena.ramFace(0, 6);
        light(rf[0], STAND + 3, rf[1], 1.0f, 0.8f, 0.5f, 1.5f, 30, 18);
        cam = lookAt(rc[0], STAND + 4, rc[1], rp[0], STAND + 2.5, rp[1], 64);
        img = render(cam, W / 2, 420);
        ig = img.createGraphics();
        label(ig, "P2: a ram thrust 6 out of the wall on the beat; lure the Fallen in front of it", W / 2);
        tag(ig, cam, W / 2, 420, "ram", rf[0], STAND + 7, rf[1]);
        ig.dispose();
        g.drawImage(img, W / 2, 720, null);

        // ---- 4: the last stand from high up: rams crept in to 24, cover plates up before a burst
        java.util.Arrays.fill(plates, 0);
        for (int p : new int[] {12 + 1, 12 + 5, 12 + 9, 24 + 3, 24 + 7, 24 + 11}) plates[p] = 4;
        java.util.Arrays.fill(rams, com.jams.relicforge.core.archivist.inside.HeartArena.RAM_MAX);
        load(new int[] {3, 2, 1, 3, 0, 2}, false);
        clear();
        sceneLights(CX, F + HeartPlan.HANG, CZ, 0);
        HeartModels.lastStand(begin(), t, 0.4f, 5);
        add(CX, STAND, CZ, 0);
        AMBIENT = 0.09f;
        double[][] ps = {polar(30, 15), polar(40, 75), polar(28, 200)};
        int[] shirts = {0x8F3A3A, 0x3A5A8F, 0x3A8F5A};
        for (int i = 0; i < 3; i++) {
            person(shirts[i], 1, t);
            add(ps[i][0], STAND, ps[i][1], 0);
        }
        cam = lookAt(CX - 30, F + 46, CZ - 30, CX + 4, F, CZ + 4, 74);
        img = render(cam, W, 520);
        ig = img.createGraphics();
        for (int i : new int[] {0, 1, 4}) {
            double[] f4 = com.jams.relicforge.core.archivist.inside.HeartArena.ramFace(i, com.jams.relicforge.core.archivist.inside.HeartArena.RAM_MAX);
            tag(ig, cam, W, 520, "ram, crept in", f4[0], STAND + 7, f4[1]);
        }
        label(ig, "P2 + P1 in the last stand: the rams crept in 24 between the ribs, plates risen round the hall as cover from its burst", W);
        ig.dispose();
        g.drawImage(img, 0, 720 + 420, null);
        AMBIENT = 0.035f;
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
        System.out.println(out);
    }

    // ---- the renderer --------------------------------------------------------------------------------------------

    /** A camera at (x, y, z) looking at (tx, ty, tz): {x, y, z, yaw (deg, 0 = +x), pitch, fov}. */
    static float[] lookAt(double x, double y, double z, double tx, double ty, double tz, double fov) {
        double dx = tx - x, dy = ty - y, dz = tz - z;
        return new float[] {(float) x, (float) y, (float) z, (float) Math.toDegrees(Math.atan2(dz, dx)), (float) Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))), (float) fov};
    }

    static double[][] basis(float[] c) {
        double yaw = Math.toRadians(c[3]), pitch = Math.toRadians(c[4]);
        double[] fw = {Math.cos(pitch) * Math.cos(yaw), Math.sin(pitch), Math.cos(pitch) * Math.sin(yaw)};
        double[] rt = {-Math.sin(yaw), 0, Math.cos(yaw)};
        double[] up = {rt[1] * fw[2] - rt[2] * fw[1], rt[2] * fw[0] - rt[0] * fw[2], rt[0] * fw[1] - rt[1] * fw[0]};
        if (up[1] < 0) up = new double[] {-up[0], -up[1], -up[2]};
        return new double[][] {fw, rt, up};
    }

    static BufferedImage render(float[] c, int W, int H) {
        int w = W * SS, h = H * SS;
        double t = Math.tan(Math.toRadians(c[5]) / 2);
        double[][] bs = basis(c);
        double[] fw = bs[0], rt = bs[1], up = bs[2];
        float[] buf = new float[w * h * 3];
        float[] zb = new float[w * h];
        IntStream.range(0, h).parallel().forEach(py -> {
            for (int px = 0; px < w; px++) {
                double u = ((px + 0.5) / w * 2 - 1) * t, v = -((py + 0.5) / h * 2 - 1) * t * h / w;
                double dx = fw[0] + rt[0] * u + up[0] * v, dy = fw[1] + rt[1] * u + up[1] * v, dz = fw[2] + rt[2] * u + up[2] * v;
                double n = Math.sqrt(dx * dx + dy * dy + dz * dz);
                dx /= n; dy /= n; dz /= n;
                double[] hit = new double[1];
                float[] col = castWorld(c[0], c[1], c[2], dx, dy, dz, hit);
                int k = py * w + px;
                buf[k * 3] = col[0]; buf[k * 3 + 1] = col[1]; buf[k * 3 + 2] = col[2];
                zb[k] = (float) (hit[0] * (dx * fw[0] + dy * fw[1] + dz * fw[2]));
            }
        });
        // the models, depth tested against the blocks; then the see-through ones over them
        double focal = w / (2 * t);
        for (float[] q : quads) if (q[28] == 0) quad(q, c, fw, rt, up, focal, w, h, buf, zb, false);
        for (float[] q : quads) if (q[28] != 0) quad(q, c, fw, rt, up, focal, w, h, buf, zb, true);
        // beams and halos, glowing over whatever is behind them
        if (!beams.isEmpty()) {
            IntStream.range(0, h).parallel().forEach(py -> {
                for (int px = 0; px < w; px++) {
                    double u = ((px + 0.5) / w * 2 - 1) * t, v = -((py + 0.5) / h * 2 - 1) * t * h / w;
                    double dx = fw[0] + rt[0] * u + up[0] * v, dy = fw[1] + rt[1] * u + up[1] * v, dz = fw[2] + rt[2] * u + up[2] * v;
                    double n = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    dx /= n; dy /= n; dz /= n;
                    int k = py * w + px;
                    double far = zb[k] / (dx * fw[0] + dy * fw[1] + dz * fw[2]);
                    for (double[] b : beams) {
                        double g = beamAt(c[0], c[1], c[2], dx, dy, dz, far, b);
                        if (g <= 0) continue;
                        buf[k * 3] += (float) (b[7] * g); buf[k * 3 + 1] += (float) (b[8] * g); buf[k * 3 + 2] += (float) (b[9] * g);
                    }
                }
            });
        }
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            float r = 0, gg = 0, b = 0;
            for (int sy = 0; sy < SS; sy++) for (int sx = 0; sx < SS; sx++) {
                int k = ((y * SS + sy) * w + x * SS + sx) * 3;
                r += buf[k]; gg += buf[k + 1]; b += buf[k + 2];
            }
            int q = SS * SS;
            img.setRGB(x, y, rgb(r / q, gg / q, b / q));
        }
        return img;
    }

    /** How brightly beam b glows along a ray (from o along d, up to far): a soft core round the segment, nearest approach. */
    static double beamAt(double ox, double oy, double oz, double dx, double dy, double dz, double far, double[] b) {
        double ax = b[0], ay = b[1], az = b[2], ux = b[3] - ax, uy = b[4] - ay, uz = b[5] - az;
        double wx = ox - ax, wy = oy - ay, wz = oz - az;
        double aa = ux * ux + uy * uy + uz * uz, bb = ux * dx + uy * dy + uz * dz, cc = 1, dd = ux * wx + uy * wy + uz * wz, ee = dx * wx + dy * wy + dz * wz;
        double sc, tc;
        if (aa < 1e-9) {
            sc = 0;
            tc = -ee;
        } else {
            double den = aa * cc - bb * bb;
            sc = den < 1e-9 ? 0 : (cc * dd - bb * ee) / den;
            sc = Math.max(0, Math.min(1, sc));
            tc = (bb * sc - ee) / cc;
        }
        if (tc < 0 || tc > far) return 0;
        double px = ax + ux * sc - (ox + dx * tc), py = ay + uy * sc - (oy + dy * tc), pz = az + uz * sc - (oz + dz * tc);
        double d2 = (px * px + py * py + pz * pz) / (b[6] * b[6]);
        return b[10] * (Math.exp(-d2 * 4) * 1.6 + Math.exp(-d2) * 0.35);
    }

    static void quad(float[] q, float[] c, double[] fw, double[] rt, double[] up, double focal, int w, int h, float[] buf, float[] zb, boolean blend) {
        float[][] sp = new float[4][];
        for (int v = 0; v < 4; v++) {
            double x = q[v * 7] - c[0], y = q[v * 7 + 1] - c[1], z = q[v * 7 + 2] - c[2];
            double cx = x * rt[0] + y * rt[1] + z * rt[2], cy = x * up[0] + y * up[1] + z * up[2], cz = x * fw[0] + y * fw[1] + z * fw[2];
            if (cz < 0.15) return;
            float fog = fog(Math.sqrt(x * x + y * y + z * z));
            sp[v] = new float[] {(float) (w / 2.0 + focal * cx / cz), (float) (h / 2.0 - focal * cy / cz), (float) cz,
                    q[v * 7 + 3] * (1 - fog) + FOG[0] * fog, q[v * 7 + 4] * (1 - fog) + FOG[1] * fog, q[v * 7 + 5] * (1 - fog) + FOG[2] * fog, q[v * 7 + 6]};
        }
        tri(sp[0], sp[1], sp[2], blend, w, h, buf, zb);
        tri(sp[0], sp[2], sp[3], blend, w, h, buf, zb);
    }

    static void tri(float[] a, float[] b, float[] c, boolean blend, int w, int h, float[] buf, float[] zb) {
        float area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        if (Math.abs(area) < 1e-7f) return;
        int x0 = Math.max(0, (int) Math.floor(Math.min(a[0], Math.min(b[0], c[0])))), x1 = Math.min(w - 1, (int) Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
        int y0 = Math.max(0, (int) Math.floor(Math.min(a[1], Math.min(b[1], c[1])))), y1 = Math.min(h - 1, (int) Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        for (int py = y0; py <= y1; py++) {
            float y = py + 0.5f;
            for (int px = x0; px <= x1; px++) {
                float x = px + 0.5f;
                float wa = ((b[0] - x) * (c[1] - y) - (b[1] - y) * (c[0] - x)) / area;
                float wb = ((c[0] - x) * (a[1] - y) - (c[1] - y) * (a[0] - x)) / area;
                float wc = 1 - wa - wb;
                if (wa < -1e-4f || wb < -1e-4f || wc < -1e-4f) continue;
                float ia = wa / a[2], ib = wb / b[2], ic = wc / c[2], iz = ia + ib + ic;
                float z = 1 / iz;
                int k = py * w + px;
                if (z >= zb[k]) continue;
                ia *= z; ib *= z; ic *= z;
                float r = ia * a[3] + ib * b[3] + ic * c[3], g = ia * a[4] + ib * b[4] + ic * c[4], bl = ia * a[5] + ib * b[5] + ic * c[5];
                int i = k * 3;
                if (blend) {
                    float al = ia * a[6] + ib * b[6] + ic * c[6];
                    buf[i] = buf[i] * (1 - al) + r * al;
                    buf[i + 1] = buf[i + 1] * (1 - al) + g * al;
                    buf[i + 2] = buf[i + 2] * (1 - al) + bl * al;
                } else {
                    zb[k] = z;
                    buf[i] = r; buf[i + 1] = g; buf[i + 2] = bl;
                }
            }
        }
    }

    static int rgb(float r, float g, float b) {
        r = r / (1 + r * 0.25f) * 1.25f; g = g / (1 + g * 0.25f) * 1.25f; b = b / (1 + b * 0.25f) * 1.25f;
        return (cl(r) << 16) | (cl(g) << 8) | cl(b);
    }

    static int cl(float v) {
        return Math.max(0, Math.min(255, (int) (Math.pow(Math.max(0, v), 1 / 2.2) * 255)));
    }

    /** The chamber's dark: a warm haze that the far side fades into. */
    static final float[] FOG = {0.012f, 0.010f, 0.012f};

    static float fog(double dist) {
        return (float) Math.min(0.7, Math.pow(dist / 420, 1.5));
    }

    static float[] castWorld(double ox, double oy, double oz, double dx, double dy, double dz, double[] hitOut) {
        hitOut[0] = 1e9;
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double tx = dx == 0 ? 1e9 : ((dx > 0 ? x + 1 - ox : ox - x) / Math.abs(dx));
        double ty = dy == 0 ? 1e9 : ((dy > 0 ? y + 1 - oy : oy - y) / Math.abs(dy));
        double tz = dz == 0 ? 1e9 : ((dz > 0 ? z + 1 - oz : oz - z) / Math.abs(dz));
        double ddx = Math.abs(1 / dx), ddy = Math.abs(1 / dy), ddz = Math.abs(1 / dz);
        int face = -1;
        double dist = 0;
        for (int step = 0; step < 1400; step++) {
            if (tx < ty && tx < tz) { x += sx; dist = tx; tx += ddx; face = 0; }
            else if (ty < tz) { y += sy; dist = ty; ty += ddy; face = 1; }
            else { z += sz; dist = tz; tz += ddz; face = 2; }
            if (dist > 480) break;
            int i = idx(x - x0, y - y0, z - z0);
            if (i < 0) continue;
            Fill f = fill[i];
            if (f == null) continue;
            double hx = ox + dx * dist, hy = oy + dy * dist, hz = oz + dz * dist;
            double tu, tv;
            int nX = 0, nY = 0, nZ = 0;
            if (face == 0) { tu = hz - Math.floor(hz); tv = 1 - (hy - Math.floor(hy)); nX = -sx; }
            else if (face == 1) { tu = hx - Math.floor(hx); tv = hz - Math.floor(hz); nY = -sy; }
            else { tu = hx - Math.floor(hx); tv = 1 - (hy - Math.floor(hy)); nZ = -sz; }
            float[] alb = texel(f, tag[i], tu, tv, x, y, z);
            float[] em = glow(f, tag[i]);
            float[] lit = lightAt(hx + nX * 0.01, hy + nY * 0.01, hz + nZ * 0.01, nX, nY, nZ);
            float sh = face == 1 ? 1f : face == 0 ? 0.88f : 0.78f;
            float[] out = new float[3];
            for (int k = 0; k < 3; k++) {
                out[k] = alb[k] * lit[k] * sh;
                if (em != null) out[k] = Math.max(out[k], alb[k] * em[k] * 1.6f);
            }
            hitOut[0] = dist;
            float fg = fog(dist);
            for (int k = 0; k < 3; k++) out[k] = out[k] * (1 - fg) + FOG[k] * fg;
            return out;
        }
        return new float[] {FOG[0], FOG[1], FOG[2]};
    }

    static float[] lightAt(double x, double y, double z, double nX, double nY, double nZ) {
        float[] l = {AMBIENT * 1.1f, AMBIENT * 0.95f, AMBIENT * 0.9f};
        for (float[] s : lights) {
            double ex = s[0] - x, ey = s[1] - y, ez = s[2] - z, d2 = ex * ex + ey * ey + ez * ez;
            if (d2 > s[8] * s[8]) continue;
            double dd = Math.sqrt(d2) + 1e-6;
            double lam = Math.max(0, (ex * nX + ey * nY + ez * nZ) / dd) * 0.9 + 0.1;
            double k = Math.min(2.2, s[6] / (1 + d2 / s[7])) * lam * Math.max(0, 1 - dd / s[8]);
            l[0] += s[3] * k; l[1] += s[4] * k; l[2] += s[5] * k;
        }
        return l;
    }

    /** What a fill gives off: {r, g, b, strength as a light}, or null. */
    static float[] glow(Fill f, int t) {
        return switch (f) {
            case LAMP -> new float[] {1.0f, 0.82f, 0.52f, 3.2f};
            case LENS -> new float[] {1.0f, 0.92f, 0.78f, 0};
            case LENS_RIM -> new float[] {0.9f, 0.7f, 0.4f, 0};
            case VEIN -> new float[] {0.25f, 0.55f, 1.0f, 0};
            case CRUST -> t == 1 ? new float[] {0.3f, 0.5f, 0.9f, 0} : null;
            case BATTERY_CORE -> t == 0 ? null : new float[] {0.6f, 0.9f, 1.0f, 1.2f * t};
            case BATTERY_SHELL -> t >= 2 ? new float[] {0.35f, 0.55f, 0.65f, 0} : null;
            default -> null;
        };
    }

    // ---- looks -------------------------------------------------------------------------------------------------------

    static final Map<String, int[]> PNG = new HashMap<>();

    static int[] png(String name) {
        int[] got = PNG.get(name);
        if (got != null) return got;
        try {
            BufferedImage im = ImageIO.read(new File(TEX + name + ".png"));
            int[] px = new int[256];
            for (int j = 0; j < 16; j++) for (int i = 0; i < 16; i++) px[j * 16 + i] = im.getRGB(i, j);
            PNG.put(name, px);
            return px;
        } catch (Exception e) {
            throw new RuntimeException(name, e);
        }
    }

    static float[] texel(Fill f, int t, double u, double v, int x, int y, int z) {
        int i = Math.min(15, (int) (u * 16)), j = Math.min(15, (int) (v * 16));
        String a = "archivist_";
        int c = switch (f) {
            case TISSUE_DEEP -> png(a + "tissue_deep")[j * 16 + i];
            case PLATE -> png(a + "plate")[j * 16 + i];
            case PLATE_RIB -> png(a + "plate_rib")[j * 16 + i];
            case PLATE_DARK -> png(a + "plate_cap")[j * 16 + i];
            case LAMP -> png(a + "lamp")[j * 16 + i];
            case LENS -> png(a + "lens")[j * 16 + i];
            case LENS_RIM -> png(a + "lens_rim")[j * 16 + i];
            case PUPIL -> png(a + "eye_pupil")[j * 16 + i];
            case CRUST -> t == 1 && (i == 7 || i == 8) ? mix(70, 150, 255) : mix(38 + noise(i, j, 7, 6), 40 + noise(i, j, 7, 6), 50 + noise(i, j, 7, 6));
            case VEIN -> png(a + "vein")[j * 16 + i];
            case BATTERY_SHELL -> png(a + "battery_shell_" + Math.min(3, t))[j * 16 + i];
            case BATTERY_CORE -> png(a + "battery_core_" + Math.min(3, t))[j * 16 + i];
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

    // ---- labels ------------------------------------------------------------------------------------------------------

    static void label(Graphics2D g, String s, int width) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(0, 0, width, 24);
        g.setColor(new Color(0xEBE1CD));
        g.drawString(s, 8, 17);
    }

    /** A tag centred on where the world point (x, y, z) lands in the image. */
    static void tag(Graphics2D g, float[] c, int W, int H, String s, double x, double y, double z) {
        double[][] bs = basis(c);
        double t = Math.tan(Math.toRadians(c[5]) / 2), focal = W / (2 * t);
        double ex = x - c[0], ey = y - c[1], ez = z - c[2];
        double cx = ex * bs[1][0] + ey * bs[1][1] + ez * bs[1][2], cy = ex * bs[2][0] + ey * bs[2][1] + ez * bs[2][2], cz = ex * bs[0][0] + ey * bs[0][1] + ez * bs[0][2];
        if (cz < 0.3) return;
        int sx = (int) (W / 2.0 + focal * cx / cz), sy = (int) (H / 2.0 - focal * cy / cz);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 14));
        int tw = g.getFontMetrics().stringWidth(s);
        sx = Math.max(tw / 2 + 6, Math.min(W - tw / 2 - 6, sx));
        sy = Math.max(28, Math.min(H - 22, sy));
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(sx - tw / 2 - 4, sy - 2, tw + 8, 20);
        g.setColor(Color.WHITE);
        g.drawString(s, sx - tw / 2, sy + 13);
    }
}
