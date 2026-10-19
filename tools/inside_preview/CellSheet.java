import com.jams.relicforge.client.archivist.WitnessMesh;
import com.jams.relicforge.client.archivist.inside.cells.CellMesh;
import com.jams.relicforge.client.archivist.inside.cells.CellModels;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The cell roster drawn from the game's own cell meshes ({@link CellModels} into a {@link CellMesh}, as CellRenderer
 * draws them): tissue lit the way the game lights an entity (its two fixed lights over a 0.4 floor), the lattice at full
 * brightness, membranes see-through and sorted back to front. {@code render.sh cells2}.
 *
 *   1: the roster in mid-move, the Blight's
 *   2: the same, gold again
 *   4: frames across: a Swarmer and a Lancer walking on planted feet, an Engulfer pseudopod reaching and grabbing
 *   3: close on an Engulfer holding someone, Swarmers and a Marker round it, a Lancer lunging, a Scribe writing
 */
public class CellSheet {
    static final float[] L0 = n3(0.2f, 1, -0.7f), L1 = n3(-0.2f, 1, 0.7f);
    /** The block light it stands in (inside the body's warm daylight). */
    static float LIGHT = 0.97f;

    static final CellMesh MESH = new CellMesh();
    static final List<float[]> SEE_THROUGH = new ArrayList<>();

