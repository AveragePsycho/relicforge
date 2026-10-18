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
    /** The Archivist's agents in the shot: boxes of a hand or an eye's quads, placed (x, y, z, yaw, scale). */
    final List<Object[]> agents = new ArrayList<>();
    /** Eyes in the shot: x, y, z, yaw, pitch, scale, stare. */
    final List<double[]> eyes = new ArrayList<>();
    /** Spikes up in the sky: {from, pull, to, {t}}. */
    final List<double[][]> streaks = new ArrayList<>();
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
            case ROOMS -> rooms(tag);
        };
    }

    /** A Backrooms tile's colour: the mean of its own model's textures, from the Backrooms preview (default package, so by reflection). */
    static final Map<Integer, float[]> ROOMS_COLOUR = new HashMap<>();

    static float[] rooms(int code) {
        return ROOMS_COLOUR.computeIfAbsent(code, c -> {
            double r = 0, g = 0, b = 0, n = 0;
            try {
                Class<?> bp = Class.forName("BackroomsPreview");
                java.lang.reflect.Method baked = bp.getDeclaredMethod("baked", int.class);
                baked.setAccessible(true);
                for (Object part : (List<?>) baked.invoke(null, c)) {
                    java.lang.reflect.Method boxes = part.getClass().getDeclaredMethod("boxes");
                    boxes.setAccessible(true);
                    for (Object box : (List<?>) boxes.invoke(part)) {
                        java.lang.reflect.Method faces = box.getClass().getDeclaredMethod("faces");
                        faces.setAccessible(true);
                        for (Object face : (Object[]) faces.invoke(box)) {
                            if (face == null) continue;
                            java.lang.reflect.Method tex = face.getClass().getDeclaredMethod("tex");
                            tex.setAccessible(true);
                            BufferedImage t = (BufferedImage) tex.invoke(face);
                            if (t == null) continue;
                            for (int y = 0; y < t.getHeight(); y++)
                                for (int x = 0; x < t.getWidth(); x++) {
                                    int argb = t.getRGB(x, y);
                                    if ((argb >>> 24) < 128) continue;
                                    r += (argb >> 16) & 255;
                                    g += (argb >> 8) & 255;
                                    b += argb & 255;
                                    n++;
                                }
                        }
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                // no model to hand: a plain grey
            }
            if (com.jams.relicforge.core.backrooms.Tile.kind(c) == com.jams.relicforge.core.backrooms.Tile.WATER) return new float[] {0.23f, 0.42f, 0.82f};
            if (n == 0) return new float[] {0.55f, 0.55f, 0.52f};
            return new float[] {(float) (r / n / 255), (float) (g / n / 255), (float) (b / n / 255)};
        });
    }

    static boolean glowsRooms(int code) {
        try {
            Class<?> bp = Class.forName("BackroomsPreview");
            java.lang.reflect.Method glows = bp.getDeclaredMethod("glows", int.class, double[].class);
            glows.setAccessible(true);
            return (Boolean) glows.invoke(null, code, new double[] {0, -1, 0});
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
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
            case CAGED, CONDUIT -> true;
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
            lit.put(k, glows(f) || f == Fill.ISLAND && glowsIsland(tag) || f == Fill.ROOMS && glowsRooms(tag));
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

    /** The agents' boxes and eyes, shaded by which way each face looks. */
    void agents(BeyondSky.Sink sink) {
        double[] sun = {0.3, 0.85, 0.42};
        for (Object[] a : agents) {
            com.jams.relicforge.core.archivist.beyond.Reach.Box b = (com.jams.relicforge.core.archivist.beyond.Reach.Box) a[0];
            double[] at = (double[]) a[1];
            double yaw = (Double) a[2], k = (Double) a[3];
            float[] c = AgentRenderer.colour(b.mat());
            boolean glow = AgentRenderer.glows(b.mat());
            double[][] axes = {b.ax(), b.ay(), b.az()};
            double[] h = {b.hx(), b.hy(), b.hz()};
            for (int ax = 0; ax < 3; ax++) {
                for (int sgn = -1; sgn <= 1; sgn += 2) {
                    int u = (ax + 1) % 3, v = (ax + 2) % 3;
                    double[][] q = new double[4][];
                    int[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
                    for (int i = 0; i < 4; i++) {
                        double[] p = b.c().clone();
                        for (int j = 0; j < 3; j++)
                            p[j] += axes[ax][j] * h[ax] * sgn + axes[u][j] * h[u] * corners[i][0] + axes[v][j] * h[v] * corners[i][1];
                        q[i] = place(p, at, yaw, k);
                    }
                    double[] n = place(new double[] {axes[ax][0] * sgn, axes[ax][1] * sgn, axes[ax][2] * sgn}, new double[3], yaw, 1);
                    float sh = glow ? 1 : (float) (0.35 + 0.65 * Math.max(0, n[0] * sun[0] + n[1] * sun[1] + n[2] * sun[2]));
                    for (double[] p : q) sink.vertex((float) (p[0] - cx), (float) (p[1] - cy), (float) (p[2] - cz), c[0] * sh, c[1] * sh, c[2] * sh, 1);
                }
            }
        }
        for (double[] e : eyes) {
            int lon = 36, lat = 24;
            for (int i = 0; i < lon; i++) {
                for (int j = 0; j < lat; j++) {
                    double a0 = i * 2 * Math.PI / lon, a1 = (i + 1) * 2 * Math.PI / lon;
                    double p0 = -Math.PI / 2 + j * Math.PI / lat, p1 = -Math.PI / 2 + (j + 1) * Math.PI / lat;
                    double[] n = AgentRenderer.Eye.sph((a0 + a1) / 2, (p0 + p1) / 2, 1);
                    com.jams.relicforge.core.archivist.beyond.Reach.Mat m = com.jams.relicforge.core.archivist.beyond.Reach.eyeAt(n, e[6], 0);
                    float[] c = AgentRenderer.colour(m);
                    if (m == com.jams.relicforge.core.archivist.beyond.Reach.Mat.IRIS) c = AgentRenderer.Eye.mix(c, AgentRenderer.colour(com.jams.relicforge.core.archivist.beyond.Reach.Mat.LIT), (float) e[6]);
                    double r = AgentRenderer.Eye.R * (m == com.jams.relicforge.core.archivist.beyond.Reach.Mat.CHITIN ? 1.07 : 1);
                    double[][] q = {AgentRenderer.Eye.sph(a0, p0, r), AgentRenderer.Eye.sph(a1, p0, r), AgentRenderer.Eye.sph(a1, p1, r), AgentRenderer.Eye.sph(a0, p1, r)};
                    double[] wn = eyeTurn(n, e[3], e[4]);
                    boolean glow = m == com.jams.relicforge.core.archivist.beyond.Reach.Mat.IRIS;
                    float sh = glow ? 1 : (float) (0.4 + 0.6 * Math.max(0, wn[0] * sun[0] + wn[1] * sun[1] + wn[2] * sun[2]));
                    for (double[] p : q) {
                        double[] w = eyeTurn(p, e[3], e[4]);
                        sink.vertex((float) (e[0] + w[0] * e[5] - cx), (float) (e[1] + w[1] * e[5] - cy), (float) (e[2] + w[2] * e[5] - cz), c[0] * sh, c[1] * sh, c[2] * sh, 1);
                    }
                }
            }
        }
    }

    /** An eye's own frame (+z looking) turned to look along yaw (radians, about y, from +z toward +x) and pitch (up). */
    static double[] eyeTurn(double[] p, double yaw, double pitch) {
        double y = p[1] * Math.cos(pitch) + p[2] * Math.sin(pitch), z = -p[1] * Math.sin(pitch) + p[2] * Math.cos(pitch);
        return new double[] {p[0] * Math.cos(yaw) + z * Math.sin(yaw), y, -p[0] * Math.sin(yaw) + z * Math.cos(yaw)};
    }

    /** A point of an agent's own frame (+z ahead) into the world: scaled, turned by yaw (from +z toward +x), moved to at. */
    static double[] place(double[] p, double[] at, double yaw, double k) {
        double x = p[0] * k, y = p[1] * k, z = p[2] * k;
        return new double[] {at[0] + x * Math.cos(yaw) + z * Math.sin(yaw), at[1] + y, at[2] - x * Math.sin(yaw) + z * Math.cos(yaw)};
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
        for (double[][] st : streaks) BeyondSky.spike(m, st[0], st[1], st[2], st[3][0], cam);
        raster(true, false, 0);
        // the world's blocks are drawn over the sky, with their own depth, fogged at the render distance
        java.util.Arrays.fill(depth, 0f);
        int reach = 190;
        blocks(sink(), reach);
        agents(sink());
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
        // ONLY=<kind> renders six of that kind instead of one of each
        String only = System.getenv("ONLY");
        BeyondMap.Debris[] kinds = only == null ? BeyondMap.Debris.values() : new BeyondMap.Debris[6];
        if (only != null) java.util.Arrays.fill(kinds, BeyondMap.Debris.valueOf(only.toUpperCase()));
        int cols = only == null ? 5 : 3, rows = (kinds.length + cols - 1) / cols, tw = W / 2, th = H / 2;
        BufferedImage sheet = new BufferedImage(tw * cols, th * rows, BufferedImage.TYPE_INT_RGB);
        int n = 0;
        for (BeyondMap.Debris k : kinds) {
            List<BeyondMap.Island> of = new ArrayList<>();
            for (BeyondMap.Island is : BeyondMap.islands()) if (is.kind() == k && !is.stop() && is.r() >= 9) of.add(is);
            if (of.isEmpty()) for (BeyondMap.Island is : BeyondMap.islands()) if (is.kind() == k) of.add(is);
            BeyondMap.Island is = of.get(Math.min(of.size() - 1, only == null ? 3 : n * 2 + 1));
            double a = 0.7 + n * 0.9, dist = is.r() * 2.3 + 10;
            p.cx = is.x() + Math.cos(a) * dist;
            p.cz = is.z() + Math.sin(a) * dist;
            p.cy = is.top() + dist * 0.45;
            p.yaw = Math.atan2(is.z() - p.cz, is.x() - p.cx);
            p.pitch = -Math.atan2(p.cy - is.top() + 3, dist);
            String f = dir + "/debris_" + k.name().toLowerCase() + (only == null ? "" : "_" + n) + ".png";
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
        String name = dir + "/debris_sheet" + (only == null ? "" : "_" + only.toLowerCase()) + ".png";
        ImageIO.write(sheet, "png", new File(name));
        System.out.println(name);
    }

    /** A volley of the Archivist's spikes coming down on a piece of the grounds, and the spikes left standing; an eye up close. */
    static void reach(BeyondPreview p, String dir) throws Exception {
        BeyondMap.Island is = null;
        for (BeyondMap.Island i : BeyondMap.islands()) if (i.kind() == BeyondMap.Debris.GROUNDS && !i.stop() && i.r() >= 12) { is = i; break; }
        double[] arm = com.jams.relicforge.core.archivist.beyond.Reach.origin(32000, -14000, 15000, 1);
        int tw = W / 2, th = H / 2;
        BufferedImage sheet = new BufferedImage(tw * 2, th * 2, BufferedImage.TYPE_INT_RGB);
        String[] names = {"coming down", "landed", "the arc over the dome (from far out)"};
        for (int n = 0; n < 3; n++) {
            p.agents.clear();
            p.streaks.clear();
            for (int k = 0; k < com.jams.relicforge.core.archivist.beyond.Reach.VOLLEY; k++) {
                double[] land = com.jams.relicforge.core.archivist.beyond.Reach.landing(new double[] {is.x() + 0.5, is.top() + 1, is.z() + 0.5}, new double[] {2, 0, 0}, k, 11);
                land[1] = groundAt((int) Math.floor(land[0]), (int) Math.floor(land[2]), is.top() + 1);
                double[] pull = com.jams.relicforge.core.archivist.beyond.Reach.pull(arm, land);
                double[] hd = com.jams.relicforge.core.archivist.beyond.Reach.heading(arm, pull, land, 1);
                double[] d = norm3(hd);
                if (n == 0 || n == 2) {
                    // in flight, each further back along its arc than the one before; the last two still up over the dome
                    double back = 14 + k * 22;
                    double t = 1 - back / Math.sqrt(hd[0] * hd[0] + hd[1] * hd[1] + hd[2] * hd[2]);
                    double[] at = com.jams.relicforge.core.archivist.beyond.Reach.arc(arm, pull, land, t);
                    double[] dt = norm3(com.jams.relicforge.core.archivist.beyond.Reach.heading(arm, pull, land, t));
                    double yaw = Math.atan2(dt[0], dt[2]), pitch = -Math.asin(dt[1]);
                    for (com.jams.relicforge.core.archivist.beyond.Reach.Box b : com.jams.relicforge.core.archivist.beyond.Reach.spike(0.5))
                        p.agents.add(new Object[] {tilt(b, pitch), at, yaw, 1.0});
                } else {
                    for (com.jams.relicforge.core.archivist.beyond.Reach.Part part : com.jams.relicforge.core.archivist.beyond.Reach.embed(land, d)) {
                        com.jams.relicforge.core.archivist.beyond.Reach.Mat m = part.kind() == 2 ? com.jams.relicforge.core.archivist.beyond.Reach.Mat.EDGE
                                : part.kind() == 1 ? com.jams.relicforge.core.archivist.beyond.Reach.Mat.LIT : com.jams.relicforge.core.archivist.beyond.Reach.Mat.CHITIN;
                        p.agents.add(new Object[] {com.jams.relicforge.core.archivist.beyond.Reach.box(part.x() + 0.5, part.y() + 0.5, part.z() + 0.5, 0.5, 0.5, 0.5, m), new double[3], 0.0, 1.0});
                    }
                }
            }
            if (n < 2) {
                double a = n == 0 ? 2.4 : 2.4 + Math.PI * 0.8, dist = n == 0 ? 46 : 26;
                p.cx = is.x() + Math.cos(a) * dist;
                p.cz = is.z() + Math.sin(a) * dist;
                p.cy = is.top() + (n == 0 ? 14 : 9);
                p.yaw = Math.atan2(is.z() - p.cz, is.x() - p.cx);
                p.pitch = -Math.atan2(p.cy - is.top() - (n == 0 ? 20 : 4), dist);
            } else {
                double[] land0 = {is.x() + 0.5, is.top() + 1, is.z() + 0.5};
                double[] pull0 = com.jams.relicforge.core.archivist.beyond.Reach.pull(arm, land0);
                for (double t : new double[] {0.12, 0.3, 0.5, 0.7, 0.86}) p.streaks.add(new double[][] {arm, pull0, land0, {t}});
                // well out past the island and to one side, looking back at the arc over the dome
                double out = Math.atan2(is.z(), is.x()) + 0.9;
                p.cx = Math.cos(out) * (BeyondMap.DOME + 4200);
                p.cz = Math.sin(out) * (BeyondMap.DOME + 4200);
                p.cy = 500;
                double[] mid = com.jams.relicforge.core.archivist.beyond.Reach.arc(arm, pull0, land0, 0.6);
                p.yaw = Math.atan2(mid[2] - p.cz, mid[0] - p.cx);
                p.pitch = Math.atan2(mid[1] - p.cy, Math.hypot(mid[0] - p.cx, mid[2] - p.cz));
            }
            String f = dir + "/spikes_" + n + ".png";
            p.render(f, 1200);
            BufferedImage img = ImageIO.read(new File(f));
            java.awt.Graphics2D g = sheet.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(img, (n % 2) * tw, (n / 2) * th, tw, th, null);
            g.setColor(java.awt.Color.WHITE);
            g.drawString(names[n], (n % 2) * tw + 10, (n / 2) * th + 20);
            g.dispose();
        }
        // an eye of the Witness up close, mid-stare, over the island
        p.agents.clear();
        double ex = is.x() + 4, ey = is.top() + 6, ez = is.z() + 4;
        p.cx = ex + 2.6;
        p.cy = ey - 0.4;
        p.cz = ez + 1.4;
        double look = Math.atan2(p.cx - ex, p.cz - ez);
        p.eyes.add(new double[] {ex, ey, ez, look, 0.12, 1.0, 0.0});
        p.eyes.add(new double[] {ex - 5, ey + 2, ez - 6, look - 0.3, 0.2, 1.0, 0.7});
        p.yaw = Math.atan2(ez - p.cz, ex - p.cx) + 0.2;
        p.pitch = 0.08;
        String f = dir + "/reach_3_eye.png";
        p.render(f, 1200);
        BufferedImage img = ImageIO.read(new File(f));
        java.awt.Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(img, tw, th, tw, th, null);
        g.setColor(java.awt.Color.WHITE);
        g.drawString("eyes of the Witness (near: just found you; far: deep in its stare)", tw + 10, th + 20);
        g.dispose();
        p.eyes.clear();
        p.streaks.clear();
        ImageIO.write(sheet, "png", new File(dir + "/reach_sheet.png"));
        System.out.println(dir + "/reach_sheet.png");
    }

    /** The top of the generated blocks in a column, or {@code or} with none. */
    static double groundAt(int x, int z, double or) {
        int[] top = {Integer.MIN_VALUE};
        BeyondPlan.fill(x, z, 1, 1, 0, 320, (bx, by, bz, f, tag) -> top[0] = Math.max(top[0], by));
        return top[0] == Integer.MIN_VALUE ? or : top[0] + 1;
    }

    static double[] norm3(double[] v) {
        double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return new double[] {v[0] / l, v[1] / l, v[2] / l};
    }

    /** A box of a spike's own frame pitched down by {@code pitch} (about x), so its +z runs along its flight. */
    static com.jams.relicforge.core.archivist.beyond.Reach.Box tilt(com.jams.relicforge.core.archivist.beyond.Reach.Box b, double pitch) {
        double c = Math.cos(pitch), s = Math.sin(pitch);
        java.util.function.UnaryOperator<double[]> r = v -> new double[] {v[0], v[1] * c - v[2] * s, v[1] * s + v[2] * c};
        return new com.jams.relicforge.core.archivist.beyond.Reach.Box(r.apply(b.c()), r.apply(b.ax()), r.apply(b.ay()), r.apply(b.az()), b.hx(), b.hy(), b.hz(), b.mat());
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
        if (args.length > 1 && args[1].equals("reach")) {
            reach(p, dir);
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
