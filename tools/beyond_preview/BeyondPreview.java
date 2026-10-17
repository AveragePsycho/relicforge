package com.jams.relicforge.client.archivist.beyond;

import com.jams.relicforge.core.archivist.ArchivistClient;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.beyond.BeyondClient;
import com.jams.relicforge.core.archivist.beyond.BeyondDebris;
import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.BeyondPlan;
import com.jams.relicforge.core.archivist.beyond.BeyondPlan.Fill;
import net.minecraft.world.phys.Vec3;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Offline stills of the dark between (Archivist Act 2): the same sky geometry the game draws ({@link BeyondSky},
 * {@link ArchivistFigure}) and the generator's blocks round the camera ({@link BeyondPlan}), put through a small
 * software rasteriser. Not the game's look exactly (no textures, flat block colours, no particles), but the same
 * shapes in the same places at the same sizes.
 *
 * <pre>tools/beyond_preview/render.sh</pre>
 */
public final class BeyondPreview {
    static final int W = 1280, H = 720;
    static final double FOV = Math.toRadians(80), NEAR = 0.5;

    double cx, cy, cz, yaw, pitch;
    final float[] colour = new float[W * H * 3];
    final float[] depth = new float[W * H];

    /** Triangles, as 3 x (x, y, z, r, g, b, a) in camera-relative world blocks. */
    final List<float[]> tris = new ArrayList<>();
    private final float[] quad = new float[28];
    private int corners;

    BeyondSky.Sink sink() {
        corners = 0;
        return (x, y, z, r, g, b, a) -> {
            int o = corners * 7;
            quad[o] = x;
            quad[o + 1] = y;
            quad[o + 2] = z;
            quad[o + 3] = r;
            quad[o + 4] = g;
            quad[o + 5] = b;
            quad[o + 6] = a;
            if (++corners == 4) {
                corners = 0;
                tris.add(tri(0, 1, 2));
                tris.add(tri(0, 2, 3));
            }
        };
    }

    private float[] tri(int a, int b, int c) {
        float[] t = new float[21];
        System.arraycopy(quad, a * 7, t, 0, 7);
        System.arraycopy(quad, b * 7, t, 7, 7);
        System.arraycopy(quad, c * 7, t, 14, 7);
        return t;
    }

    // ---- camera ---------------------------------------------------------------------------------------------------

    /** Camera space of a camera-relative point: x right, y up, z forward. */
    double[] view(double x, double y, double z) {
        double cyw = Math.cos(yaw), syw = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        // forward = (cos pitch cos yaw, sin pitch, cos pitch sin yaw)
        double fx = cp * cyw, fy = sp, fz = cp * syw;
        double rx = -syw, ry = 0, rz = cyw;
        double ux = ry * fz - rz * fy, uy = rz * fx - rx * fz, uz = rx * fy - ry * fx;
        // make up point up
        if (uy < 0) {
            ux = -ux;
            uy = -uy;
            uz = -uz;
        }
        return new double[] {x * rx + y * ry + z * rz, x * ux + y * uy + z * uz, x * fx + y * fy + z * fz};
    }