    static void render(String out) throws Exception {
        int W = 1280, H = 720;
        BufferedImage sheet = new BufferedImage(W, H * 4, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        double tick = 900;
        WitnessMesh.Look l = InsidePreview.insideLook();
        l.time = tick;
        InsidePreview.stand(l);
        InsidePreview.Blocks b = new InsidePreview.Blocks();
        for (int x = -34; x <= 34; x++) for (int z = -22; z <= 22; z++) b.put(x, -1, z, InsidePreview.tissue(x, z));
        size(W, H);

        // ---- the roster, a row each: the Blight's, then gold again
        String[] names = {"Engulfer", "Swarmers", "Marker", "Lancer", "Menders", "Scribe (writing)"};
        float[] xs = {11.2f, 5.4f, 1.7f, -1.9f, -5.6f, -9.4f};
        float t = 437;
        for (int row = 0; row < 2; row++) {
            boolean gold = row == 1;
            ArchivistPreview.lookToward(1.2f, 4.2f, -19.5f, 1.2f, 1.6f, 0, 70);
            InsidePreview.insideSky(l, tick, 400);
            ReturnPreview.worldBegin();
            b.draw();
            float z = 0, face = (float) Math.PI;
            CellModels.engulfer(begin(), gold, t, 0, 3 + row);
            draw(xs[0], 0, z, face - 0.4f);
            for (int k = 0; k < 5; k++) {
                float sx = xs[1] - 1.2f + (k % 3) * 1.1f + (k / 3) * 0.5f, sz = z - 0.9f + (k / 3) * 1.4f + (k % 2) * 0.3f;
                CellModels.swarmer(begin(), gold, t + k * 7, 0.17f + k * 0.13f, 11 + k);
                draw(sx, 0, sz, face + 0.5f - k * 0.25f);
            }
            CellModels.marker(begin(), gold, t, 5 + row);
            draw(xs[2], 0.6f, z, face);
            // the Blight's Lancer mid-lunge; the gold one mid-stride
            if (gold) CellModels.lancer(begin(), true, t, 0.5f, 0, 0, 7);
            else CellModels.lancer(begin(), false, t, 0.2f, 1, 0, 7);
            draw(xs[3], 0, z, face + (gold ? -0.6f : -1.1f));
            // the Blight's Menders latched (bunched, spines out); gold ones adrift
            CellModels.mender(begin(), gold, t, gold ? 0 : 1, 9 + row);
            draw(xs[4], gold ? 0.5f : 0.1f, z, face + 1.1f);
            CellModels.scribe(begin(), gold, t + 14, 1, 13 + row);
            draw(xs[5], 0, z, face + 0.35f);
            if (!gold) InsidePreview.person(8.4f, 0, -2.6f, 0x8F3A3A);
            flushSeeThrough();
            BufferedImage img = ArchivistPreview.image();
            String[] tagged = names.clone();
            tagged[3] = gold ? "Lancer (striding)" : "Lancer (lunging)";
            tagged[4] = gold ? "Menders (adrift)" : "Menders (latched)";
            tags(img, tagged, xs, -3.4f);
            label(img, gold ? "won back: spawner cleansed, tissue warmed, the inlay gold light"
                    : "cells v3: blocks, moved by IK. hijacked by the Blight, its blue lattice inlaid in their faces. a person for scale");
            g.drawImage(img, 0, row * H, null);
        }

        // ---- close: an Engulfer holding someone
        ArchivistPreview.lookToward(-3.0f, 4.6f, -12.5f, 0.0f, 2.0f, 1.5f, 60);
        InsidePreview.insideSky(l, tick, 400);
        ReturnPreview.worldBegin();
        b.draw();
        // whoever it holds rides low inside it (riding offset 1.0, a player's own -0.35)
        InsidePreview.person(0, 0.65f, 0, 0x3A5A8F);
        CellModels.engulfer(begin(), false, t + 31, 1, 4);
        draw(0, 0, 0, (float) Math.PI + 0.75f);
        for (int k = 0; k < 6; k++) {
            CellModels.swarmer(begin(), false, t + k * 5, 0.1f + k * 0.21f, 21 + k);
            draw(-4.3f + (k % 3) * 1.1f, 0, -3.2f + (k / 3) * 1.3f + (k % 2) * 0.4f, (float) Math.PI * 0.75f + k * 0.2f);
        }
        CellModels.marker(begin(), false, t + 50, 31);
        draw(-2.8f, 2.2f, 1.8f, 0.6f);
        CellModels.lancer(begin(), false, t, 0.3f, 0.85f, 0.3f, 33);
        draw(5.2f, 0, -0.5f, -2.0f);
        CellModels.scribe(begin(), false, t + 13, 1, 35);
        draw(-6.0f, 0, 3.6f, (float) Math.PI + 0.9f);
        CellModels.mender(begin(), false, t, 1, 37);
        draw(4.0f, 0.15f, 6.0f, 0.8f);
        InsidePreview.person(-5.6f, 0, -6.4f, 0x8F3A3A);
        flushSeeThrough();
        BufferedImage img = ArchivistPreview.image();
        label(img, "close: an Engulfer holding someone (seen through its shell), its pseudopods clutching it shut; Swarmers, a Marker, a Lancer lunging, a Scribe writing");
        g.drawImage(img, 0, 2 * H, null);

        // ---- motion: frames across, each row one move. The ground's marks stay put: feet planted on them don't slide.
        int cols = 6, rows = 3, fw = W / cols, fh = H / rows;
        size(fw, fh);
        String[] what = {"Swarmer walking: feet planted, stepping in tripods", "Lancer walking: diagonal pairs step, the planted ones stay put",
                "Engulfer pseudopod: reach, grab, drag back (FABRIK)"};
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                float ft = 600 + c * (r == 2 ? 22 : 4);
                InsidePreview.Blocks ground = new InsidePreview.Blocks();
                for (int x = -12; x <= 12; x++) for (int z = -8; z <= 8; z++)
                    ground.put(x, -1, z, ((x + z) & 1) == 0 ? InsidePreview.TISSUE : InsidePreview.TISSUE_DEEP);
                if (r == 0) {
                    float speed = 0.08f, strode = (ft - 600) * speed;
                    ArchivistPreview.lookToward(3.4f, 1.4f, 0.6f, 0, 0.35f, 0.6f, 52);
                    InsidePreview.insideSky(l, tick, 400);
                    ReturnPreview.worldBegin();
                    ground.draw();
                    CellModels.swarmer(begin(), false, ft, strode, 5);
                    draw(0, 0, -0.2f + strode, 0);
                } else if (r == 1) {
                    float speed = 0.15f, strode = (ft - 600) * speed;
                    ArchivistPreview.lookToward(6.6f, 1.9f, 1.5f, 0, 1.5f, 1.5f, 52);
                    InsidePreview.insideSky(l, tick, 400);
                    ReturnPreview.worldBegin();
                    ground.draw();
                    CellModels.lancer(begin(), false, ft, strode, 0, 0, 5);
                    draw(0, 0, -0.6f + strode, 0);
                } else {
                    ArchivistPreview.lookToward(3.6f, 2.6f, -6.2f, 3.0f, 0.7f, 0, 62);
                    InsidePreview.insideSky(l, tick, 400);
                    ReturnPreview.worldBegin();
                    ground.draw();
                    CellModels.engulfer(begin(), false, ft, 0, 0);
                    draw(0, 0, 0, 0);
                }
                flushSeeThrough();
                BufferedImage fr = ArchivistPreview.image();
                Graphics2D fg = fr.createGraphics();
                fg.setColor(new Color(0, 0, 0, 160));
                fg.drawRect(0, 0, fw - 1, fh - 1);
                fg.dispose();
                g.drawImage(fr, c * fw, 3 * H + r * fh, null);
            }
            g.setFont(new Font("SansSerif", Font.BOLD, 13));
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int tw = g.getFontMetrics().stringWidth(what[r]);
            g.setColor(new Color(0, 0, 0, 160));
            g.fillRect(0, 3 * H + r * fh, tw + 16, 20);
            g.setColor(Color.WHITE);
            g.drawString(what[r], 8, 3 * H + r * fh + 15);
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(out));
        System.out.println("quads: " + counts());
    }

    static void size(int w, int h) {
        ArchivistPreview.W = w;
        ArchivistPreview.H = h;
    }

    static String last = "";

    static String counts() {
        return last;
    }

    static CellMesh begin() {
        MESH.clear();
        return MESH;
    }

    /** The mesh as built, placed at (x, y, z) and turned {@code yaw} (its +z toward +x), as the game's renderer places it. */
    static void draw(float x, float y, float z, float yaw) {
        CellMesh m = MESH;
        last += (m.vertices(0) + m.vertices(1) + m.vertices(2)) / 4 + " ";
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        for (int layer = 0; layer < CellMesh.LAYERS; layer++) {
            float[] d = m.data(layer);
            int n = m.vertices(layer);
            for (int q = 0; q + 3 < n; q += 4) {
                float[] quad = new float[4 * 7];
                for (int v = 0; v < 4; v++) {
                    int o = (q + v) * CellMesh.STRIDE;
                    float lx = d[o], ly = d[o + 1], lz = d[o + 2];
                    float wx = x + lx * c + lz * s, wy = y + ly, wz = z - lx * s + lz * c;
                    float nx = d[o + 3] * c + d[o + 5] * s, ny = d[o + 4], nz = -d[o + 3] * s + d[o + 5] * c;
                    float k = layer == CellMesh.GLOW ? 1 : LIGHT * Math.min(1, 0.6f * (Math.max(0, nx * L0[0] + ny * L0[1] + nz * L0[2])
                            + Math.max(0, nx * L1[0] + ny * L1[1] + nz * L1[2])) + 0.4f);
                    float[] col = InsidePreview.fog(new float[] {d[o + 6] * k, d[o + 7] * k, d[o + 8] * k}, wx, wy, wz);
                    int p = v * 7;
                    quad[p] = wx;
                    quad[p + 1] = wy;
                    quad[p + 2] = wz;
                    quad[p + 3] = col[0];
                    quad[p + 4] = col[1];
                    quad[p + 5] = col[2];
                    quad[p + 6] = d[o + 9];
                }
                if (layer == CellMesh.MEMBRANE) SEE_THROUGH.add(quad);
                else quad(quad, false);
            }
        }
    }

    /** The see-through quads of everything drawn, farthest first, over what's solid (as the game sorts its translucent). */
    static void flushSeeThrough() {
        float[] cam = ArchivistPreview.cam;
        SEE_THROUGH.sort((a, b) -> Float.compare(dist(b, cam), dist(a, cam)));
        for (float[] q : SEE_THROUGH) quad(q, true);
        SEE_THROUGH.clear();
    }

    static float dist(float[] q, float[] cam) {
        float x = (q[0] + q[7] + q[14] + q[21]) / 4 - cam[0], y = (q[1] + q[8] + q[15] + q[22]) / 4 - cam[1], z = (q[2] + q[9] + q[16] + q[23]) / 4 - cam[2];
        return x * x + y * y + z * z;
    }

    static void quad(float[] q, boolean blend) {
        float[][] sp = new float[4][];
        int w = ArchivistPreview.w, h = ArchivistPreview.h;
        float focal = ArchivistPreview.focal;
        for (int v = 0; v < 4; v++) {
            float[] c = ReturnPreview.cs(new float[] {q[v * 7], q[v * 7 + 1], q[v * 7 + 2]});
            if (c[2] < 0.3f) return;
            sp[v] = new float[] {w / 2f + focal * c[0] / c[2], h / 2f - focal * c[1] / c[2], c[2], q[v * 7 + 3], q[v * 7 + 4], q[v * 7 + 5], q[v * 7 + 6]};
        }
        tri(sp[0], sp[1], sp[2], blend);
        tri(sp[0], sp[2], sp[3], blend);
    }

    /** A triangle with its colours blended across it, depth tested; see-through ones blend over and leave depth alone. */
    static void tri(float[] a, float[] b, float[] c, boolean blend) {
        int w = ArchivistPreview.w, h = ArchivistPreview.h;
        float area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        if (Math.abs(area) < 1e-7f) return;
        int x0 = Math.max(0, (int) Math.floor(Math.min(a[0], Math.min(b[0], c[0])))), x1 = Math.min(w - 1, (int) Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
        int y0 = Math.max(0, (int) Math.floor(Math.min(a[1], Math.min(b[1], c[1])))), y1 = Math.min(h - 1, (int) Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        float[] buf = ArchivistPreview.buf, zb = ReturnPreview.zb;
        for (int py = y0; py <= y1; py++) {
            float y = py + 0.5f;
            for (int px = x0; px <= x1; px++) {
                float x = px + 0.5f;
                float wa = ((b[0] - x) * (c[1] - y) - (b[1] - y) * (c[0] - x)) / area;
                float wb = ((c[0] - x) * (a[1] - y) - (c[1] - y) * (a[0] - x)) / area;
                float wc = 1 - wa - wb;
                if (wa < -1e-4f || wb < -1e-4f || wc < -1e-4f) continue;
                // perspective-correct depth and colour
                float ia = wa / a[2], ib = wb / b[2], ic = wc / c[2], iz = ia + ib + ic;
                float z = 1 / iz;
                int k = py * w + px;
                if (z >= zb[k]) continue;
                ia *= z;
                ib *= z;
                ic *= z;
                float r = ia * a[3] + ib * b[3] + ic * c[3], g = ia * a[4] + ib * b[4] + ic * c[4], bl = ia * a[5] + ib * b[5] + ic * c[5];
                int i = k * 3;
                if (blend) {
                    float al = ia * a[6] + ib * b[6] + ic * c[6];
                    buf[i] = buf[i] * (1 - al) + r * al;
                    buf[i + 1] = buf[i + 1] * (1 - al) + g * al;
                    buf[i + 2] = buf[i + 2] * (1 - al) + bl * al;
                } else {
                    zb[k] = z;
                    buf[i] = r;
                    buf[i + 1] = g;
                    buf[i + 2] = bl;
                }
            }
        }
    }

    static void tags(BufferedImage img, String[] names, float[] xs, float z) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 15));
        float f = ArchivistPreview.focal / ArchivistPreview.SS;
        for (int i = 0; i < names.length; i++) {
            float[] c = ReturnPreview.cs(new float[] {xs[i], -0.2f, z});
            if (c[2] < 0.3f) continue;
            int sx = (int) (img.getWidth() / 2f + f * c[0] / c[2]), sy = (int) (img.getHeight() / 2f - f * c[1] / c[2]);
            int tw = g.getFontMetrics().stringWidth(names[i]);
            g.setColor(new Color(0, 0, 0, 150));
            g.fillRect(sx - tw / 2 - 4, sy - 2, tw + 8, 21);
            g.setColor(Color.WHITE);
            g.drawString(names[i], sx - tw / 2, sy + 14);
        }
        g.dispose();
    }

    static void label(BufferedImage img, String s) {
        Graphics2D g = img.createGraphics();
        InsidePreview.label(g, s, 0, 0);
        g.dispose();
    }

    static float[] n3(float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[] {x / l, y / l, z / l};
    }
}