    /** Draws the collected triangles: {@code additive} adds colour (no depth written), else writes depth. */
    void raster(boolean additive, boolean fog, double fogFar) {
        double f = (H / 2.0) / Math.tan(FOV / 2 * H / W);
        double fw = (W / 2.0) / Math.tan(FOV / 2);
        for (float[] t : tris) {
            List<double[]> poly = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                double[] v = view(t[i * 7], t[i * 7 + 1], t[i * 7 + 2]);
                poly.add(new double[] {v[0], v[1], v[2], t[i * 7 + 3], t[i * 7 + 4], t[i * 7 + 5], t[i * 7 + 6]});
            }
            poly = clip(poly);
            if (poly.size() < 3) continue;
            double[][] s = new double[poly.size()][];
            for (int i = 0; i < poly.size(); i++) {
                double[] v = poly.get(i);
                double sx = W / 2.0 + v[0] / v[2] * fw, sy = H / 2.0 - v[1] / v[2] * fw;
                double[] c = {v[3], v[4], v[5], v[6]};
                if (fog) {
                    double d = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
                    double k = Math.max(0, Math.min(1, (d - fogFar * 0.92) / (fogFar * 0.23)));
                    c[0] = c[0] * (1 - k) + 0.012 * k;
                    c[1] = c[1] * (1 - k) + 0.012 * k;
                    c[2] = c[2] * (1 - k) + 0.02 * k;
                }
                s[i] = new double[] {sx, sy, 1 / v[2], c[0], c[1], c[2], c[3]};
            }
            for (int i = 1; i + 1 < s.length; i++) fill(s[0], s[i], s[i + 1], additive);
        }
        tris.clear();
    }

    static List<double[]> clip(List<double[]> in) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < in.size(); i++) {
            double[] a = in.get(i), b = in.get((i + 1) % in.size());
            boolean ia = a[2] > NEAR, ib = b[2] > NEAR;
            if (ia) out.add(a);
            if (ia != ib) {
                double t = (NEAR - a[2]) / (b[2] - a[2]);
                double[] c = new double[a.length];
                for (int k = 0; k < a.length; k++) c[k] = a[k] + (b[k] - a[k]) * t;
                out.add(c);
            }
        }
        return out;
    }

    void fill(double[] a, double[] b, double[] c, boolean additive) {
        int minX = (int) Math.max(0, Math.floor(Math.min(a[0], Math.min(b[0], c[0]))));
        int maxX = (int) Math.min(W - 1, Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
        int minY = (int) Math.max(0, Math.floor(Math.min(a[1], Math.min(b[1], c[1]))));
        int maxY = (int) Math.min(H - 1, Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        double area = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1]);
        if (Math.abs(area) < 1e-9) return;
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                double px = x + 0.5, py = y + 0.5;
                double w0 = ((b[0] - px) * (c[1] - py) - (c[0] - px) * (b[1] - py)) / area;
                double w1 = ((c[0] - px) * (a[1] - py) - (a[0] - px) * (c[1] - py)) / area;
                double w2 = 1 - w0 - w1;
                if (w0 < 0 || w1 < 0 || w2 < 0) continue;
                double iz = w0 * a[2] + w1 * b[2] + w2 * c[2];
                int i = y * W + x;
                if (iz <= depth[i]) continue;
                double r = w0 * a[3] + w1 * b[3] + w2 * c[3], g = w0 * a[4] + w1 * b[4] + w2 * c[4];
                double bl = w0 * a[5] + w1 * b[5] + w2 * c[5], al = w0 * a[6] + w1 * b[6] + w2 * c[6];
                if (additive) {
                    colour[i * 3] += r * al;
                    colour[i * 3 + 1] += g * al;
                    colour[i * 3 + 2] += bl * al;
                } else if (al < 0.99) {
                    // see-through (the body's glare, its lids): blended over, writing no depth, as the game does
                    colour[i * 3] = (float) (colour[i * 3] * (1 - al) + r * al);
                    colour[i * 3 + 1] = (float) (colour[i * 3 + 1] * (1 - al) + g * al);
                    colour[i * 3 + 2] = (float) (colour[i * 3 + 2] * (1 - al) + bl * al);
                } else {
                    depth[i] = (float) iz;
                    colour[i * 3] = (float) r;
                    colour[i * 3 + 1] = (float) g;
                    colour[i * 3 + 2] = (float) bl;
                }
            }
        }
    }

    // ---- the blocks ------------------------------------------------------------------------------------------------

    static float[] colourOf(Fill f, int tag) {
        return switch (f) {
            case WALL -> new float[] {0.33f, 0.34f, 0.36f};
            case WALL_RIB -> new float[] {0.52f, 0.52f, 0.5f};
            case WALL_BAND, GALLERY_BEAM -> new float[] {0.22f, 0.22f, 0.24f};
            case LAMP -> new float[] {0.75f, 0.9f, 0.9f};
            case GALLERY, GALLERY_LIP -> new float[] {0.6f, 0.6f, 0.6f};
            case FONT_RIM -> new float[] {0.9f, 0.88f, 0.84f};
            case FONT_STONE -> new float[] {0.8f, 0.8f, 0.76f};
            case FONT -> new float[] {1f, 0.98f, 0.92f};
            case ANCHOR_SHELL -> new float[] {0.08f, 0.08f, 0.11f};
            case ANCHOR_CORE, VEIN, KNOT -> new float[] {0.18f, 0.6f, 1f};
            case THREAD -> BeyondClient.cut(tag) ? new float[] {0.18f, 0.18f, 0.2f} : new float[] {0.25f, 0.6f, 1f};
            case FONT_THREAD -> new float[] {1f, 0.94f, 0.8f};
            case ISLAND -> island(tag);
        };
    }

    static float[] island(int tag) {
        BeyondDebris.Mat m = BeyondDebris.mat(tag);
        int v = BeyondDebris.variant(tag);
        int c = m == BeyondDebris.Mat.WALL_FACE ? com.jams.relicforge.dome.WallFace.Part.values()[v].colour
                : m == BeyondDebris.Mat.SKY_OTHER ? (v == 0 ? 0xE07A30 : v == 1 ? 0x2C3C9A : 0x7A7A78)
                : m == BeyondDebris.Mat.PAINT ? (v == 1 ? 0xE8E8E8 : v == 2 ? 0x18181A : 0xE0B030) : m.colour;
        return new float[] {((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
    }

    static boolean glowsIsland(int tag) {
        BeyondDebris.Mat m = BeyondDebris.mat(tag);
        return switch (m) {
            case PANEL, SODIUM, CAGED, SCONCE, POOL_LIGHT, CONDUIT -> true;
            case WALL_FACE -> BeyondDebris.variant(tag) == BeyondDebris.W_LAMP;
            default -> false;
        };
    }

    static boolean glows(Fill f) {
        return f == Fill.LAMP || f == Fill.FONT || f == Fill.KNOT || f == Fill.ANCHOR_CORE || f == Fill.VEIN || f == Fill.THREAD || f == Fill.FONT_THREAD;
    }

    void blocks(BeyondSky.Sink sink, int reach) {
        Map<Long, float[]> blocks = new HashMap<>();
        Map<Long, Boolean> lit = new HashMap<>();
        int x0 = (int) Math.floor(cx) - reach, z0 = (int) Math.floor(cz) - reach;
        BeyondPlan.fill(x0, z0, reach * 2, reach * 2, 0, 320, (x, y, z, f, tag) -> {
            double dx = x - cx, dy = y - cy, dz = z - cz;
            if (dx * dx + dy * dy + dz * dz > (double) reach * reach) return;
            long k = key(x, y, z);
            blocks.put(k, colourOf(f, tag));
            lit.put(k, glows(f) || f == Fill.ISLAND && glowsIsland(tag));
        });
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        float[] shade = {0.8f, 0.8f, 1f, 0.5f, 0.65f, 0.65f};
        for (Map.Entry<Long, float[]> e : blocks.entrySet()) {
            long k = e.getKey();
            int x = (int) (k >> 38), z = (int) ((k << 26) >> 38), y = (int) (k & 0xFFF);
            if (x >= (1 << 25)) x -= 1 << 26;
            boolean glow = lit.get(k);
            for (int d = 0; d < 6; d++) {
                int nx = x + dirs[d][0], ny = y + dirs[d][1], nz = z + dirs[d][2];
                if (blocks.containsKey(key(nx, ny, nz))) continue;
                float s = glow ? 1 : shade[d] * 0.75f;
                float[] c = e.getValue();
                face(sink, x, y, z, d, c[0] * s, c[1] * s, c[2] * s);
            }
        }
    }

    void face(BeyondSky.Sink sink, int x, int y, int z, int d, float r, float g, float b) {
        double[][] v = switch (d) {
            case 0 -> new double[][] {{1, 0, 0}, {1, 1, 0}, {1, 1, 1}, {1, 0, 1}};
            case 1 -> new double[][] {{0, 0, 0}, {0, 0, 1}, {0, 1, 1}, {0, 1, 0}};
            case 2 -> new double[][] {{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}};
            case 3 -> new double[][] {{0, 0, 0}, {1, 0, 0}, {1, 0, 1}, {0, 0, 1}};
            case 4 -> new double[][] {{0, 0, 1}, {1, 0, 1}, {1, 1, 1}, {0, 1, 1}};
            default -> new double[][] {{0, 0, 0}, {0, 1, 0}, {1, 1, 0}, {1, 0, 0}};
        };
        for (double[] p : v) sink.vertex((float) (x + p[0] - cx), (float) (y + p[1] - cy), (float) (z + p[2] - cz), r, g, b, 1);
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    // ---- a still ------------------------------------------------------------------------------------------------------

    void render(String out, float time) throws Exception {
        java.util.Arrays.fill(depth, 0f);
        java.util.Arrays.fill(colour, 0f);
        for (int i = 0; i < W * H; i++) {
            colour[i * 3] = 0.012f;
            colour[i * 3 + 1] = 0.012f;
            colour[i * 3 + 2] = 0.02f;
        }
        BeyondView v = BeyondView.opened(3200, -1400, 2000, 0.15f, 2, time);
        v.eye(cx, cy, cz);
        Vec3 cam = new Vec3(cx, cy, cz);
        BeyondSky.Mesh m = new BeyondSky.Mesh(sink(), cx, cy, cz);
        BeyondSky.stars(m);
        BeyondSky.dishes(m);
        BeyondSky.dome(m, v);
        com.jams.relicforge.client.archivist.SkyQuads built = new com.jams.relicforge.client.archivist.SkyQuads();
        ArchivistFigure.build(v, (long) time, built);
        ArchivistFigure.draw(built, cx, cy, cz, m);
        raster(false, false, 0);
        m = new BeyondSky.Mesh(sink(), cx, cy, cz);
        BeyondSky.woundLight(m, v, time);
        BeyondSky.threads(m, v, 0.6, cam, 160);
        raster(true, false, 0);
        // the world's blocks are drawn over the sky, with their own depth, fogged at the render distance
        java.util.Arrays.fill(depth, 0f);
        int reach = 190;
        blocks(sink(), reach);
        raster(false, true, reach);
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < W * H; i++) {
            int r = (int) (255 * Math.min(1, colour[i * 3])), g = (int) (255 * Math.min(1, colour[i * 3 + 1])), b = (int) (255 * Math.min(1, colour[i * 3 + 2]));
            img.setRGB(i % W, i / W, (r << 16) | (g << 8) | b);
        }
        File f = new File(out);
        f.getParentFile().mkdirs();
        ImageIO.write(img, "png", f);
        System.out.println(out);
    }

    /** One of each kind of debris, close up, side by side (and each on its own). */
    static void debris(BeyondPreview p, String dir) throws Exception {
        BeyondMap.Debris[] kinds = BeyondMap.Debris.values();
        int cols = 5, rows = (kinds.length + cols - 1) / cols, tw = W / 2, th = H / 2;
        BufferedImage sheet = new BufferedImage(tw * cols, th * rows, BufferedImage.TYPE_INT_RGB);
        int n = 0;
        for (BeyondMap.Debris k : kinds) {
            List<BeyondMap.Island> of = new ArrayList<>();
            for (BeyondMap.Island is : BeyondMap.islands()) if (is.kind() == k && !is.stop() && is.r() >= 9) of.add(is);
            if (of.isEmpty()) for (BeyondMap.Island is : BeyondMap.islands()) if (is.kind() == k) of.add(is);
            BeyondMap.Island is = of.get(Math.min(of.size() - 1, 3));
            double a = 0.7 + n * 0.9, dist = is.r() * 2.3 + 10;
            p.cx = is.x() + Math.cos(a) * dist;
            p.cz = is.z() + Math.sin(a) * dist;
            p.cy = is.top() + dist * 0.45;
            p.yaw = Math.atan2(is.z() - p.cz, is.x() - p.cx);
            p.pitch = -Math.atan2(p.cy - is.top() + 3, dist);
            String f = dir + "/debris_" + k.name().toLowerCase() + ".png";
            p.render(f, 1200);
            BufferedImage img = ImageIO.read(new File(f));
            java.awt.Graphics2D g = sheet.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(img, (n % cols) * tw, (n / cols) * th, tw, th, null);
            g.setColor(java.awt.Color.WHITE);
            g.drawString(k.name().toLowerCase().replace('_', ' '), (n % cols) * tw + 10, (n / cols) * th + 20);
            g.dispose();
            n++;
        }
        ImageIO.write(sheet, "png", new File(dir + "/debris_sheet.png"));
        System.out.println(dir + "/debris_sheet.png");
    }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "build/beyond_preview";
        // the fight open, the dome burst over a spot east of spawn and struck once more since, anchor 1 cut
        ArchivistClient.set(Stage.OPENING, 12, 0, 2, 0, 0b000000010);
        BeyondClient.set(new int[BeyondMap.ANCHORS], 0, 0.25);
        BeyondPreview p = new BeyondPreview();
        if (args.length > 1 && args[1].equals("debris")) {
            debris(p, dir);
            return;
        }
        // 1. stepping out of the crack onto the gallery, looking along it and out
        double[] g = BeyondMap.fromWall(Math.cos(0.42) * 15000, Math.sin(0.42) * 15000);
        p.cx = g[0];
        p.cy = g[1] + 1.6;
        p.cz = g[2];
        p.yaw = 0.42 + 0.9;
        p.pitch = 0.1;
        p.render(dir + "/1_gallery.png", 1200);
        // 2. out on anchor 0's mooring, looking back at the dish
        BeyondMap.Thread moor = BeyondMap.threads().get(0);
        double[] a = moor.at(0.95);
        p.cx = a[0];
        p.cy = a[1] + 1.6;
        p.cz = a[2];
        p.yaw = Math.atan2(-a[2], -a[0]) + 0.35;
        p.pitch = 0.22;
        p.render(dir + "/2_moor_back.png", 1200);
        // 3. far out in the band, the scale shot: the whole dish, the Archivist over it, the threads
        double far = BeyondMap.DOME + 1600, at = 2.2;
        p.cx = Math.cos(at) * far;
        p.cy = 260;
        p.cz = Math.sin(at) * far;
        p.yaw = Math.atan2(-p.cz, -p.cx);
        p.pitch = 0.42;
        p.render(dir + "/3_scale.png", 1200);
        // 4. at anchor 1 (cut), looking along the web to anchor 2
        int[] c1 = BeyondMap.anchor(2), c2 = BeyondMap.anchor(3);
        p.cx = c1[0] + (c1[0] - c2[0]) * 0.06;
        p.cy = c1[1] + 14;
        p.cz = c1[2] + (c1[2] - c2[2]) * 0.06;
        p.yaw = Math.atan2(c2[2] - p.cz, c2[0] - p.cx);
        p.pitch = -0.05;
        p.render(dir + "/4_anchor_web.png", 1200);
        // 5. the Font
        int[] f = BeyondMap.font();
        p.cx = f[0] - 40;
        p.cy = f[1] + 12;
        p.cz = f[2] - 30;
        p.yaw = Math.atan2(f[2] - p.cz, f[0] - p.cx);
        p.pitch = 0.05;
        p.render(dir + "/5_font.png", 1200);
        // 6. high over the band, looking down across the torn roof at the arms in the wound
        double[] t = BeyondView.opened(3200, -1400, 2000, 0.15f, 2, 1200).centre();
        p.cx = Math.cos(-0.6) * (BeyondMap.DOME + 1900);
        p.cy = 2300;
        p.cz = Math.sin(-0.6) * (BeyondMap.DOME + 1900);
        p.yaw = Math.atan2(t[1] - p.cz, t[0] - p.cx);
        p.pitch = -Math.atan2(p.cy - 1500, Math.hypot(t[0] - p.cx, t[1] - p.cz));
        p.render(dir + "/6_over_the_tear.png", 1200);
    }
}
